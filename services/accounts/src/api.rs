//! The HTTP API, which nginx serves at `/api/` on the site's own origin.

use crate::account;
use crate::auth::{
    AuthError, GoogleOAuthClient, PENDING_AUTH_TTL, PendingAuthStore, pkce_challenge, random_token, sanitize_return_to,
    sha256_hex,
};
use crate::config::origin_host;
use crate::store::{Account, SESSION_TTL_MS, Store, StoreError};
use axum::extract::{Query, State};
use axum::http::{HeaderMap, HeaderValue, StatusCode, header};
use axum::response::{IntoResponse, Response};
use axum::routing::{get, post};
use axum::{Json, Router};
use serde::{Deserialize, Serialize};
use std::sync::Arc;
use std::time::{SystemTime, UNIX_EPOCH};

pub const VERSION: &str = env!("CARGO_PKG_VERSION");

const SECURE_SESSION_COOKIE: &str = "__Host-skaldoria_session";
const LOCAL_SESSION_COOKIE: &str = "skaldoria_session";
const SESSION_MAX_AGE_SECS: i64 = SESSION_TTL_MS / 1000;
/// Holds a started sign-in's state, so only the browser that started it can finish it.
const SECURE_SIGNIN_COOKIE: &str = "__Host-skaldoria_signin";
const LOCAL_SIGNIN_COOKIE: &str = "skaldoria_signin";
const SIGNIN_MAX_AGE_SECS: u64 = PENDING_AUTH_TTL.as_secs();

/// Sign-in runtime attached when Google OAuth credentials are configured.
pub struct AuthRuntime {
    pub google: GoogleOAuthClient,
    pub pending: PendingAuthStore,
}

impl AuthRuntime {
    pub fn new(google: GoogleOAuthClient) -> AuthRuntime {
        AuthRuntime { google, pending: PendingAuthStore::new() }
    }

    fn session_cookie_name(&self) -> &'static str {
        if self.google.is_https() { SECURE_SESSION_COOKIE } else { LOCAL_SESSION_COOKIE }
    }

    fn signin_cookie_name(&self) -> &'static str {
        if self.google.is_https() { SECURE_SIGNIN_COOKIE } else { LOCAL_SIGNIN_COOKIE }
    }

    fn set_session_cookie(&self, token: &str) -> String {
        self.cookie(self.session_cookie_name(), token, SESSION_MAX_AGE_SECS)
    }

    pub(crate) fn clear_session_cookie(&self) -> String {
        self.cookie(self.session_cookie_name(), "", 0)
    }

    fn set_signin_cookie(&self, oauth_state: &str) -> String {
        self.cookie(self.signin_cookie_name(), oauth_state, SIGNIN_MAX_AGE_SECS)
    }

    fn clear_signin_cookie(&self) -> String {
        self.cookie(self.signin_cookie_name(), "", 0)
    }

    /// `Secure` (which the `__Host-` names require) on https; loopback development is plain http.
    fn cookie(&self, name: &str, value: &str, max_age_secs: impl std::fmt::Display) -> String {
        let secure = if self.google.is_https() { " Secure;" } else { "" };
        format!("{name}={value}; Path=/; HttpOnly;{secure} SameSite=Lax; Max-Age={max_age_secs}")
    }
}

#[derive(Clone)]
pub struct AppState {
    pub store: Arc<Store>,
    pub auth: Option<Arc<AuthRuntime>>,
}

pub fn router(state: AppState) -> Router {
    Router::new()
        .route("/api/health", get(health))
        .route("/api/me", get(me))
        .route("/api/auth/google", get(start_google_sign_in))
        .route("/api/auth/google/callback", get(finish_google_sign_in))
        .route("/api/auth/logout", post(logout))
        .route("/api/account", get(account::overview))
        .route("/api/account/sessions/end", post(account::end_session))
        .route("/api/account/sessions/end-others", post(account::end_other_sessions))
        .route("/api/account/export", get(account::export))
        .route("/api/account/delete", post(account::delete))
        .with_state(state)
}

#[derive(Serialize)]
struct Health {
    ok: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    version: Option<&'static str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    schema: Option<u32>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct MeResponse {
    signed_in: bool,
    sign_in_available: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    account: Option<Account>,
}

#[derive(Serialize)]
pub(crate) struct OkResponse {
    pub ok: bool,
}

/// The account a request's session cookie belongs to.
pub(crate) struct SignedIn {
    pub account: Account,
    pub token_hash: String,
}

enum SessionLookup {
    /// No session cookie.
    Absent,
    /// A cookie the database no longer knows: signed out elsewhere, idle too long, or deleted.
    Stale,
    Valid(SignedIn),
}

#[derive(Serialize)]
struct ErrorBody {
    error: &'static str,
}

