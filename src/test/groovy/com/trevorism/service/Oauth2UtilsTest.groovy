package com.trevorism.service

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.trevorism.model.Oauth2Response
import com.trevorism.model.Oauth2State
import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpResponse
import io.micronaut.http.cookie.Cookie
import io.micronaut.http.cookie.SameSite
import org.junit.jupiter.api.Test

import java.nio.charset.StandardCharsets

import static org.junit.jupiter.api.Assertions.assertThrows

class Oauth2UtilsTest {

    @Test
    void testLegacyPipeStateStillDecodes() {
        String state = "6c306055-cbcf-44e8-8920-38161a5e0332%7Chttps%3A%2F%2Fexample.com%7Ctenant123"
        assert Oauth2Utils.extractReturnUrlFromState(state) == "https://example.com"
        assert Oauth2Utils.extractTenantIdFromState(state) == "tenant123"
    }

    @Test
    void testStateRoundTripsTheHandoffDetails() {
        String state = Oauth2Utils.encodeState("browser-challenge", "https://www.trevorism.com", "tenant123",
                "https://certs.project.trevorism.com/api/auth/callback", "nonce-from-the-app")

        def decoded = Oauth2Utils.decodeState(state)

        assert decoded.returnUrl == "https://www.trevorism.com"
        assert decoded.guid == "tenant123"
        assert decoded.redirectUri == "https://certs.project.trevorism.com/api/auth/callback"
        assert decoded.state == "nonce-from-the-app"
        assert decoded.codeChallenge == "browser-challenge"
    }

    @Test
    void testStateWithoutHandoffDetails() {
        String state = Oauth2Utils.encodeState("browser-challenge", "https://www.trevorism.com", "tenant123", null, null)

        def decoded = Oauth2Utils.decodeState(state)

        assert decoded.returnUrl == "https://www.trevorism.com"
        assert decoded.guid == "tenant123"
        assert !decoded.redirectUri
    }

    @Test
    void testCodeVerifiersAreUnguessable() {
        String codeVerifier = Oauth2Utils.generateCodeVerifier()

        assert codeVerifier ==~ /[A-Za-z0-9_-]{43}/
        assert codeVerifier != Oauth2Utils.generateCodeVerifier()
    }

    @Test
    void testCodeChallengeIsTheS256OfTheVerifier() {
        assert Oauth2Utils.codeChallengeFor("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk") == "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
    }

    @Test
    void testStateIsBoundOnlyToTheBrowserHoldingItsCodeVerifier() {
        String codeVerifier = Oauth2Utils.generateCodeVerifier()
        Oauth2State state = new Oauth2State(codeChallenge: Oauth2Utils.codeChallengeFor(codeVerifier))

        assert Oauth2Utils.isBoundToBrowser(state, codeVerifier)
        assert !Oauth2Utils.isBoundToBrowser(state, Oauth2Utils.generateCodeVerifier())
        assert !Oauth2Utils.isBoundToBrowser(state, null)
        assert !Oauth2Utils.isBoundToBrowser(state, "")
        assert !Oauth2Utils.isBoundToBrowser(new Oauth2State(codeChallenge: codeVerifier), codeVerifier)
        assert !Oauth2Utils.isBoundToBrowser(new Oauth2State(), codeVerifier)
        assert !Oauth2Utils.isBoundToBrowser(new Oauth2State(codeChallenge: ""), "")
        assert !Oauth2Utils.isBoundToBrowser(null, codeVerifier)
    }

    @Test
    void testTokenRequestSendsTheCodeVerifier() {
        Map<String, String> posted = [:]
        HttpServer tokenEndpoint = tokenEndpointAnswering(200, '{"id_token":"id-token","access_token":"access-token"}', posted)
        try {
            Oauth2Response response = Oauth2Utils.requestTokenFromOauthProvider(urlOf(tokenEndpoint), "client-id", "client-secret",
                    "the code", "https://login.auth.trevorism.com/api/google/callback", "browser-verifier")

            assert response.id_token == "id-token"
            assert posted == [client_id    : "client-id", client_secret: "client-secret", code: "the code",
                              redirect_uri : "https://login.auth.trevorism.com/api/google/callback",
                              grant_type   : "authorization_code", code_verifier: "browser-verifier"]
        } finally {
            tokenEndpoint.stop(0)
        }
    }

    @Test
    void testTokenRequestTheProviderRefusesReportsItsError() {
        HttpServer tokenEndpoint = tokenEndpointAnswering(400, '{"error":"invalid_grant","error_description":"The code verifier does not match"}', [:])
        try {
            IllegalStateException refusal = assertThrows(IllegalStateException) {
                Oauth2Utils.requestTokenFromOauthProvider(urlOf(tokenEndpoint), "client-id", "client-secret", "the code",
                        "https://login.auth.trevorism.com/api/google/callback", "another-verifier")
            }

            assert refusal.message.contains("invalid_grant")
            assert refusal.message.contains("The code verifier does not match")
        } finally {
            tokenEndpoint.stop(0)
        }
    }

