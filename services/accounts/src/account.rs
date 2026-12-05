//! The account page's API: who you are, your signed-in devices, your data, and deleting it all.
//! Every call needs a session on the public site; every change also needs JSON from its origin.

use crate::api::{
    AppState, AuthRuntime, OkResponse, SignedIn, append_set_cookie, error_response, no_store, now_ms,
    require_signed_in, verify_json_same_origin, with_store,
};
use crate::export::AccountExport;
use axum::Json;
use axum::body::Bytes;
use axum::extract::State;
use axum::http::{HeaderMap, HeaderValue, StatusCode, header};
use axum::response::{IntoResponse, Response};
use serde::de::DeserializeOwned;
use serde::{Deserialize, Serialize};

/// A device is named by the first 16 hex digits of its session's hash: enough to tell an
/// account's devices apart, and nothing about the token itself.
const HANDLE_LENGTH: usize = 16;

fn handle_of(token_hash: &str) -> &str {
    token_hash.get(..HANDLE_LENGTH).unwrap_or(token_hash)
}

#[derive(Serialize)]
struct Overview {
    account: ProfileView,
    sessions: Vec<SessionView>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct ProfileView {
    email: String,
    name: String,
    created_at: i64,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct SessionView {
    handle: String,
    created_at: i64,
    last_used_at: i64,
    current: bool,
}

#[derive(Deserialize)]
struct EndSessionRequest {
    handle: String,
}

#[derive(Deserialize)]
struct NoFields {}

#[derive(Deserialize)]
struct DeleteRequest {
    email: String,
}

#[derive(Serialize)]
struct EndedResponse {
    ended: usize,
}

/// `GET /api/account`: the profile and the devices signed in, this one marked.
pub(crate) async fn overview(State(state): State<AppState>, headers: HeaderMap) -> Response {
    let (_, signed_in) = match require_signed_in(&state, &headers).await {
        Ok(found) => found,
        Err(refusal) => return refusal,
    };
    let account_id = signed_in.account.id.clone();
    let now = now_ms();
    let loaded = with_store(&state, "Could not load the account", move |store| {
        Ok((store.account_profile(&account_id)?, store.live_sessions(&account_id, now)?))
    })
    .await;
    match loaded {
        Ok((Some(profile), sessions)) => no_store(
            Json(Overview {
                account: ProfileView { email: profile.email, name: profile.name, created_at: profile.created_at },
                sessions: sessions
                    .iter()
                    .map(|session| SessionView {
                        handle: handle_of(&session.token_hash).to_string(),
                        created_at: session.created_at,
                        last_used_at: session.last_used_at,
                        current: session.token_hash == signed_in.token_hash,
                    })
                    .collect(),
            })
            .into_response(),
        ),
        // Deleted between the session check and here.
        Ok((None, _)) => error_response(StatusCode::UNAUTHORIZED, "Sign in first"),
        Err(response) => response,
    }
}

/// `POST /api/account/sessions/end` `{"handle": …}`: signs out one of your other devices.
pub(crate) async fn end_session(State(state): State<AppState>, headers: HeaderMap, body: Bytes) -> Response {
    let (_, signed_in, request) = match signed_in_change::<EndSessionRequest>(&state, &headers, &body).await {
        Ok(change) => change,
        Err(refusal) => return refusal,
    };
    if request.handle == handle_of(&signed_in.token_hash) {
        return error_response(StatusCode::CONFLICT, "That is this device; use Sign out instead");
    }
    let account_id = signed_in.account.id;
    let now = now_ms();
    let ended = with_store(&state, "Could not sign that device out", move |store| {
        let target = store
            .live_sessions(&account_id, now)?
            .into_iter()
            .find(|session| handle_of(&session.token_hash) == request.handle);
        match target {
            Some(session) => store.end_account_session(&account_id, &session.token_hash),
            None => Ok(false),
        }
    })
    .await;
    match ended {
        Ok(true) => no_store(Json(OkResponse { ok: true }).into_response()),
        // 410, not 404: a 404 means accounts aren't offered on this host at all.
        Ok(false) => error_response(StatusCode::GONE, "That device is already signed out"),
        Err(response) => response,
    }
}

/// `POST /api/account/sessions/end-others` `{}`: signs out every device but this one.
pub(crate) async fn end_other_sessions(State(state): State<AppState>, headers: HeaderMap, body: Bytes) -> Response {
    let (_, signed_in, NoFields {}) = match signed_in_change::<NoFields>(&state, &headers, &body).await {
        Ok(change) => change,
        Err(refusal) => return refusal,
    };
    let SignedIn { account, token_hash } = signed_in;
    let ended = with_store(&state, "Could not sign the other devices out", move |store| {
        store.end_other_sessions(&account.id, &token_hash)
    })
    .await;
    match ended {
        Ok(ended) => no_store(Json(EndedResponse { ended }).into_response()),
        Err(response) => response,
    }
}

/// `GET /api/account/export`: everything stored about the account, as a JSON download.
pub(crate) async fn export(State(state): State<AppState>, headers: HeaderMap) -> Response {
    let (auth, signed_in) = match require_signed_in(&state, &headers).await {
        Ok(found) => found,
        Err(refusal) => return refusal,
    };
    let account_id = signed_in.account.id;
    let now = now_ms();
    let gathered = with_store(&state, "Could not gather your data", move |store| {
        Ok((
            store.account_profile(&account_id)?,
            store.identities(&account_id)?,
            store.live_sessions(&account_id, now)?,
        ))
    })
    .await;
    match gathered {
        Ok((Some(profile), identities, sessions)) => {
            let document = AccountExport::new(auth.google.public_host(), &profile, &identities, &sessions, now);
            let mut response = Json(document).into_response();
            response.headers_mut().insert(
                header::CONTENT_DISPOSITION,
                HeaderValue::from_static("attachment; filename=\"skaldoria-account.json\""),
            );
            no_store(response)
        }
        Ok((None, _, _)) => error_response(StatusCode::UNAUTHORIZED, "Sign in first"),
        Err(response) => response,
    }
}

/// `POST /api/account/delete` `{"email": …}`: deletes the account and everything it owns, and
/// signs this browser out. The email must be the account's, which the page asks you to type, so
/// no stray request can delete an account.
pub(crate) async fn delete(State(state): State<AppState>, headers: HeaderMap, body: Bytes) -> Response {
    let (auth, signed_in, request) = match signed_in_change::<DeleteRequest>(&state, &headers, &body).await {
        Ok(change) => change,
        Err(refusal) => return refusal,
    };
    if !request.email.trim().eq_ignore_ascii_case(signed_in.account.email.trim()) {
        return error_response(StatusCode::BAD_REQUEST, "Type your account's email to confirm");
    }
    let account_id = signed_in.account.id;
    match with_store(&state, "Could not delete the account", move |store| store.delete_account(&account_id)).await {
        // Already gone (deleted from another device a moment ago) is gone all the same.
        Ok(_existed) => {
            let mut response = Json(OkResponse { ok: true }).into_response();
            append_set_cookie(&mut response, &auth.clear_session_cookie());
            no_store(response)
        }
        Err(response) => response,
    }
}

/// A change: JSON from the site's own origin, by a signed-in account, with a body of type `T`.
async fn signed_in_change<'a, T: DeserializeOwned>(
    state: &'a AppState,
    headers: &HeaderMap,
    body: &Bytes,
) -> Result<(&'a AuthRuntime, SignedIn, T), Response> {
    verify_json_same_origin(headers, state.auth.as_deref())?;
    let (auth, signed_in) = require_signed_in(state, headers).await?;
    let Json(request) =
        Json::<T>::from_bytes(body).map_err(|_| error_response(StatusCode::BAD_REQUEST, "Invalid request body"))?;
    Ok((auth, signed_in, request))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::api::router;
    use crate::api::tests::{send, state_with_google};
    use crate::auth::{GoogleEndpoints, sha256_hex};
    use crate::store::Account;
    use crate::store::tests::TempDatabase;
    use axum::Router;
    use axum::body::Body;
    use axum::http::Request;
    use serde_json::{Value, json};

    const ORIGIN: &str = "https://skaldoria.app";

    /// The service with Google sign-in configured. No test here reaches Google: sessions are made
    /// directly in the store, as a finished sign-in would leave them.
    fn signed_in_service(file: &TempDatabase) -> (Router, AppState) {
        let state = state_with_google(file, GoogleEndpoints::production());
        (router(state.clone()), state)
    }

    fn sign_in(state: &AppState, subject: &str, email: &str, token: &str) -> Account {
        let account = state.store.upsert_google_account(subject, email, "Ada Lovelace", now_ms()).unwrap();
        state.store.create_session(&sha256_hex(token), &account.id, now_ms()).unwrap();
        account
    }

    fn get(path: &str, token: Option<&str>) -> Request<Body> {
        let mut request = Request::get(path).header(header::HOST, "skaldoria.app");
        if let Some(token) = token {
            request = request.header(header::COOKIE, format!("__Host-skaldoria_session={token}"));
        }
        request.body(Body::empty()).unwrap()
    }

    fn post(path: &str, token: &str, body: Value) -> Request<Body> {
        Request::post(path)
            .header(header::HOST, "skaldoria.app")
            .header(header::ORIGIN, ORIGIN)
            .header(header::CONTENT_TYPE, "application/json")
            .header(header::COOKIE, format!("__Host-skaldoria_session={token}"))
            .body(Body::from(body.to_string()))
            .unwrap()
    }

    async fn json_of(app: &Router, request: Request<Body>) -> (StatusCode, Value) {
        let (status, _, body) = send(app, request).await;
        (status, serde_json::from_slice(&body).unwrap_or(Value::Null))
    }

    fn handles(overview: &Value) -> Vec<(String, bool)> {
        overview["sessions"]
            .as_array()
            .unwrap()
            .iter()
            .map(|s| (s["handle"].as_str().unwrap().to_string(), s["current"].as_bool().unwrap()))
            .collect()
    }

    #[tokio::test]
    async fn the_account_api_needs_a_session_on_the_public_site() {
        let file = TempDatabase::new();
        let (app, _) = signed_in_service(&file);
        for path in ["/api/account", "/api/account/export"] {
            assert_eq!(json_of(&app, get(path, None)).await.0, StatusCode::UNAUTHORIZED, "{path}");
            let (status, headers, _) = send(&app, get(path, Some("forgotten-token"))).await;
            assert_eq!(status, StatusCode::UNAUTHORIZED, "{path} with a stale cookie");
            let cleared = headers.get(header::SET_COOKIE).unwrap().to_str().unwrap();
            assert!(cleared.starts_with("__Host-skaldoria_session=;") && cleared.contains("Max-Age=0"), "{cleared}");
            let lan = Request::get(path).header(header::HOST, "192.168.0.29:8090").body(Body::empty()).unwrap();
            assert_eq!(send(&app, lan).await.0, StatusCode::NOT_FOUND, "{path} on the LAN");
        }
    }

    #[tokio::test]
    async fn the_overview_shows_the_profile_and_each_device_by_a_short_handle() {
        let file = TempDatabase::new();
        let (app, state) = signed_in_service(&file);
        let ada = sign_in(&state, "sub-ada", "ada@example.org", "laptop-token");
        state.store.create_session(&sha256_hex("phone-token"), &ada.id, now_ms() - 5_000).unwrap();

        let (status, overview) = json_of(&app, get("/api/account", Some("laptop-token"))).await;
        assert_eq!(status, StatusCode::OK);
        assert_eq!(overview["account"]["email"], "ada@example.org");
        assert_eq!(overview["account"]["name"], "Ada Lovelace");
        assert!(overview["account"]["createdAt"].as_i64().unwrap() > 0);
        assert!(overview["account"].get("id").is_none(), "the page has no use for the internal id");
        let laptop = sha256_hex("laptop-token")[..HANDLE_LENGTH].to_string();
        let phone = sha256_hex("phone-token")[..HANDLE_LENGTH].to_string();
        assert_eq!(handles(&overview), [(laptop, true), (phone, false)]);
        assert!(!overview.to_string().contains(&sha256_hex("laptop-token")), "never a whole session hash");
    }

    #[tokio::test]
    async fn a_device_can_be_signed_out_but_only_another_of_your_own() {
        let file = TempDatabase::new();
        let (app, state) = signed_in_service(&file);
        let ada = sign_in(&state, "sub-ada", "ada@example.org", "laptop-token");
        state.store.create_session(&sha256_hex("phone-token"), &ada.id, now_ms()).unwrap();
        sign_in(&state, "sub-bob", "bob@example.org", "bob-token");
        let handle = |token: &str| sha256_hex(token)[..HANDLE_LENGTH].to_string();

        let ending = |handle: String| post("/api/account/sessions/end", "laptop-token", json!({ "handle": handle }));
        assert_eq!(json_of(&app, ending(handle("laptop-token"))).await.0, StatusCode::CONFLICT, "this device");
        assert_eq!(json_of(&app, ending(handle("bob-token"))).await.0, StatusCode::GONE, "Bob's device");
        assert_eq!(json_of(&app, get("/api/account", Some("bob-token"))).await.0, StatusCode::OK, "Bob stays in");

        assert_eq!(json_of(&app, ending(handle("phone-token"))).await, (StatusCode::OK, json!({ "ok": true })));
        assert_eq!(json_of(&app, get("/api/account", Some("phone-token"))).await.0, StatusCode::UNAUTHORIZED);
        assert_eq!(json_of(&app, ending(handle("phone-token"))).await.0, StatusCode::GONE, "already out");
        assert_eq!(json_of(&app, get("/api/account", Some("laptop-token"))).await.0, StatusCode::OK);
    }

    #[tokio::test]
    async fn signing_out_everywhere_else_keeps_this_device() {
        let file = TempDatabase::new();
        let (app, state) = signed_in_service(&file);
        let ada = sign_in(&state, "sub-ada", "ada@example.org", "laptop-token");
        for token in ["phone-token", "tablet-token"] {
            state.store.create_session(&sha256_hex(token), &ada.id, now_ms()).unwrap();
        }
        sign_in(&state, "sub-bob", "bob@example.org", "bob-token");

        let others = || post("/api/account/sessions/end-others", "laptop-token", json!({}));
        assert_eq!(json_of(&app, others()).await, (StatusCode::OK, json!({ "ended": 2 })));
        assert_eq!(json_of(&app, others()).await, (StatusCode::OK, json!({ "ended": 0 })));
        for (token, expected) in [
            ("laptop-token", StatusCode::OK),
            ("phone-token", StatusCode::UNAUTHORIZED),
            ("tablet-token", StatusCode::UNAUTHORIZED),
            ("bob-token", StatusCode::OK),
        ] {
            assert_eq!(json_of(&app, get("/api/account", Some(token))).await.0, expected, "{token}");
        }
    }

    #[tokio::test]
    async fn changes_need_json_from_the_sites_own_origin() {
        let file = TempDatabase::new();
        let (app, state) = signed_in_service(&file);
        sign_in(&state, "sub-ada", "ada@example.org", "laptop-token");
        let request = |origin: &str, content_type: &str, body: &str| {
            Request::post("/api/account/delete")
                .header(header::HOST, "skaldoria.app")
                .header(header::ORIGIN, origin)
                .header(header::CONTENT_TYPE, content_type)
                .header(header::COOKIE, "__Host-skaldoria_session=laptop-token")
                .body(Body::from(body.to_string()))
                .unwrap()
        };
        let confirm = r#"{"email":"ada@example.org"}"#;
        let (forged, _) = json_of(&app, request("https://evil.example", "application/json", confirm)).await;
        assert_eq!(forged, StatusCode::FORBIDDEN, "another site");
        let (form, _) = json_of(&app, request(ORIGIN, "text/plain", confirm)).await;
        assert_eq!(form, StatusCode::UNSUPPORTED_MEDIA_TYPE, "a plain form post");
        let (garbled, _) = json_of(&app, request(ORIGIN, "application/json", "{email:")).await;
        assert_eq!(garbled, StatusCode::BAD_REQUEST);
        assert_eq!(json_of(&app, get("/api/account", Some("laptop-token"))).await.0, StatusCode::OK, "still there");
    }

    #[tokio::test]
    async fn the_export_holds_everything_stored_and_downloads_as_a_file() {
        let file = TempDatabase::new();
        let (app, state) = signed_in_service(&file);
        let ada = sign_in(&state, "sub-ada", "ada@example.org", "laptop-token");
        state.store.create_session(&sha256_hex("phone-token"), &ada.id, now_ms()).unwrap();

        let (status, headers, body) = send(&app, get("/api/account/export", Some("laptop-token"))).await;
        assert_eq!(status, StatusCode::OK);
        assert_eq!(
            headers.get(header::CONTENT_DISPOSITION).unwrap(),
            "attachment; filename=\"skaldoria-account.json\""
        );
        assert_eq!(headers.get(header::CACHE_CONTROL).unwrap(), "no-store");
        let export: Value = serde_json::from_slice(&body).unwrap();
        assert_eq!(export["site"], "skaldoria.app");
        assert_eq!(export["account"]["id"], ada.id.as_str());
        assert_eq!(export["account"]["email"], "ada@example.org");
        assert_eq!(export["signInMethods"], json!([{ "provider": "google", "accountIdAtProvider": "sub-ada" }]));
        assert_eq!(export["signedInDevices"].as_array().unwrap().len(), 2);
        let text = String::from_utf8(body).unwrap();
        assert!(!text.contains(&sha256_hex("laptop-token")[..HANDLE_LENGTH]), "no session hash, not even a handle");
    }

    #[tokio::test]
    async fn deleting_needs_the_accounts_email_and_takes_everything_with_it() {
        let file = TempDatabase::new();
        let (app, state) = signed_in_service(&file);
        let ada = sign_in(&state, "sub-ada", "ada@example.org", "laptop-token");
        state.store.create_session(&sha256_hex("phone-token"), &ada.id, now_ms()).unwrap();
        sign_in(&state, "sub-bob", "bob@example.org", "bob-token");
        let deleting = |email: &str| post("/api/account/delete", "laptop-token", json!({ "email": email }));

        let (status, refused) = json_of(&app, deleting("bob@example.org")).await;
        assert_eq!(status, StatusCode::BAD_REQUEST);
        assert_eq!(refused, json!({ "error": "Type your account's email to confirm" }));
        assert!(state.store.account_profile(&ada.id).unwrap().is_some(), "a wrong email deletes nothing");

        let (status, headers, body) = send(&app, deleting("  ADA@example.org ")).await;
        assert_eq!((status, body.as_slice()), (StatusCode::OK, br#"{"ok":true}"#.as_slice()));
        let cleared = headers.get(header::SET_COOKIE).unwrap().to_str().unwrap();
        assert!(cleared.starts_with("__Host-skaldoria_session=;") && cleared.contains("Max-Age=0"), "{cleared}");
        assert_eq!(state.store.account_profile(&ada.id).unwrap(), None);
        for token in ["laptop-token", "phone-token"] {
            assert_eq!(json_of(&app, get("/api/account", Some(token))).await.0, StatusCode::UNAUTHORIZED, "{token}");
        }
        assert_eq!(json_of(&app, get("/api/account", Some("bob-token"))).await.0, StatusCode::OK, "Bob is untouched");
    }
}