#[derive(Deserialize)]
struct StartAuthQuery {
    return_to: Option<String>,
}

#[derive(Deserialize)]
struct CallbackQuery {
    code: Option<String>,
    state: Option<String>,
    error: Option<String>,
}

/// `GET /api/health`: the service answers and can read its database.
async fn health(State(state): State<AppState>) -> Response {
    let store = Arc::clone(&state.store);
    let response = match tokio::task::spawn_blocking(move || store.schema_version()).await {
        Ok(Ok(schema)) => Json(Health { ok: true, version: Some(VERSION), schema: Some(schema) }).into_response(),
        failure => {
            eprintln!("health check failed: {failure:?}");
            (StatusCode::SERVICE_UNAVAILABLE, Json(Health { ok: false, version: None, schema: None })).into_response()
        }
    };
    no_store(response)
}

/// `GET /api/me`: reports whether sign-in is available on this host and who is signed in.
async fn me(State(state): State<AppState>, headers: HeaderMap) -> Response {
    let Some(auth) = auth_for_host(&state, &headers) else {
        return no_store(
            Json(MeResponse { signed_in: false, sign_in_available: false, account: None }).into_response(),
        );
    };
    let signed_out = || Json(MeResponse { signed_in: false, sign_in_available: true, account: None }).into_response();
    match lookup_session(&state, auth, &headers).await {
        Ok(SessionLookup::Valid(signed_in)) => no_store(
            Json(MeResponse { signed_in: true, sign_in_available: true, account: Some(signed_in.account) })
                .into_response(),
        ),
        Ok(SessionLookup::Absent) => no_store(signed_out()),
        Ok(SessionLookup::Stale) => {
            let mut response = signed_out();
            append_set_cookie(&mut response, &auth.clear_session_cookie());
            no_store(response)
        }
        Err(response) => response,
    }
}

async fn lookup_session(state: &AppState, auth: &AuthRuntime, headers: &HeaderMap) -> Result<SessionLookup, Response> {
    let Some(token) = read_cookie(headers, auth.session_cookie_name()) else {
        return Ok(SessionLookup::Absent);
    };
    let token_hash = sha256_hex(&token);
    let lookup_hash = token_hash.clone();
    let now = now_ms();
    let found =
        with_store(state, "Could not verify session", move |store| store.authenticate_session(&lookup_hash, now))
            .await?;
    Ok(match found {
        Some(account) => SessionLookup::Valid(SignedIn { account, token_hash }),
        None => SessionLookup::Stale,
    })
}

/// The signed-in account behind a request, or the refusal to send instead: 404 where accounts
/// aren't offered, 401 without a valid session (clearing a stale cookie).
pub(crate) async fn require_signed_in<'a>(
    state: &'a AppState,
    headers: &HeaderMap,
) -> Result<(&'a AuthRuntime, SignedIn), Response> {
    let Some(auth) = auth_for_host(state, headers) else {
        return Err(error_response(StatusCode::NOT_FOUND, "Accounts are not available on this host"));
    };
    match lookup_session(state, auth, headers).await? {
        SessionLookup::Valid(signed_in) => Ok((auth, signed_in)),
        SessionLookup::Absent => Err(error_response(StatusCode::UNAUTHORIZED, "Sign in first")),
        SessionLookup::Stale => {
            let mut response = error_response(StatusCode::UNAUTHORIZED, "Sign in first");
            append_set_cookie(&mut response, &auth.clear_session_cookie());
            Err(response)
        }
    }
}

/// The reason a 500 gives when the database fails. What was being done, and how it failed, go to
/// the journal; the page already says what it was trying to do.
const DATABASE_FAILED: &str = "The accounts database failed";

/// Runs database work off the async threads. A database error or a panic becomes a 500 saying the
/// database failed; `failure` (what was being done) and the details go to the journal only.
pub(crate) async fn with_store<T: Send + 'static>(
    state: &AppState,
    failure: &'static str,
    work: impl FnOnce(&Store) -> Result<T, StoreError> + Send + 'static,
) -> Result<T, Response> {
    let store = Arc::clone(&state.store);
    match tokio::task::spawn_blocking(move || work(&store)).await {
        Ok(Ok(value)) => Ok(value),
        Ok(Err(error)) => {
            eprintln!("{failure}: {error}");
            Err(error_response(StatusCode::INTERNAL_SERVER_ERROR, DATABASE_FAILED))
        }
        Err(error) => {
            eprintln!("{failure}: {error}");
            Err(error_response(StatusCode::INTERNAL_SERVER_ERROR, DATABASE_FAILED))
        }
    }
}

