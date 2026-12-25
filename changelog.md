## 2.10.1

Type-check the classes that call Apache HttpClient 5 at compile time, so an upgrade that removes or renames a method there
fails the build instead of failing at runtime. No runtime change.

## 2.10.0

Use micronaut-utility-beans 3.0.3 (micronaut-security-utils 4.1.0): a request whose token arrives while a cold instance
is still loading the published key set waits for it instead of being rejected with 401. Start from a JDK AOT cache
trained at deploy time and compile with C1 only, so a cold instance is ready in about half the time without a burst of
compilation memory.

## 2.9.0

Fetch one app token per instance with micronaut-utility-beans 3.0.2 (secure-http-utils 3.4.0): concurrent callers share
it and it is refreshed a minute before it expires, instead of one token per concurrent request. Each instance accepts up
to 20 concurrent requests, up from App Engine's default of 10, so a normal page load stays on one instance instead of
starting new ones.

## 2.8.0

Upgrade to Micronaut platform 5.2.11 and Gradle 9.9.4, and run controllers on virtual threads
(`thread-selection: AUTO`), so a slow downstream call no longer holds up other requests on the instance. Libraries
aligned with the platform: micronaut-utility-beans 3.0.1 and micronaut-ui-auth 2.0.1. Upgraded gson 2.15.0. Frontend:
axios 1.23.0, cypress 16.7.0, eslint-plugin-vue 10.14.0 and vite 8.4.5.

## 2.7.0

Trust only auth's published key set for access and session tokens (micronaut-utility-beans 3.0.0 and micronaut-ui-auth
2.0.0): tokens signed with the former shared HS512 key are refused, and the key set loads at startup and refreshes in
the background, so requests never fetch keys themselves.

## 2.6.0

Verify access and session tokens with the shared `TokenVerifier` (micronaut-utility-beans 2.3.0, micronaut-ui-auth 1.3.0):
RS256 tokens signed by a key in auth's published key set are accepted alongside legacy HS512 tokens, which still need
`signingKey`.

## 2.5.0

Mark the platform session cookies SameSite=Lax, so browsers no longer attach them to
requests other sites start, apart from following a link. Google and Microsoft sign-ins
and handoffs to Trevorism sites are unchanged.

## 2.4.0

Use PKCE (S256) for Google and Microsoft sign-ins: the state cookie now holds a code
verifier, the provider gets its challenge, and the code exchange sends the verifier, so
an authorization code can only be redeemed by the sign-in that requested it. Log the
provider's error when it refuses a code.

## 2.3.0

When a Google or Microsoft sign-in cannot finish, return to the page it started from,
with a message: the login page with its tenant and return URL, or the app's authorize
page. This covers an expired or superseded attempt, a cancel at the provider, and an
account that cannot sign in, which used to end on a raw 400 or 500. A refused callback
no longer ends a newer sign-in that is still in progress.

## 2.2.0

Bind each Google and Microsoft sign-in to the browser that started it. The login URL now
sets a short-lived state cookie, and the callback finishes the sign-in only when the state
it receives carries the same value; otherwise it returns to the login page without
redeeming the code.

## 2.1.1

Send the login service's internal token when it asks auth to reset a password, ahead of auth requiring one.

## 2.1.0

Finish migration of login to use the ui-auth lib.

## 2.0.0

Add the authorize and logout routes that complete the one time code handoff, so
an app can receive a login on its own host. Restrict return_url to Trevorism
hosts and give the OAuth paths the same HttpOnly session cookie as the password
path.

## 1.3.0

Add cypress test and update dependencies.

## 1.2.0

Update front end dependencies and add unit tests, js unit tests.

## 1.1.0

Updated to latest dependencies.

## 1.0.0

Changed UI to use latest Vuestic/tailwind css and other js components.

## 0.6.0

Major refactor to cleanup controllers and services.

## 0.5.0

Enable Login with Google

## 0.4.0

Enable Login with Microsoft

## 0.3.0

Send a login event to track all Trevorism logins.

## 0.2.0

Pass tenantId in url to login to a tenant

## 0.1.0

Update dependencies and add test/deploy events

## 0.0.1

Initial implementation
