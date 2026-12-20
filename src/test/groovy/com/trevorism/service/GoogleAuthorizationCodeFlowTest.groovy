package com.trevorism.service

import com.trevorism.PropertiesProvider
import com.trevorism.https.SecureHttpClient
import com.trevorism.model.Oauth2Response
import com.trevorism.model.Oauth2Tokens
import org.junit.jupiter.api.Test

class GoogleAuthorizationCodeFlowTest {

    @Test
    void testGetAuthorizationUrlContainsExpectedParameters() {
        def flow = new GoogleAuthorizationCodeFlow()
        String url = flow.getAuthorizationUrl("browser-challenge", "tenant123", "https://example.com", null, null)

        assert url.startsWith(GoogleAuthorizationCodeFlow.OAUTH2_AUTH_CODE_URL)
        assert url.contains("client_id=${GoogleAuthorizationCodeFlow.CLIENT_ID}")
        assert url.contains("response_type=code")
        assert url.contains("redirect_uri=${GoogleAuthorizationCodeFlow.REDIRECT_URL}")
        assert url.contains("scope=openid%20profile%20email")
        assert Oauth2Utils.decodeState(url.split("state=")[1]).returnUrl == "https://example.com"
        assert Oauth2Utils.decodeState(url.split("state=")[1]).guid == "tenant123"
        assert Oauth2Utils.decodeState(url.split("state=")[1]).codeChallenge == "browser-challenge"
        assert url.contains("code_challenge=browser-challenge&code_challenge_method=S256")
    }

    @Test
    void testExchangeSendsTheCodeVerifier() {
        List<List<String>> tokenRequests = []
        Oauth2Utils.metaClass.static.requestTokenFromOauthProvider = { String tokenUrl, String clientId, String clientSecret, String code,
                                                                       String redirectUri, String codeVerifier ->
            tokenRequests << [tokenUrl, clientId, clientSecret, code, redirectUri, codeVerifier]
            return new Oauth2Response(id_token: "id-token")
        }
        try {
            def flow = new GoogleAuthorizationCodeFlow()
            flow.propertiesProvider = [getProperty: { String key -> "client-secret" }] as PropertiesProvider
            String state = Oauth2Utils.encodeState("browser-challenge", "https://example.com", "tenant123", null, null)

            Oauth2Tokens tokens = flow.exchangeCodeForProviderToken("the-code", state, "browser-verifier")

            assert tokenRequests.size() == 1
            assert tokenRequests[0][1..5] == [GoogleAuthorizationCodeFlow.CLIENT_ID, "client-secret", "the-code", GoogleAuthorizationCodeFlow.REDIRECT_URL, "browser-verifier"]
            assert tokens.idToken == "id-token"
            assert tokens.tenantId == "tenant123"
        } finally {
            GroovySystem.metaClassRegistry.removeMetaClass(Oauth2Utils)
        }
    }

    @Test
    void testGetAuthorizationUrlWithoutGuid() {
        def flow = new GoogleAuthorizationCodeFlow()
        String url = flow.getAuthorizationUrl("browser-challenge", null, "https://example.com", null, null)

        assert url.contains("state=")
        assert Oauth2Utils.decodeState(url.split("state=")[1]).returnUrl == "https://example.com"
    }

    @Test
    void testGetTrevorismToken() {
        def flow = new GoogleAuthorizationCodeFlow()
        flow.httpClient = [post: { String u, String b -> "jwt-token" }] as SecureHttpClient

        assert flow.getTrevorismToken(new Oauth2Tokens()) == "jwt-token"
    }

    @Test
    void testFetchUserInfoParsesClaims() {
        def flow = new GoogleAuthorizationCodeFlow()
        flow.httpClient = [post: { String u, String b -> '{"email":"a@trevorism.com","name":"A"}' }] as SecureHttpClient

        Map claims = flow.fetchUserInfo(new Oauth2Tokens())
        assert claims["email"] == "a@trevorism.com"
        assert claims["name"] == "A"
    }
}
