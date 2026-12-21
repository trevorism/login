package com.trevorism.controller

import com.trevorism.model.Oauth2Tokens
import com.trevorism.service.DefaultHandoffService
import com.trevorism.service.GoogleAuthorizationCodeFlow
import com.trevorism.service.HandoffService
import com.trevorism.service.MicrosoftAuthorizationCodeFlow
import com.trevorism.service.Oauth2AuthorizationCodeFlow
import com.trevorism.service.Oauth2Utils
import com.trevorism.service.SessionCookieFactory
import io.micronaut.runtime.server.EmbeddedServer
import io.micronaut.test.annotation.MockBean
import io.micronaut.test.extensions.junit5.annotation.MicronautTest
import jakarta.inject.Inject
import jakarta.inject.Named
import org.junit.jupiter.api.Test

import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

@MicronautTest
class OauthCallbackHttpTest {

    private static final List<String> PROVIDERS = ["google", "microsoft"]
    private static final String RETURN_URL = "https://www.trevorism.com"
    private static final List<String> exchangedCodes = Collections.synchronizedList([])
    private static final List<String> exchangedVerifiers = Collections.synchronizedList([])

    @Inject
    EmbeddedServer server

    private final HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build()

    @MockBean(GoogleAuthorizationCodeFlow)
    @Named("google")
    Oauth2AuthorizationCodeFlow googleFlow() {
        return recordingFlow()
    }

    @MockBean(MicrosoftAuthorizationCodeFlow)
    @Named("microsoft")
    Oauth2AuthorizationCodeFlow microsoftFlow() {
        return recordingFlow()
    }

    @MockBean(DefaultHandoffService)
    HandoffService handoffService() {
        return [isRedirectAllowed: { String redirectUri -> false }] as HandoffService
    }

    private static Oauth2AuthorizationCodeFlow recordingFlow() {
        return [getAuthorizationUrl         : { String codeChallenge, String guid, String returnUrl, String redirectUri, String state ->
                    "https://provider.example/authorize?code_challenge=" + codeChallenge + "&state=" +
                            Oauth2Utils.encodeState(codeChallenge, returnUrl, guid, redirectUri, state)
                },
                exchangeCodeForProviderToken: { String code, String state, String codeVerifier ->
                    exchangedCodes << code
                    exchangedVerifiers << codeVerifier
                    new Oauth2Tokens()
                },
                getTrevorismToken           : { Oauth2Tokens tokens -> "token" },
                fetchUserInfo               : { Oauth2Tokens tokens -> [email: "a@trevorism.com"] }] as Oauth2AuthorizationCodeFlow
    }

    private HttpResponse<String> get(String path, String stateCookie) {
        HttpRequest.Builder request = HttpRequest.newBuilder(server.URI.resolve(path)).GET()
        if (stateCookie) {
            request.header("Cookie", "${Oauth2Utils.STATE_COOKIE}=${stateCookie}")
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString())
    }

    private static String stateCookieSetBy(HttpResponse<String> response) {
        String setCookie = response.headers().allValues("Set-Cookie").find { it.startsWith("${Oauth2Utils.STATE_COOKIE}=") }
        return setCookie?.split(";")?.first()?.substring(Oauth2Utils.STATE_COOKIE.length() + 1)
    }

    private static String setCookieHeader(HttpResponse<String> response, String name) {
        return response.headers().allValues("Set-Cookie").find { it.startsWith(name + "=") }
    }

    private static String locationOf(HttpResponse<String> response) {
        return response.headers().firstValue("Location").orElse(null)
    }

    @Test
    void testSignInCompletesInTheBrowserThatStartedIt() {
        PROVIDERS.each { String provider ->
            HttpResponse<String> loginUrl = get("/api/${provider}?return_url=${RETURN_URL}", null)
            String codeVerifier = stateCookieSetBy(loginUrl)
            String codeChallenge = loginUrl.body().split("code_challenge=")[1].split("&")[0]
            String state = loginUrl.body().split("state=")[1]

            HttpResponse<String> callback = get("/api/${provider}/callback?code=${provider}-code&state=${state}", codeVerifier)

            assert loginUrl.statusCode() == 200
            assert codeChallenge == Oauth2Utils.codeChallengeFor(codeVerifier)
            assert callback.statusCode() == 301
            assert locationOf(callback) == RETURN_URL
            assert stateCookieSetBy(callback) == ""
            assert setCookieHeader(callback, SessionCookieFactory.SESSION_COOKIE).contains("SameSite=Lax")
            assert exchangedCodes.contains("${provider}-code".toString())
            assert exchangedVerifiers.contains(codeVerifier)
        }
    }

    @Test
    void testCallbackWithoutTheStateCookieIsRefused() {
        PROVIDERS.each { String provider ->
            String state = Oauth2Utils.encodeState(Oauth2Utils.codeChallengeFor(Oauth2Utils.generateCodeVerifier()), RETURN_URL, null, null, null)

            HttpResponse<String> callback = get("/api/${provider}/callback?code=${provider}-forged&state=${state}", null)

            assert callback.statusCode() == 301
            assert locationOf(callback).endsWith("signin_error=expired")
            assert stateCookieSetBy(callback) == null
            assert !exchangedCodes.contains("${provider}-forged".toString())
        }
    }

    @Test
    void testCancelledSignInReturnsToLogin() {
        PROVIDERS.each { String provider ->
            HttpResponse<String> loginUrl = get("/api/${provider}", null)
            String codeVerifier = stateCookieSetBy(loginUrl)
            String state = loginUrl.body().split("state=")[1]

            HttpResponse<String> callback = get("/api/${provider}/callback?error=access_denied&state=${state}", codeVerifier)

            assert callback.statusCode() == 301
            assert locationOf(callback).endsWith("signin_error=cancelled")
            assert stateCookieSetBy(callback) == ""
        }
    }
}