/// `GET /api/auth/google`: starts the PKCE OAuth 2.0 flow and redirects to Google.
async fn start_google_sign_in(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(query): Query<StartAuthQuery>,
) -> Response {
    let Some(auth) = auth_for_host(&state, &headers) else {
        return error_response(StatusCode::NOT_FOUND, "Sign-in is not available on this host");
    };
    let (oauth_state, verifier) = match (random_token(32), random_token(32)) {
        (Ok(oauth_state), Ok(verifier)) => (oauth_state, verifier),
        (Err(error), _) | (_, Err(error)) => {
            eprintln!("generating oauth state failed: {error}");
            return error_response(StatusCode::INTERNAL_SERVER_ERROR, "Could not start sign-in");
        }
    };
    let challenge = pkce_challenge(&verifier);
    let return_to = sanitize_return_to(query.return_to.as_deref());
    let location = auth.google.authorize_url(&oauth_state, &challenge);
    let signin_cookie = auth.set_signin_cookie(&oauth_state);
    auth.pending.insert(oauth_state, verifier, return_to);
    redirect_see_other(&location, &[&signin_cookie])
}

/// `GET /api/auth/google/callback`: checks that this browser started the sign-in, exchanges the
/// code with Google, and sets the session cookie. The sign-in cookie goes, whatever the outcome.
async fn finish_google_sign_in(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(query): Query<CallbackQuery>,
) -> Response {
    let Some(auth) = auth_for_host(&state, &headers) else {
        return error_response(StatusCode::NOT_FOUND, "Sign-in is not available on this host");
    };
    let mut response = complete_google_sign_in(&state, auth, &headers, query).await;
    append_set_cookie(&mut response, &auth.clear_signin_cookie());
    response
}

async fn complete_google_sign_in(
    state: &AppState,
    auth: &AuthRuntime,
    headers: &HeaderMap,
    query: CallbackQuery,
) -> Response {
    let Some(oauth_state) = query.state.as_deref().filter(|s| !s.is_empty()) else {
        return error_response(StatusCode::BAD_REQUEST, "Missing sign-in state");
    };
    // Only the browser that started this sign-in holds its state in a cookie. Without this check,
    // someone could approve a sign-in with their own Google account and send you the link back
    // here, signing your browser in to their account, where your drafts would then sync.
    if read_cookie(headers, auth.signin_cookie_name()).as_deref() != Some(oauth_state) {
        return error_response(StatusCode::FORBIDDEN, "This sign-in was started in another browser");
    }
    if query.error.is_some() {
        let target = auth.pending.take(oauth_state).map(|pending| pending.return_to).unwrap_or_else(|| "/".into());
        return redirect_see_other(&target, &[]);
    }
    let Some(code) = query.code.as_deref().filter(|s| !s.is_empty()) else {
        return error_response(StatusCode::BAD_REQUEST, "Missing authorization code");
    };
    let Some(pending) = auth.pending.take(oauth_state) else {
        return error_response(StatusCode::BAD_REQUEST, "Invalid or expired sign-in state");
    };
    let google_user = match auth.google.exchange_code_and_fetch_user(code, &pending.verifier).await {
        Ok(user) => user,
        Err(AuthError::UnverifiedEmail) => {
            return error_response(StatusCode::FORBIDDEN, "Your Google account email must be verified");
        }
        Err(error) => {
            eprintln!("google sign-in callback failed: {error}");
            return error_response(StatusCode::BAD_GATEWAY, "Google sign-in could not be completed");
        }
    };
    let session_token = match random_token(32) {
        Ok(token) => token,
        Err(error) => {
            eprintln!("generating session token failed: {error}");
            return error_response(StatusCode::INTERNAL_SERVER_ERROR, "Could not create session");
        }
    };
    let token_hash = sha256_hex(&session_token);
    let store = Arc::clone(&state.store);
    let now = now_ms();
    let created = tokio::task::spawn_blocking(move || {
        let account = store.upsert_google_account(&google_user.subject, &google_user.email, &google_user.name, now)?;
        store.create_session(&token_hash, &account.id, now)
    })
    .await;
    match created {
        Ok(Ok(())) => redirect_see_other(&pending.return_to, &[&auth.set_session_cookie(&session_token)]),
        failure => {
            eprintln!("saving session failed: {failure:?}");
            error_response(StatusCode::INTERNAL_SERVER_ERROR, "Could not save session")
        }
    }
}

