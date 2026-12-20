package com.trevorism.service

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.trevorism.model.Oauth2Response
import com.trevorism.model.Oauth2State
import com.trevorism.model.Oauth2Tokens
import io.micronaut.http.HttpResponse
import io.micronaut.http.cookie.Cookie
import io.micronaut.http.cookie.SameSite
import io.micronaut.http.netty.cookies.NettyCookie
import org.apache.hc.client5.http.classic.methods.HttpPost
import org.apache.hc.client5.http.entity.UrlEncodedFormEntity
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse
import org.apache.hc.client5.http.impl.classic.HttpClients
import org.apache.hc.core5.http.NameValuePair
import org.apache.hc.core5.http.message.BasicNameValuePair
import org.slf4j.Logger
import org.slf4j.LoggerFactory

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom

class Oauth2Utils {

    static final Gson gson = new GsonBuilder().disableHtmlEscaping().setDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'").create()
    static final CloseableHttpClient httpClient = HttpClients.createDefault()

    public static final String STATE_COOKIE = "oauth_state"
    public static final String STATE_COOKIE_PATH = "/api"
    public static final int STATE_COOKIE_MAX_AGE = 10 * 60
    public static final String SIGN_IN_EXPIRED = "expired"
    public static final String SIGN_IN_CANCELLED = "cancelled"
    public static final String SIGN_IN_FAILED = "failed"
    public static final String CODE_CHALLENGE_METHOD = "S256"
    private static final String PROVIDER_ACCESS_DENIED = "access_denied"
    private static final int CODE_VERIFIER_BYTES = 32
    private static final SecureRandom secureRandom = new SecureRandom()
    private static final Logger log = LoggerFactory.getLogger(Oauth2Utils)

    static HttpResponse completeSignIn(String provider, Oauth2AuthorizationCodeFlow oauth2AuthorizationCodeFlow, HandoffService handoffService,
                                       String code, String state, String error, String codeVerifier) {
        Oauth2State oauth2State = decodeState(state)
        if (!isBoundToBrowser(oauth2State, codeVerifier)) {
            log.warn("Refused a {} callback whose state is not bound to this browser", provider)
            return returnToLogin(oauth2State, SIGN_IN_EXPIRED)
        }
        if (!code) {
            log.info("A {} sign in ended without a code: {}", provider, error)
            String reason = error == PROVIDER_ACCESS_DENIED ? SIGN_IN_CANCELLED : SIGN_IN_FAILED
            return returnToLogin(oauth2State, reason).cookie(clearedStateCookie())
        }
        try {
            Oauth2Tokens tokens = oauth2AuthorizationCodeFlow.exchangeCodeForProviderToken(code, state, codeVerifier)
            return convertCodeIntoHttpResponse(oauth2AuthorizationCodeFlow, tokens, oauth2State, handoffService)
        } catch (Exception e) {
            log.warn("A {} sign in failed after its state was verified", provider, e)
            return returnToLogin(oauth2State, SIGN_IN_FAILED).cookie(clearedStateCookie())
        }
    }

    static Oauth2Response requestTokenFromOauthProvider(String tokenUrl, String clientId, String clientSecret, String code, String redirectUri,
                                                        String codeVerifier) {
        HttpPost httpPost = new HttpPost(tokenUrl)
        httpPost.addHeader("Content-Type", "application/x-www-form-urlencoded")

        List<NameValuePair> params = [
                new BasicNameValuePair("client_id", clientId),
                new BasicNameValuePair("client_secret", clientSecret),
                new BasicNameValuePair("code", code),
                new BasicNameValuePair("redirect_uri", redirectUri),
                new BasicNameValuePair("grant_type", "authorization_code"),
                new BasicNameValuePair("code_verifier", codeVerifier)
        ]
        httpPost.setEntity(new UrlEncodedFormEntity(params))
        CloseableHttpResponse response = httpClient.execute(httpPost)
        String responseBody = response.entity.content.text

        Oauth2Response oauth2Response = gson.fromJson(responseBody, Oauth2Response)
        if (!oauth2Response?.id_token) {
            throw new IllegalStateException("The provider did not redeem the authorization code: ${oauth2Response?.error} ${oauth2Response?.error_description}")
        }
        return oauth2Response
    }

    static HttpResponse convertCodeIntoHttpResponse(Oauth2AuthorizationCodeFlow oauth2AuthorizationCodeFlow, Oauth2Tokens tokens,
                                                    Oauth2State oauth2State, HandoffService handoffService) {
        String token = oauth2AuthorizationCodeFlow.getTrevorismToken(tokens)
        Map claims = oauth2AuthorizationCodeFlow.fetchUserInfo(tokens)
        String username = claims["email"] ?: "Unknown"
        Set<Cookie> cookies = SessionCookieFactory.sessionCookies(token, username, false, null)
        cookies.add(clearedStateCookie())

        String location = handoffLocation(handoffService, token, oauth2State)
        if (!location) {
            location = RedirectPolicy.safeReturnUrl(oauth2State?.returnUrl)
        }
        return HttpResponse.redirect(new URI(location)).cookies(cookies)
    }

