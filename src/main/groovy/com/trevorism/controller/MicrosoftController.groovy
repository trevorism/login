package com.trevorism.controller

import com.trevorism.model.Oauth2Tokens
import com.trevorism.model.Oauth2State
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
import org.slf4j.Logger
import org.slf4j.LoggerFactory

@Controller("/api/microsoft")
class MicrosoftController {

    private static final Logger log = LoggerFactory.getLogger(MicrosoftController)

    @Inject
    @Named("microsoft")
    private Oauth2AuthorizationCodeFlow oauth2AuthorizationCodeFlow

    @Inject
    private HandoffService handoffService

    @Tag(name = "Microsoft Operations")
    @Operation(summary = "Gets a Microsoft login URL")
    @Get(value = "/", produces = MediaType.APPLICATION_JSON)
    HttpResponse<String> getMicrosoftLoginUrl(@QueryValue Optional<String> return_url, @QueryValue Optional<String> redirect_uri,
                                              @QueryValue Optional<String> state) {
        return getMicrosoftLoginUrl(null, return_url, redirect_uri, state)
    }

    @Tag(name = "Microsoft Operations")
    @Operation(summary = "Gets a Microsoft login URL for a given tenant")
    @Get(value = "/{guid}", produces = MediaType.APPLICATION_JSON)
    HttpResponse<String> getMicrosoftLoginUrl(String guid, @QueryValue Optional<String> return_url, @QueryValue Optional<String> redirect_uri,
                                              @QueryValue Optional<String> state) {
        String returnUrl = RedirectPolicy.safeReturnUrl(return_url.orElse(RedirectPolicy.DEFAULT_RETURN_URL))
        String nonce = Oauth2Utils.generateNonce()
        String authorizationUrl = oauth2AuthorizationCodeFlow.getAuthorizationUrl(nonce, guid, returnUrl, redirect_uri.orElse(null), state.orElse(null))
        return HttpResponse.ok(authorizationUrl).cookie(Oauth2Utils.stateCookie(nonce))
    }

    @Tag(name = "Microsoft Operations")
    @Operation(summary = "Receives oauth2 authorization code callback")
    @Get(value = "/callback", produces = MediaType.APPLICATION_JSON)
    HttpResponse receiveAuthorizationCodeCallback(@QueryValue String code, @QueryValue String state,
                                                  @CookieValue(Oauth2Utils.STATE_COOKIE) @Nullable String stateCookie) {
        Oauth2State oauth2State = Oauth2Utils.decodeState(state)
        if (!Oauth2Utils.isBoundToBrowser(oauth2State, stateCookie)) {
            log.warn("Refused a Microsoft callback whose state is not bound to this browser")
            return Oauth2Utils.abandonCallback(oauth2State)
        }
        Oauth2Tokens tokens = oauth2AuthorizationCodeFlow.exchangeCodeForProviderToken(code, state)
        return Oauth2Utils.convertCodeIntoHttpResponse(oauth2AuthorizationCodeFlow, tokens, oauth2State, handoffService)
    }

}