/// `POST /api/auth/logout`: deletes the current session and clears its cookie. Requires JSON and
/// same-origin proof.
async fn logout(State(state): State<AppState>, headers: HeaderMap) -> Response {
    if let Err(response) = verify_json_same_origin(&headers, state.auth.as_deref()) {
        return response;
    }
    let cookie_name = state.auth.as_deref().map_or(SECURE_SESSION_COOKIE, AuthRuntime::session_cookie_name);
    if let Some(token) = read_cookie(&headers, cookie_name) {
        let token_hash = sha256_hex(&token);
        let store = Arc::clone(&state.store);
        // Both layers count: a database error leaves the session valid, so it isn't a sign-out.
        match tokio::task::spawn_blocking(move || store.delete_session(&token_hash)).await {
            Ok(Ok(_existed)) => {}
            failure => {
                eprintln!("deleting session failed: {failure:?}");
                return error_response(StatusCode::INTERNAL_SERVER_ERROR, DATABASE_FAILED);
            }
        }
    }
    let mut response = Json(OkResponse { ok: true }).into_response();
    let clear = state
        .auth
        .as_deref()
        .map(AuthRuntime::clear_session_cookie)
        .unwrap_or_else(|| format!("{SECURE_SESSION_COOKIE}=; Path=/; HttpOnly; Secure; SameSite=Lax; Max-Age=0"));
    append_set_cookie(&mut response, &clear);
    no_store(response)
}

/// Returns the sign-in runtime only when Google sign-in is configured AND the request arrived for
/// the configured public host (never on a LAN IP).
fn auth_for_host<'a>(state: &'a AppState, headers: &HeaderMap) -> Option<&'a AuthRuntime> {
    let auth = state.auth.as_deref()?;
    let request_host = headers.get(header::HOST)?.to_str().ok()?.trim();
    if hosts_match(request_host, auth.google.public_host(), auth.google.is_https()) { Some(auth) } else { None }
}

/// State-changing requests must be JSON and carry an `Origin` matching the site's own origin.
pub(crate) fn verify_json_same_origin(headers: &HeaderMap, auth: Option<&AuthRuntime>) -> Result<(), Response> {
    let content_type = headers
        .get(header::CONTENT_TYPE)
        .and_then(|v| v.to_str().ok())
        .unwrap_or("")
        .split(';')
        .next()
        .unwrap_or("")
        .trim();
    if !content_type.eq_ignore_ascii_case("application/json") {
        return Err(error_response(StatusCode::UNSUPPORTED_MEDIA_TYPE, "Expected application/json"));
    }
    let Some(origin) = headers.get(header::ORIGIN).and_then(|v| v.to_str().ok()).map(str::trim) else {
        return Err(error_response(StatusCode::FORBIDDEN, "Missing Origin header"));
    };
    let is_https = origin.starts_with("https://");
    if !(is_https || origin.starts_with("http://")) {
        return Err(error_response(StatusCode::FORBIDDEN, "Invalid Origin header"));
    }
    let origin_authority = origin_host(origin);
    if origin_authority.is_empty() || origin_authority.contains('/') {
        return Err(error_response(StatusCode::FORBIDDEN, "Invalid Origin header"));
    }
    let Some(request_host) = headers.get(header::HOST).and_then(|v| v.to_str().ok()).map(str::trim) else {
        return Err(error_response(StatusCode::FORBIDDEN, "Missing Host header"));
    };
    if !hosts_match(request_host, origin_authority, is_https) {
        return Err(error_response(StatusCode::FORBIDDEN, "Origin does not match host"));
    }
    if let Some(auth) = auth
        && hosts_match(request_host, auth.google.public_host(), auth.google.is_https())
        && !origin.eq_ignore_ascii_case(auth.google.public_origin())
    {
        return Err(error_response(StatusCode::FORBIDDEN, "Origin does not match site origin"));
    }
    Ok(())
}

fn hosts_match(a: &str, b: &str, is_https: bool) -> bool {
    strip_default_port(a, is_https).eq_ignore_ascii_case(strip_default_port(b, is_https))
}

fn strip_default_port(authority: &str, is_https: bool) -> &str {
    let suffix = if is_https { ":443" } else { ":80" };
    authority.strip_suffix(suffix).unwrap_or(authority)
}

fn read_cookie(headers: &HeaderMap, name: &str) -> Option<String> {
    for raw in headers.get_all(header::COOKIE) {
        let Ok(text) = raw.to_str() else {
            continue;
        };
        for pair in text.split(';') {
            let Some((key, value)) = pair.trim().split_once('=') else {
                continue;
            };
            if key.trim() == name {
                let value = value.trim();
                if !value.is_empty() {
                    return Some(value.to_string());
                }
            }
        }
    }
    None
}

fn redirect_see_other(location: &str, cookies: &[&str]) -> Response {
    let mut response = StatusCode::SEE_OTHER.into_response();
    if let Ok(value) = HeaderValue::from_str(location) {
        response.headers_mut().insert(header::LOCATION, value);
    }
    for cookie in cookies {
        append_set_cookie(&mut response, cookie);
    }
    no_store(response)
}

pub(crate) fn error_response(status: StatusCode, error: &'static str) -> Response {
    no_store((status, Json(ErrorBody { error })).into_response())
}

