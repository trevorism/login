package com.trevorism.service

import com.trevorism.model.Oauth2State
import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpResponse
import io.micronaut.http.cookie.Cookie
import io.micronaut.http.cookie.SameSite
import org.junit.jupiter.api.Test

class Oauth2UtilsTest {

    @Test
    void testLegacyPipeStateStillDecodes() {
        String state = "6c306055-cbcf-44e8-8920-38161a5e0332%7Chttps%3A%2F%2Fexample.com%7Ctenant123"
        assert Oauth2Utils.extractReturnUrlFromState(state) == "https://example.com"
        assert Oauth2Utils.extractTenantIdFromState(state) == "tenant123"
    }

    @Test
    void testStateRoundTripsTheHandoffDetails() {
        String state = Oauth2Utils.encodeState("browser-nonce", "https://www.trevorism.com", "tenant123",
                "https://certs.project.trevorism.com/api/auth/callback", "nonce-from-the-app")

        def decoded = Oauth2Utils.decodeState(state)

        assert decoded.returnUrl == "https://www.trevorism.com"
        assert decoded.guid == "tenant123"
        assert decoded.redirectUri == "https://certs.project.trevorism.com/api/auth/callback"
        assert decoded.state == "nonce-from-the-app"
        assert decoded.nonce == "browser-nonce"
    }

    @Test
    void testStateWithoutHandoffDetails() {
        String state = Oauth2Utils.encodeState("browser-nonce", "https://www.trevorism.com", "tenant123", null, null)

        def decoded = Oauth2Utils.decodeState(state)

        assert decoded.returnUrl == "https://www.trevorism.com"
        assert decoded.guid == "tenant123"
        assert !decoded.redirectUri
    }

    @Test
    void testNoncesAreUnguessable() {
        String nonce = Oauth2Utils.generateNonce()

        assert nonce ==~ /[A-Za-z0-9_-]{43}/
        assert nonce != Oauth2Utils.generateNonce()
    }

    @Test
    void testStateIsBoundOnlyToTheBrowserHoldingItsNonce() {
        Oauth2State state = new Oauth2State(nonce: "browser-nonce")

        assert Oauth2Utils.isBoundToBrowser(state, "browser-nonce")
        assert !Oauth2Utils.isBoundToBrowser(state, "another-nonce")
        assert !Oauth2Utils.isBoundToBrowser(state, null)
        assert !Oauth2Utils.isBoundToBrowser(state, "")
        assert !Oauth2Utils.isBoundToBrowser(new Oauth2State(), "browser-nonce")
        assert !Oauth2Utils.isBoundToBrowser(new Oauth2State(nonce: ""), "")
        assert !Oauth2Utils.isBoundToBrowser(null, "browser-nonce")
    }

    @Test
    void testStateCookieIsHostOnlyAndLimitedToTheApi() {
        Cookie cookie = Oauth2Utils.stateCookie("browser-nonce")

        assert cookie.name == Oauth2Utils.STATE_COOKIE
        assert cookie.value == "browser-nonce"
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