    private static HttpServer tokenEndpointAnswering(int status, String body, Map<String, String> posted) {
        HttpServer tokenEndpoint = HttpServer.create(new InetSocketAddress(InetAddress.loopbackAddress, 0), 0)
        tokenEndpoint.createContext("/token") { HttpExchange exchange ->
            exchange.requestBody.getText(StandardCharsets.UTF_8.name()).split("&").each { String pair ->
                List<String> keyAndValue = pair.split("=", 2).collect { URLDecoder.decode(it, StandardCharsets.UTF_8) }
                posted[keyAndValue[0]] = keyAndValue[1]
            }
            byte[] response = body.getBytes(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(status, response.length)
            exchange.responseBody.withStream { it.write(response) }
        }
        tokenEndpoint.start()
        return tokenEndpoint
    }

    private static String urlOf(HttpServer tokenEndpoint) {
        return "http://${tokenEndpoint.address.hostString}:${tokenEndpoint.address.port}/token"
    }

    @Test
    void testStateCookieIsHostOnlyAndLimitedToTheApi() {
        Cookie cookie = Oauth2Utils.stateCookie("browser-verifier")

        assert cookie.name == Oauth2Utils.STATE_COOKIE
        assert cookie.value == "browser-verifier"
        assert cookie.path == "/api"
        assert cookie.maxAge == 600
        assert cookie.httpOnly
        assert cookie.secure
        assert cookie.sameSite.get() == SameSite.Lax
        assert !cookie.domain
    }

    @Test
    void testClearedStateCookieReplacesTheStateCookie() {
        Cookie cookie = Oauth2Utils.clearedStateCookie()

        assert cookie.name == Oauth2Utils.STATE_COOKIE
        assert cookie.value == ""
        assert cookie.path == "/api"
        assert cookie.maxAge == 0
        assert !cookie.domain
    }

    @Test
    void testReturnToLoginKeepsTheTenantAndReturnUrl() {
        Oauth2State state = new Oauth2State(guid: "tenant123", returnUrl: "https://www.trevorism.com/docs")

        assert locationOf(Oauth2Utils.returnToLogin(state, Oauth2Utils.SIGN_IN_EXPIRED)) ==
                "/tenant123?return_url=https%3A%2F%2Fwww.trevorism.com%2Fdocs&signin_error=expired"
    }

    @Test
    void testReturnToLoginKeepsAnAppHandoff() {
        Oauth2State state = new Oauth2State(guid: "tenant123", returnUrl: "https://trevorism.com",
                redirectUri: "https://certs.project.trevorism.com/api/auth/callback", state: "app state")

        assert locationOf(Oauth2Utils.returnToLogin(state, Oauth2Utils.SIGN_IN_FAILED)) ==
                "/authorize?redirect_uri=https%3A%2F%2Fcerts.project.trevorism.com%2Fapi%2Fauth%2Fcallback&state=app+state&tenant=tenant123&signin_error=failed"
    }

    @Test
    void testReturnToLoginStaysOnThisHostAndOnThePlatform() {
        assert locationOf(Oauth2Utils.returnToLogin(new Oauth2State(guid: "//evil.example"), Oauth2Utils.SIGN_IN_EXPIRED)) ==
                "/%2F%2Fevil.example?return_url=https%3A%2F%2Ftrevorism.com&signin_error=expired"
        assert locationOf(Oauth2Utils.returnToLogin(new Oauth2State(returnUrl: "https://evil.example"), Oauth2Utils.SIGN_IN_EXPIRED)) ==
                "/?return_url=https%3A%2F%2Ftrevorism.com&signin_error=expired"
        assert locationOf(Oauth2Utils.returnToLogin(null, Oauth2Utils.SIGN_IN_CANCELLED)) ==
                "/?return_url=https%3A%2F%2Ftrevorism.com&signin_error=cancelled"
    }

    @Test
    void testReturnToLoginLeavesTheStateCookieAlone() {
        HttpResponse response = Oauth2Utils.returnToLogin(new Oauth2State(guid: "tenant123"), Oauth2Utils.SIGN_IN_EXPIRED)

        assert !response.getCookies().getAll().find { Cookie cookie -> cookie.name == Oauth2Utils.STATE_COOKIE }
    }

    private static String locationOf(HttpResponse response) {
        return response.header(HttpHeaders.LOCATION)
    }

    @Test
    void testGarbageStateDoesNotThrow() {
        assert Oauth2Utils.extractReturnUrlFromState("") == "https://trevorism.com"
        assert !Oauth2Utils.extractTenantIdFromState("nonsense")
    }

    @Test
    void testMalformedPercentEncodingDoesNotThrow() {
        assert Oauth2Utils.decodeState("%ZZ")
        assert Oauth2Utils.extractReturnUrlFromState("%ZZ") == "https://trevorism.com"
        assert Oauth2Utils.extractReturnUrlFromState("%") == "https://trevorism.com"
        assert !Oauth2Utils.extractTenantIdFromState("abc%2")
    }
}