pub(crate) fn append_set_cookie(response: &mut Response, cookie: &str) {
    if let Ok(value) = HeaderValue::from_str(cookie) {
        response.headers_mut().append(header::SET_COOKIE, value);
    }
}

pub(crate) fn no_store(mut response: Response) -> Response {
    response.headers_mut().insert(header::CACHE_CONTROL, HeaderValue::from_static("no-store"));
    response
}

pub(crate) fn now_ms() -> i64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map_or(0, |d| i64::try_from(d.as_millis()).unwrap_or(i64::MAX))
}

#[cfg(test)]
pub(crate) mod tests {
    use super::*;
    use crate::auth::GoogleEndpoints;
    use crate::config::GoogleConfig;
    use crate::store::SCHEMA_VERSION;
    use crate::store::tests::TempDatabase;
    use axum::Form;
    use axum::body::{Body, to_bytes};
    use axum::http::Request;
    use std::collections::HashMap;
    use std::sync::Mutex;
    use tower::ServiceExt;

    #[derive(Clone, Default)]
    struct FakeGoogleState {
        expected_challenge: Arc<Mutex<Option<String>>>,
        email_verified: bool,
        subject: String,
        email: String,
        name: String,
    }

    async fn spawn_fake_google(state: FakeGoogleState) -> (GoogleEndpoints, tokio::task::JoinHandle<()>) {
        async fn token(
            State(state): State<FakeGoogleState>,
            Form(form): Form<HashMap<String, String>>,
        ) -> impl IntoResponse {
            if form.get("grant_type").map(String::as_str) != Some("authorization_code")
                || form.get("client_id").map(String::as_str) != Some("test-client-id")
                || form.get("client_secret").map(String::as_str) != Some("test-client-secret")
                || form.get("code").map(String::as_str) != Some("valid-auth-code")
                || form.get("redirect_uri").map(String::as_str)
                    != Some("https://skaldoria.app/api/auth/google/callback")
            {
                return (StatusCode::BAD_REQUEST, Json(serde_json::json!({ "error": "invalid_grant" })))
                    .into_response();
            }
            let verifier = form.get("code_verifier").cloned().unwrap_or_default();
            if let Some(expected) = state.expected_challenge.lock().unwrap().as_deref()
                && pkce_challenge(&verifier) != expected
            {
                return (StatusCode::BAD_REQUEST, Json(serde_json::json!({ "error": "invalid_pkce" }))).into_response();
            }
            Json(serde_json::json!({ "access_token": "fake-google-access-token", "token_type": "Bearer" }))
                .into_response()
        }

        async fn userinfo(State(state): State<FakeGoogleState>, headers: HeaderMap) -> impl IntoResponse {
            if headers.get(header::AUTHORIZATION).and_then(|v| v.to_str().ok())
                != Some("Bearer fake-google-access-token")
            {
                return StatusCode::UNAUTHORIZED.into_response();
            }
            Json(serde_json::json!({
                "sub": state.subject,
                "email": state.email,
                "email_verified": state.email_verified,
                "name": state.name,
            }))
            .into_response()
        }

        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        let app = Router::new().route("/token", post(token)).route("/userinfo", get(userinfo)).with_state(state);
        let handle = tokio::spawn(async move {
            let _ = axum::serve(listener, app).await;
        });
        let base = format!("http://{addr}");
        (
            GoogleEndpoints {
                authorize_url: format!("{base}/authorize"),
                token_url: format!("{base}/token"),
                userinfo_url: format!("{base}/userinfo"),
            },
            handle,
        )
    }

    fn state_without_google(file: &TempDatabase) -> AppState {
        AppState { store: Arc::new(Store::open(&file.0).unwrap()), auth: None }
    }

    pub(crate) fn state_with_google(file: &TempDatabase, endpoints: GoogleEndpoints) -> AppState {
        let config = GoogleConfig {
            client_id: "test-client-id".into(),
            client_secret: "test-client-secret".into(),
            public_origin: "https://skaldoria.app".into(),
        };
        let google = GoogleOAuthClient::new(config, endpoints).unwrap();
        AppState { store: Arc::new(Store::open(&file.0).unwrap()), auth: Some(Arc::new(AuthRuntime::new(google))) }
    }

    pub(crate) async fn send(app: &Router, request: Request<Body>) -> (StatusCode, HeaderMap, Vec<u8>) {
        let response = app.clone().oneshot(request).await.unwrap();
        let status = response.status();
        let headers = response.headers().clone();
        let body = to_bytes(response.into_body(), 1 << 16).await.unwrap().to_vec();
        (status, headers, body)
    }

    fn query_param(url: &str, name: &str) -> Option<String> {
        let query = url.split_once('?')?.1;
        for pair in query.split('&') {
            if let Some((k, v)) = pair.split_once('=')
                && k == name
            {
                return Some(v.to_string());
            }
        }
        None
    }

