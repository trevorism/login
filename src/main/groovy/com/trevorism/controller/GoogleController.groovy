package com.trevorism.controller

import com.trevorism.service.HandoffService
import com.trevorism.service.Oauth2AuthorizationCodeFlow
import com.trevorism.service.RedirectPolicy
import com.trevorism.service.Oauth2Utils
import io.micronaut.core.annotation.Nullable
import io.micronaut.http.HttpResponse
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.CookieValue
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.QueryValue
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.inject.Inject
import jakarta.inject.Named

@Controller("/api/google")
class GoogleController {

    @Inject
    @Named("google")
    private Oauth2AuthorizationCodeFlow oauth2AuthorizationCodeFlow

    @Inject
    private HandoffService handoffService

    @Tag(name = "Google Operations")
    @Operation(summary = "Gets a Google login URL")
    @Get(value = "/", produces = MediaType.APPLICATION_JSON)
    HttpResponse<String> getGoogleLoginUrl(@QueryValue Optional<String> return_url, @QueryValue Optional<String> redirect_uri,
                                           @QueryValue Optional<String> state) {
        return getGoogleLoginUrl(null, return_url, redirect_uri, state)
    }

    @Tag(name = "Google Operations")
    @Operation(summary = "Gets a Google login URL for a given tenant")
    @Get(value = "/{guid}", produces = MediaType.APPLICATION_JSON)
    HttpResponse<String> getGoogleLoginUrl(String guid, @QueryValue Optional<String> return_url, @QueryValue Optional<String> redirect_uri,
                                           @QueryValue Optional<String> state) {
        String returnUrl = RedirectPolicy.safeReturnUrl(return_url.orElse(RedirectPolicy.DEFAULT_RETURN_URL))
        String codeVerifier = Oauth2Utils.generateCodeVerifier()
        String authorizationUrl = oauth2AuthorizationCodeFlow.getAuthorizationUrl(Oauth2Utils.codeChallengeFor(codeVerifier), guid, returnUrl,
                redirect_uri.orElse(null), state.orElse(null))
        return HttpResponse.ok(authorizationUrl).cookie(Oauth2Utils.stateCookie(codeVerifier))
    }

    @Tag(name = "Google Operations")
    @Operation(summary = "Receives oauth2 authorization code callback")
    @Get(value = "/callback", produces = MediaType.APPLICATION_JSON)
    HttpResponse receiveAuthorizationCodeCallback(@QueryValue @Nullable String code, @QueryValue @Nullable String state,
                                                  @QueryValue @Nullable String error,
                                                  @CookieValue(Oauth2Utils.STATE_COOKIE) @Nullable String codeVerifier) {
        return Oauth2Utils.completeSignIn("Google", oauth2AuthorizationCodeFlow, handoffService, code, state, error, codeVerifier)
    }
}
