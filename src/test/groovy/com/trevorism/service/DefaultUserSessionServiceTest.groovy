package com.trevorism.service

import com.trevorism.JwksKeyCache
import com.trevorism.JwksSource
import com.trevorism.PropertiesProvider
import com.trevorism.TokenVerifier
import com.trevorism.http.HeadersHttpResponse
import com.trevorism.http.HttpClient
import com.trevorism.model.LoginRequest
import com.trevorism.model.User
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.io.Encoders
import io.jsonwebtoken.security.Jwks
import io.jsonwebtoken.security.RsaPublicJwk
import org.junit.jupiter.api.Test

import javax.crypto.SecretKey
import java.security.KeyPair
import java.security.interfaces.RSAPublicKey
import java.time.Clock
import java.time.Instant

class DefaultUserSessionServiceTest {

    private static final KeyPair PUBLISHED = Jwts.SIG.RS256.keyPair().build()
    private static final KeyPair UNPUBLISHED = Jwts.SIG.RS256.keyPair().build()
    private static final RsaPublicJwk PUBLISHED_JWK = Jwks.builder().key((RSAPublicKey) PUBLISHED.getPublic()).idFromThumbprint().algorithm("RS256").publicKeyUse("sig").build()
    private static final String KEY_SET = '{"keys":[' + Jwks.json(PUBLISHED_JWK) + ']}'
    private static final SecretKey LEGACY_KEY = Jwts.SIG.HS512.key().build()
    private static final String LEGACY_SIGNING_KEY = Encoders.BASE64.encode(LEGACY_KEY.getEncoded())

    @Test
    void testGetTokenSuccess() {
        def service = buildService([post: { String u, String b -> "header.payload.sig" }] as HttpClient)
        assert service.getToken(login(), "guid") == "header.payload.sig"
    }

    @Test
    void testGetTokenReturnsNullOnHtmlResponse() {
        def service = buildService([post: { String u, String b -> "<html>Bad Request</html>" }] as HttpClient)
        assert service.getToken(login(), "guid") == null
    }

    @Test
    void testGetTokenReturnsNullOnException() {
        def service = buildService([post: { String u, String b -> throw new RuntimeException("boom") }] as HttpClient)
        assert service.getToken(login(), "guid") == null
    }

    @Test
    void testGetRefreshTokenSuccess() {
        def service = buildService([post: { String u, String b -> "refresh-token" }] as HttpClient)
        assert service.getRefreshToken(login(), "guid") == "refresh-token"
    }

    @Test
    void testGetRefreshTokenReturnsNullOnHtmlResponse() {
        def service = buildService([post: { String u, String b -> "<html>nope" }] as HttpClient)
        assert service.getRefreshToken(login(), "guid") == null
    }

    @Test
    void testGetUserFromTokenReturnsNullUserOnInvalidToken() {
        def service = buildService([post: { String u, String b -> "" }] as HttpClient)
        service.tokenVerifier = verifier(LEGACY_SIGNING_KEY)

        User user = service.getUserFromToken("not-a-valid-jwt")
        assert user.is(User.NULL_USER)
    }

    @Test
    void testGetUserFromTokenLooksUpTheAccountNamedByAnRs256Token() {
        List<String> requested = []
        def service = buildService([get: { String url, Map headers -> requested << url; new HeadersHttpResponse('{"username":"tester"}') }] as HttpClient)
        service.tokenVerifier = verifier(null)

        User user = service.getUserFromToken(rs256Token(PUBLISHED, "123"))

        assert user.username == "tester"
        assert requested == ["https://auth.trevorism.com/user/123"]
    }

    @Test
    void testGetUserFromTokenAcceptsLegacyTokensWhileTheSigningKeyIsConfigured() {
        List<String> requested = []
        def service = buildService([get: { String url, Map headers -> requested << url; new HeadersHttpResponse('{"username":"tester"}') }] as HttpClient)
        service.tokenVerifier = verifier(LEGACY_SIGNING_KEY)

        User user = service.getUserFromToken(legacyToken("456"))

        assert user.username == "tester"
        assert requested == ["https://auth.trevorism.com/user/456"]
    }

    @Test
    void testGetUserFromTokenRefusesATokenFromAnUnpublishedKey() {
        List<String> requested = []
        def service = buildService([get: { String url, Map headers -> requested << url; new HeadersHttpResponse("{}") }] as HttpClient)
        service.tokenVerifier = verifier(LEGACY_SIGNING_KEY)

        assert service.getUserFromToken(rs256Token(UNPUBLISHED, "123")).is(User.NULL_USER)
        assert requested.isEmpty()
    }

    private static TokenVerifier verifier(String legacySigningKey) {
        new TokenVerifier(new JwksKeyCache({ -> KEY_SET } as JwksSource, Clock.systemUTC()), legacySigningKey, Clock.systemUTC())
    }

    private static String rs256Token(KeyPair keyPair, String dbId) {
        Instant now = Instant.now()
        Jwts.builder()
                .header().keyId(PUBLISHED_JWK.getId()).type(TokenVerifier.ACCESS_TOKEN_TYPE).and()
                .subject("tester")
                .issuer("https://trevorism.com")
                .audience().add("trevorism.com").and()
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(300)))
                .claim("role", "user")
                .claim("dbId", dbId)
                .signWith(keyPair.getPrivate(), Jwts.SIG.RS256)
                .compact()
    }

    private static String legacyToken(String dbId) {
        Jwts.builder()
                .subject("tester")
                .claim("role", "user")
                .claim("dbId", dbId)
                .expiration(Date.from(Instant.now().plusSeconds(300)))
                .signWith(LEGACY_KEY)
                .compact()
    }

    private static DefaultUserSessionService buildService(HttpClient fakeClient, PropertiesProvider props = null) {
        DefaultUserSessionService service = new DefaultUserSessionService()
        service.singletonClient = fakeClient
        if (props) {
            service.propertiesProvider = props
        }
        return service
    }

    private static LoginRequest login() {
        new LoginRequest(username: "user", password: "pass")
    }
}