    private static String handoffLocation(HandoffService handoffService, String token, Oauth2State oauth2State) {
        if (!oauth2State?.redirectUri || !handoffService) {
            return null
        }
        if (!handoffService.isRedirectAllowed(oauth2State.redirectUri)) {
            return null
        }
        String code = handoffService.mintCode(token, null, oauth2State.redirectUri)
        return code ? handoffService.buildLocation(oauth2State.redirectUri, code, oauth2State.state) : null
    }

    static String extractReturnUrlFromState(String state) {
        return decodeState(state).returnUrl ?: "https://trevorism.com"
    }

    static String extractTenantIdFromState(String state) {
        return decodeState(state).guid
    }

    static Oauth2State decodeState(String state) {
        String decodedState = urlDecode(state)
        try {
            String json = new String(Base64.urlDecoder.decode(decodedState), "UTF-8")
            Oauth2State parsed = gson.fromJson(json, Oauth2State)
            if (parsed?.codeChallenge) {
                return parsed
            }
        } catch (Exception ignored) {
        }
        return legacyState(decodedState)
    }

    static String encodeState(String codeChallenge, String returnUrl, String guid, String redirectUri, String appState) {
        Oauth2State oauth2State = new Oauth2State(
                codeChallenge: codeChallenge,
                returnUrl: returnUrl,
                guid: guid,
                redirectUri: redirectUri,
                state: appState)
        String encoded = Base64.urlEncoder.withoutPadding().encodeToString(gson.toJson(oauth2State).getBytes("UTF-8"))
        return URLEncoder.encode(encoded, "UTF-8")
    }

    static String generateCodeVerifier() {
        byte[] bytes = new byte[CODE_VERIFIER_BYTES]
        secureRandom.nextBytes(bytes)
        return Base64.urlEncoder.withoutPadding().encodeToString(bytes)
    }

    static String codeChallengeFor(String codeVerifier) {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(codeVerifier.getBytes(StandardCharsets.US_ASCII))
        return Base64.urlEncoder.withoutPadding().encodeToString(digest)
    }

    static Cookie stateCookie(String codeVerifier) {
        return stateCookieWith(codeVerifier, STATE_COOKIE_MAX_AGE)
    }

    static Cookie clearedStateCookie() {
        return stateCookieWith("", 0)
    }

    static boolean isBoundToBrowser(Oauth2State oauth2State, String codeVerifier) {
        String codeChallenge = oauth2State?.codeChallenge
        if (!codeChallenge || !codeVerifier) {
            return false
        }
        return MessageDigest.isEqual(codeChallenge.getBytes(StandardCharsets.UTF_8), codeChallengeFor(codeVerifier).getBytes(StandardCharsets.UTF_8))
    }

    static HttpResponse returnToLogin(Oauth2State oauth2State, String reason) {
        return HttpResponse.redirect(URI.create(loginPageFor(oauth2State, reason)))
    }

    private static String loginPageFor(Oauth2State oauth2State, String reason) {
        if (oauth2State?.redirectUri) {
            return withQuery("/authorize", [redirect_uri: oauth2State.redirectUri, state: oauth2State.state,
                                            tenant: oauth2State.guid, signin_error: reason])
        }
        String tenantLoginPage = "/" + urlEncode(oauth2State?.guid ?: "")
        return withQuery(tenantLoginPage, [return_url: RedirectPolicy.safeReturnUrl(oauth2State?.returnUrl), signin_error: reason])
    }

    private static String withQuery(String path, Map<String, String> parameters) {
        return path + "?" + parameters.findAll { it.value }.collect { "${it.key}=${urlEncode(it.value)}" }.join("&")
    }

    private static String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8)
    }

    private static Cookie stateCookieWith(String value, int maxAge) {
        return new NettyCookie(STATE_COOKIE, value)
                .path(STATE_COOKIE_PATH)
                .maxAge(maxAge)
                .secure(true)
                .httpOnly(true)
                .sameSite(SameSite.Lax)
    }

    private static String urlDecode(String value) {
        try {
            return URLDecoder.decode(value ?: "", "UTF-8")
        } catch (IllegalArgumentException ignored) {
            return value ?: ""
        }
    }

    private static Oauth2State legacyState(String decodedState) {
        String[] parts = decodedState.split(java.util.regex.Pattern.quote("|"))
        return new Oauth2State(
                returnUrl: parts.length > 1 ? parts[1] : null,
                guid: parts.length > 2 ? parts[2] : null)
    }
}
