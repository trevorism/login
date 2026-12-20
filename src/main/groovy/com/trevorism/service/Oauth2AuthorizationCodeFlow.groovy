package com.trevorism.service

import com.trevorism.model.Oauth2Tokens

interface Oauth2AuthorizationCodeFlow {

    String getAuthorizationUrl(String codeChallenge, String trevorismTenantGuid, String returnUrl, String redirectUri, String state)

    Oauth2Tokens exchangeCodeForProviderToken(String code, String state, String codeVerifier)

    String getTrevorismToken(Oauth2Tokens tokens)

    Map fetchUserInfo(Oauth2Tokens tokens)
}