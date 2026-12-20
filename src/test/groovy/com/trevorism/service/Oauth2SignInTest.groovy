package com.trevorism.service

import com.trevorism.model.Oauth2Tokens
import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpResponse
import io.micronaut.http.cookie.Cookie
import org.junit.jupiter.api.Test

class Oauth2SignInTest {

    private static final String RETURN_URL = "https://www.trevorism.com"
    private static final String LOGIN_PAGE = "/?return_url=https%3A%2F%2Fwww.trevorism.com"

    private final List<String> exchangedCodes = []
    private final List<String> exchangedVerifiers = []

    private Oauth2AuthorizationCodeFlow flowIssuing(Closure<String> trevorismToken) {
        return [exchangeCodeForProviderToken: { String code, String state, String codeVerifier ->
                    exchangedCodes << code
                    exchangedVerifiers << codeVerifier
                    new Oauth2Tokens()
                },
                getTrevorismToken           : { Oauth2Tokens tokens -> trevorismToken() },
                fetchUserInfo               : { Oauth2Tokens tokens -> [email: "a@trevorism.com"] }] as Oauth2AuthorizationCodeFlow
    }

    private Oauth2AuthorizationCodeFlow workingFlow() {
        return flowIssuing { "token" }
    }

    private static HttpResponse signIn(Oauth2AuthorizationCodeFlow flow, String code, String state, String error, String codeVerifier) {
        return Oauth2Utils.completeSignIn("Google", flow, null, code, state, error, codeVerifier)
    }

    private static String stateFor(String codeVerifier) {
        return Oauth2Utils.encodeState(Oauth2Utils.codeChallengeFor(codeVerifier), RETURN_URL, null, null, null)
    }

    private static Cookie cookieNamed(HttpResponse response, String name) {
        return response.getCookies().getAll().find { it.name == name }
    }

    private static String locationOf(HttpResponse response) {
        return response.header(HttpHeaders.LOCATION)
    }

    @Test
    void testCallbackInTheBrowserThatStartedTheSignInCompletesIt() {
        String codeVerifier = Oauth2Utils.generateCodeVerifier()

        HttpResponse response = signIn(workingFlow(), "code", stateFor(codeVerifier), null, codeVerifier)

        assert exchangedCodes == ["code"]
        assert exchangedVerifiers == [codeVerifier]
        assert locationOf(response) == RETURN_URL
        assert cookieNamed(response, SessionCookieFactory.SESSION_COOKIE).value == "token"
        assert cookieNamed(response, Oauth2Utils.STATE_COOKIE).maxAge == 0
    }

    @Test
    void testUnboundCallbackIsRefusedWithoutTouchingTheStateCookie() {
        String state = stateFor(Oauth2Utils.generateCodeVerifier())

        List<HttpResponse> responses = [signIn(workingFlow(), "code", state, null, null),
                                        signIn(workingFlow(), "code", state, null, Oauth2Utils.generateCodeVerifier())]

        assert exchangedCodes.isEmpty()
        responses.each { HttpResponse response ->
            assert locationOf(response) == "${LOGIN_PAGE}&signin_error=expired"
            assert !cookieNamed(response, Oauth2Utils.STATE_COOKIE)
            assert !cookieNamed(response, SessionCookieFactory.SESSION_COOKIE)
        }
    }

    @Test
    void testStateCarryingTheVerifierInsteadOfItsChallengeIsRefused() {
        String codeVerifier = Oauth2Utils.generateCodeVerifier()
        String state = Oauth2Utils.encodeState(codeVerifier, RETURN_URL, null, null, null)

        HttpResponse response = signIn(workingFlow(), "code", state, null, codeVerifier)

        assert exchangedCodes.isEmpty()
        assert locationOf(response) == "${LOGIN_PAGE}&signin_error=expired"
    }

    @Test
    void testOlderSignInReturningFirstLeavesTheNewerOneAbleToFinish() {
        String olderVerifier = Oauth2Utils.generateCodeVerifier()
        String newerVerifier = Oauth2Utils.generateCodeVerifier()
        String browserCookie = newerVerifier

        HttpResponse older = signIn(workingFlow(), "older-code", stateFor(olderVerifier), null, browserCookie)
        Cookie olderCookieChange = cookieNamed(older, Oauth2Utils.STATE_COOKIE)
        if (olderCookieChange) {
            browserCookie = olderCookieChange.maxAge > 0 ? olderCookieChange.value : null
        }
        HttpResponse newer = signIn(workingFlow(), "newer-code", stateFor(newerVerifier), null, browserCookie)

        assert exchangedCodes == ["newer-code"]
        assert exchangedVerifiers == [newerVerifier]
        assert cookieNamed(newer, SessionCookieFactory.SESSION_COOKIE).value == "token"
    }

    @Test
    void testCancelledSignInReturnsToLoginAndEndsTheAttempt() {
        String codeVerifier = Oauth2Utils.generateCodeVerifier()

        HttpResponse response = signIn(workingFlow(), null, stateFor(codeVerifier), "access_denied", codeVerifier)

        assert exchangedCodes.isEmpty()
        assert locationOf(response) == "${LOGIN_PAGE}&signin_error=cancelled"
        assert cookieNamed(response, Oauth2Utils.STATE_COOKIE).maxAge == 0
    }

    @Test
    void testProviderErrorWithoutACodeIsReportedAsAFailure() {
        String codeVerifier = Oauth2Utils.generateCodeVerifier()

        HttpResponse response = signIn(workingFlow(), null, stateFor(codeVerifier), "server_error", codeVerifier)

        assert exchangedCodes.isEmpty()
        assert locationOf(response) == "${LOGIN_PAGE}&signin_error=failed"
        assert cookieNamed(response, Oauth2Utils.STATE_COOKIE).maxAge == 0
    }

    @Test
    void testAccountWithoutATrevorismLoginReturnsToLoginAndEndsTheAttempt() {
        String codeVerifier = Oauth2Utils.generateCodeVerifier()
        Oauth2AuthorizationCodeFlow refusingFlow = flowIssuing { throw new IllegalStateException("no active account matches this sign in") }

        HttpResponse response = signIn(refusingFlow, "code", stateFor(codeVerifier), null, codeVerifier)

        assert locationOf(response) == "${LOGIN_PAGE}&signin_error=failed"
        assert !cookieNamed(response, SessionCookieFactory.SESSION_COOKIE)
        assert cookieNamed(response, Oauth2Utils.STATE_COOKIE).maxAge == 0
    }

    @Test
    void testRefusedHandoffReturnsToTheAuthorizePage() {
        String state = Oauth2Utils.encodeState(Oauth2Utils.codeChallengeFor(Oauth2Utils.generateCodeVerifier()), RETURN_URL, "tenant123",
                "https://certs.project.trevorism.com/api/auth/callback", "app-state")

        HttpResponse response = signIn(workingFlow(), "code", state, null, null)

        assert locationOf(response) ==
                "/authorize?redirect_uri=https%3A%2F%2Fcerts.project.trevorism.com%2Fapi%2Fauth%2Fcallback&state=app-state&tenant=tenant123&signin_error=expired"
    }

    @Test
    void testCallbackWithoutAStateIsRefused() {
        HttpResponse response = signIn(workingFlow(), "code", null, null, Oauth2Utils.generateCodeVerifier())

        assert exchangedCodes.isEmpty()
        assert locationOf(response) == "/?return_url=https%3A%2F%2Ftrevorism.com&signin_error=expired"
    }
}