    #[tokio::test]
    async fn health_reports_the_release_and_its_schema() {
        let file = TempDatabase::new();
        let app = router(state_without_google(&file));
        let (status, headers, body) = send(&app, Request::get("/api/health").body(Body::empty()).unwrap()).await;
        assert_eq!(status, StatusCode::OK);
        assert_eq!(headers.get(header::CACHE_CONTROL).unwrap(), "no-store");
        let health: serde_json::Value = serde_json::from_slice(&body).unwrap();
        assert_eq!(health, serde_json::json!({ "ok": true, "version": VERSION, "schema": SCHEMA_VERSION }));
    }

    #[tokio::test]
    async fn unconfigured_service_reports_sign_in_unavailable() {
        let file = TempDatabase::new();
        let app = router(state_without_google(&file));
        let (status, _, body) =
            send(&app, Request::get("/api/me").header(header::HOST, "skaldoria.app").body(Body::empty()).unwrap())
                .await;
        assert_eq!(status, StatusCode::OK);
        let me: serde_json::Value = serde_json::from_slice(&body).unwrap();
        assert_eq!(me, serde_json::json!({ "signedIn": false, "signInAvailable": false }));

        let (start_status, _, _) = send(
            &app,
            Request::get("/api/auth/google").header(header::HOST, "skaldoria.app").body(Body::empty()).unwrap(),
        )
        .await;
        assert_eq!(start_status, StatusCode::NOT_FOUND);
    }

