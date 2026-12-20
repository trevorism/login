package com.trevorism.controller

import com.trevorism.model.Oauth2Tokens
import com.trevorism.service.Oauth2AuthorizationCodeFlow
import com.trevorism.service.Oauth2Utils
import com.trevorism.service.SessionCookieFactory
import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpResponse
import io.micronaut.http.cookie.Cookie
import org.junit.jupiter.api.Test

class MicrosoftControllerTest {

    private static final String AUTH_URL = "http://example.com"
    private static final String RETURN_URL = "https://www.trevorism.com"

    private static Cookie cookieNamed(HttpResponse response, String name) {
        return response.getCookies().getAll().find { it.name == name }
    }

    private static String stateFor(String codeVerifier, String guid = null) {
        return Oauth2Utils.encodeState(Oauth2Utils.codeChallengeFor(codeVerifier), RETURN_URL, guid, null, null)
    }

    private static MicrosoftController controllerRecordingExchanges(List<String> exchangedCodes) {
        MicrosoftController controller = new MicrosoftController()
        controller.oauth2AuthorizationCodeFlow = [exchangeCodeForProviderToken: { String code, String state, String codeVerifier -> exchangedCodes << code; new Oauth2Tokens() },
                                                  getTrevorismToken: { x -> "token" },
                                                  fetchUserInfo: { x -> [:] }
        ] as Oauth2AuthorizationCodeFlow
        return controller
    }

    @Test
    void testGetMicrosoftLoginUrl() {
        MicrosoftController controller = new MicrosoftController()
        controller.oauth2AuthorizationCodeFlow = [getAuthorizationUrl: { a, b, c, d, e -> AUTH_URL }] as Oauth2AuthorizationCodeFlow
        assert AUTH_URL == controller.getMicrosoftLoginUrl(Optional.empty(), Optional.empty(), Optional.empty()).body()
        assert AUTH_URL == controller.getMicrosoftLoginUrl(Optional.of(RETURN_URL), Optional.empty(), Optional.empty()).body()
    }

    @Test
    void testLoginUrlSendsTheChallengeAndKeepsTheVerifierInTheBrowser() {
        MicrosoftController controller = new MicrosoftController()
        String issuedChallenge = null
        controller.oauth2AuthorizationCodeFlow = [getAuthorizationUrl: { String codeChallenge, String guid, String returnUrl, String redirectUri, String state ->
            issuedChallenge = codeChallenge
            return AUTH_URL
        }] as Oauth2AuthorizationCodeFlow

        HttpResponse<String> response = controller.getMicrosoftLoginUrl("tenant123", Optional.empty(), Optional.empty(), Optional.empty())
        Cookie stateCookie = cookieNamed(response, Oauth2Utils.STATE_COOKIE)

        assert issuedChallenge == Oauth2Utils.codeChallengeFor(stateCookie.value)
        assert issuedChallenge != stateCookie.value
        assert stateCookie.maxAge == Oauth2Utils.STATE_COOKIE_MAX_AGE
    }

    @Test
    void testCallbackInTheBrowserThatStartedTheLoginSignsIn() {
        List<String> exchangedCodes = []
        String codeVerifier = Oauth2Utils.generateCodeVerifier()

        HttpResponse response = controllerRecordingExchanges(exchangedCodes).receiveAuthorizationCodeCallback("code", stateFor(codeVerifier), null, codeVerifier)

        assert exchangedCodes == ["code"]
        assert response.header(HttpHeaders.LOCATION) == RETURN_URL
        assert cookieNamed(response, SessionCookieFactory.SESSION_COOKIE).value == "token"
        assert cookieNamed(response, Oauth2Utils.STATE_COOKIE).maxAge == 0
    }

    @Test
    void testCallbackWithoutTheStateCookieIsRefused() {
        List<String> exchangedCodes = []
        String state = stateFor(Oauth2Utils.generateCodeVerifier())

        HttpResponse response = controllerRecordingExchanges(exchangedCodes).receiveAuthorizationCodeCallback("code", state, null, null)

        assert exchangedCodes.isEmpty()
        assert response.header(HttpHeaders.LOCATION) == "/?return_url=https%3A%2F%2Fwww.trevorism.com&signin_error=expired"
        assert !cookieNamed(response, SessionCookieFactory.SESSION_COOKIE)
        assert !cookieNamed(response, Oauth2Utils.STATE_COOKIE)
    }

    @Test
    void testCallbackStartedInAnotherBrowserIsRefused() {
        List<String> exchangedCodes = []
        String state = stateFor(Oauth2Utils.generateCodeVerifier(), "tenant123")

        HttpResponse response = controllerRecordingExchanges(exchangedCodes).receiveAuthorizationCodeCallback("code", state, null, Oauth2Utils.generateCodeVerifier())

        assert exchangedCodes.isEmpty()
        assert response.header(HttpHeaders.LOCATION) == "/tenant123?return_url=https%3A%2F%2Fwww.trevorism.com&signin_error=expired"
        assert !cookieNamed(response, SessionCookieFactory.SESSION_COOKIE)
        assert !cookieNamed(response, Oauth2Utils.STATE_COOKIE)
    }
}