    #[tokio::test]
    async fn full_google_sign_in_session_and_logout_flow_against_fake_provider() {
        let file = TempDatabase::new();
        let fake = FakeGoogleState {
            expected_challenge: Arc::new(Mutex::new(None)),
            email_verified: true,
            subject: "google-sub-42".into(),
            email: "ada@example.org".into(),
            name: "Ada Lovelace".into(),
        };
        let (endpoints, server_task) = spawn_fake_google(fake.clone()).await;
        let app = router(state_with_google(&file, endpoints));

        // LAN requests never expose sign-in.
        let (lan_status, _, lan_body) =
            send(&app, Request::get("/api/me").header(header::HOST, "192.168.0.29:8090").body(Body::empty()).unwrap())
                .await;
        assert_eq!(lan_status, StatusCode::OK);
        assert_eq!(
            serde_json::from_slice::<serde_json::Value>(&lan_body).unwrap(),
            serde_json::json!({ "signedIn": false, "signInAvailable": false })
        );

        // Public host sees signInAvailable: true.
        let (_, _, me_body) =
            send(&app, Request::get("/api/me").header(header::HOST, "skaldoria.app").body(Body::empty()).unwrap())
                .await;
        assert_eq!(
            serde_json::from_slice::<serde_json::Value>(&me_body).unwrap(),
            serde_json::json!({ "signedIn": false, "signInAvailable": true })
        );

        // Start sign-in with return_to pointing to Writer.
        let (start_status, start_headers, _) = send(
            &app,
            Request::get("/api/auth/google?return_to=%2F%23%2Fwriter")
                .header(header::HOST, "skaldoria.app")
                .body(Body::empty())
                .unwrap(),
        )
        .await;
        assert_eq!(start_status, StatusCode::SEE_OTHER);
        let location = start_headers.get(header::LOCATION).unwrap().to_str().unwrap();
        assert_eq!(query_param(location, "client_id").as_deref(), Some("test-client-id"));
        assert_eq!(query_param(location, "code_challenge_method").as_deref(), Some("S256"));
        assert_eq!(query_param(location, "scope").as_deref(), Some("openid%20email%20profile"));
        let oauth_state = query_param(location, "state").unwrap();
        let challenge = query_param(location, "code_challenge").unwrap();
        *fake.expected_challenge.lock().unwrap() = Some(challenge);
        let signin_cookie = set_cookies(&start_headers).get("__Host-skaldoria_signin").cloned().unwrap();
        assert_eq!(signin_cookie, oauth_state);
        let browser = format!("__Host-skaldoria_signin={signin_cookie}");

        // Callback exchanges the code, verifies PKCE, creates the account and sets a __Host- cookie.
        let callback_uri = format!("/api/auth/google/callback?code=valid-auth-code&state={oauth_state}");
        let callback = || {
            Request::get(&callback_uri)
                .header(header::HOST, "skaldoria.app")
                .header(header::COOKIE, &browser)
                .body(Body::empty())
                .unwrap()
        };
        let (cb_status, cb_headers, _) = send(&app, callback()).await;
        assert_eq!(cb_status, StatusCode::SEE_OTHER);
        assert_eq!(cb_headers.get(header::LOCATION).unwrap(), "/#/writer");
        let set_cookie = cb_headers.get(header::SET_COOKIE).unwrap().to_str().unwrap();
        assert!(set_cookie.starts_with("__Host-skaldoria_session="), "{set_cookie}");
        assert!(set_cookie.contains("HttpOnly"), "{set_cookie}");
        assert!(set_cookie.contains("Secure"), "{set_cookie}");
        assert!(set_cookie.contains("SameSite=Lax"), "{set_cookie}");
        assert!(set_cookie.contains("Path=/"), "{set_cookie}");
        let cookie_pair = set_cookie.split(';').next().unwrap();

        // Replaying the same state is rejected, even from the browser that started it.
        let (replay_status, _, _) = send(&app, callback()).await;
        assert_eq!(replay_status, StatusCode::BAD_REQUEST);

        // /api/me now identifies the signed-in account.
        let (me_status, _, signed_in_body) = send(
            &app,
            Request::get("/api/me")
                .header(header::HOST, "skaldoria.app")
                .header(header::COOKIE, cookie_pair)
                .body(Body::empty())
                .unwrap(),
        )
        .await;
        assert_eq!(me_status, StatusCode::OK);
        let me_json: serde_json::Value = serde_json::from_slice(&signed_in_body).unwrap();
        assert_eq!(me_json["signedIn"], true);
        assert_eq!(me_json["account"]["email"], "ada@example.org");
        assert_eq!(me_json["account"]["name"], "Ada Lovelace");

        // Logout rejects cross-origin or non-JSON requests.
        let (bad_origin, _, _) = send(
            &app,
            Request::post("/api/auth/logout")
                .header(header::HOST, "skaldoria.app")
                .header(header::ORIGIN, "https://evil.example")
                .header(header::CONTENT_TYPE, "application/json")
                .header(header::COOKIE, cookie_pair)
                .body(Body::from("{}"))
                .unwrap(),
        )
        .await;
        assert_eq!(bad_origin, StatusCode::FORBIDDEN);

        let (bad_ct, _, _) = send(
            &app,
            Request::post("/api/auth/logout")
                .header(header::HOST, "skaldoria.app")
                .header(header::ORIGIN, "https://skaldoria.app")
                .header(header::CONTENT_TYPE, "text/plain")
                .header(header::COOKIE, cookie_pair)
                .body(Body::from("{}"))
                .unwrap(),
        )
        .await;
        assert_eq!(bad_ct, StatusCode::UNSUPPORTED_MEDIA_TYPE);

        // Valid logout clears the cookie and invalidates the session in SQLite.
        let (logout_status, logout_headers, _) = send(
            &app,
            Request::post("/api/auth/logout")
                .header(header::HOST, "skaldoria.app")
                .header(header::ORIGIN, "https://skaldoria.app")
                .header(header::CONTENT_TYPE, "application/json")
                .header(header::COOKIE, cookie_pair)
                .body(Body::from("{}"))
                .unwrap(),
        )
        .await;
        assert_eq!(logout_status, StatusCode::OK);
        assert!(logout_headers.get(header::SET_COOKIE).unwrap().to_str().unwrap().contains("Max-Age=0"));

        // The old cookie no longer authenticates.
        let (_, after_headers, after_body) = send(
            &app,
            Request::get("/api/me")
                .header(header::HOST, "skaldoria.app")
                .header(header::COOKIE, cookie_pair)
                .body(Body::empty())
                .unwrap(),
        )
        .await;
        assert_eq!(
            serde_json::from_slice::<serde_json::Value>(&after_body).unwrap(),
            serde_json::json!({ "signedIn": false, "signInAvailable": true })
        );
        assert!(after_headers.get(header::SET_COOKIE).unwrap().to_str().unwrap().contains("Max-Age=0"));

        server_task.abort();
    }

    #[tokio::test]
    async fn cancelled_consent_and_unverified_email_are_handled_safely() {
        let file = TempDatabase::new();
        let fake = FakeGoogleState {
            expected_challenge: Arc::new(Mutex::new(None)),
            email_verified: false,
            subject: "sub-unverified".into(),
            email: "unverified@example.org".into(),
            name: "No".into(),
        };
        let (endpoints, server_task) = spawn_fake_google(fake).await;
        let app = router(state_with_google(&file, endpoints));

        // Open-redirect attempt falls back to "/", and cancelling consent returns there with no cookie.
        let (_, start_headers, _) = send(
            &app,
            Request::get("/api/auth/google?return_to=//evil.example/phish")
                .header(header::HOST, "skaldoria.app")
                .body(Body::empty())
                .unwrap(),
        )
        .await;
        let state_cancel =
            query_param(start_headers.get(header::LOCATION).unwrap().to_str().unwrap(), "state").unwrap();
        let (cancel_status, cancel_headers, _) = send(
            &app,
            Request::get(format!("/api/auth/google/callback?error=access_denied&state={state_cancel}"))
                .header(header::HOST, "skaldoria.app")
                .header(header::COOKIE, format!("__Host-skaldoria_signin={state_cancel}"))
                .body(Body::empty())
                .unwrap(),
        )
        .await;
        assert_eq!(cancel_status, StatusCode::SEE_OTHER);
        assert_eq!(cancel_headers.get(header::LOCATION).unwrap(), "/");
        assert!(!set_cookies(&cancel_headers).contains_key("__Host-skaldoria_session"));

        // Unverified email is refused with 403 and no cookie.
        let (_, start2_headers, _) = send(
            &app,
            Request::get("/api/auth/google").header(header::HOST, "skaldoria.app").body(Body::empty()).unwrap(),
        )
        .await;
        let state_unverified =
            query_param(start2_headers.get(header::LOCATION).unwrap().to_str().unwrap(), "state").unwrap();
        let (refused_status, refused_headers, _) = send(
            &app,
            Request::get(format!("/api/auth/google/callback?code=valid-auth-code&state={state_unverified}"))
                .header(header::HOST, "skaldoria.app")
                .header(header::COOKIE, format!("__Host-skaldoria_signin={state_unverified}"))
                .body(Body::empty())
                .unwrap(),
        )
        .await;
        assert_eq!(refused_status, StatusCode::FORBIDDEN);
        assert!(!set_cookies(&refused_headers).contains_key("__Host-skaldoria_session"));

        server_task.abort();
    }

    /// The cookie pairs a response sets, by name.
    fn set_cookies(headers: &HeaderMap) -> HashMap<String, String> {
        headers
            .get_all(header::SET_COOKIE)
            .iter()
            .filter_map(|value| value.to_str().ok())
            .filter_map(|cookie| cookie.split(';').next()?.split_once('='))
            .map(|(name, value)| (name.to_string(), value.to_string()))
            .collect()
    }

    #[tokio::test]
    async fn a_sign_in_finishes_only_in_the_browser_that_started_it() {
        let file = TempDatabase::new();
        let fake = FakeGoogleState {
            expected_challenge: Arc::new(Mutex::new(None)),
            email_verified: true,
            subject: "attacker-sub".into(),
            email: "attacker@example.org".into(),
            name: "Mallory".into(),
        };
        let (endpoints, server_task) = spawn_fake_google(fake).await;
        let app = router(state_with_google(&file, endpoints));

        // The attacker starts a sign-in and approves it at Google with their own account...
        let (_, started, _) = send(
            &app,
            Request::get("/api/auth/google").header(header::HOST, "skaldoria.app").body(Body::empty()).unwrap(),
        )
        .await;
        let oauth_state = query_param(started.get(header::LOCATION).unwrap().to_str().unwrap(), "state").unwrap();
        assert_eq!(set_cookies(&started).get("__Host-skaldoria_signin"), Some(&oauth_state));

        // ...then sends the victim the callback link. The victim's browser has no matching cookie,
        // so it must not end up signed in to the attacker's account.
        let link = format!("/api/auth/google/callback?code=valid-auth-code&state={oauth_state}");
        for victim_cookie in [None, Some("__Host-skaldoria_signin=some-other-sign-in")] {
            let mut request = Request::get(&link).header(header::HOST, "skaldoria.app");
            if let Some(cookie) = victim_cookie {
                request = request.header(header::COOKIE, cookie);
            }
            let (status, headers, _) = send(&app, request.body(Body::empty()).unwrap()).await;
            assert_eq!(status, StatusCode::FORBIDDEN, "victim cookie {victim_cookie:?}");
            assert!(!set_cookies(&headers).contains_key("__Host-skaldoria_session"));
        }

        // The cookie is what tells them apart: the browser that started it finishes, and its
        // sign-in cookie is cleared.
        let (status, headers, _) = send(
            &app,
            Request::get(&link)
                .header(header::HOST, "skaldoria.app")
                .header(header::COOKIE, format!("__Host-skaldoria_signin={oauth_state}"))
                .body(Body::empty())
                .unwrap(),
        )
        .await;
        assert_eq!(status, StatusCode::SEE_OTHER);
        let cookies = set_cookies(&headers);
        assert!(cookies.contains_key("__Host-skaldoria_session"));
        assert_eq!(cookies.get("__Host-skaldoria_signin").map(String::as_str), Some(""));

        server_task.abort();
    }

    #[tokio::test]
    async fn anything_else_is_not_found() {
        let file = TempDatabase::new();
        let app = router(state_without_google(&file));
        assert_eq!(send(&app, Request::get("/api/tags").body(Body::empty()).unwrap()).await.0, StatusCode::NOT_FOUND);
        assert_eq!(send(&app, Request::get("/health").body(Body::empty()).unwrap()).await.0, StatusCode::NOT_FOUND);
    }
}
