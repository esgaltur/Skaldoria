//! Google OAuth 2.0 authorization code flow with PKCE (S256), session token hashing, and
//! short-lived server-side OAuth state.

use crate::config::GoogleConfig;
use base64::Engine;
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use serde::Deserialize;
use sha2::{Digest, Sha256};
use std::collections::HashMap;
use std::fmt;
use std::sync::{Mutex, PoisonError};
use std::time::{Duration, Instant};

const GOOGLE_AUTHORIZE_URL: &str = "https://accounts.google.com/o/oauth2/v2/auth";
const GOOGLE_TOKEN_URL: &str = "https://oauth2.googleapis.com/token";
const GOOGLE_USERINFO_URL: &str = "https://openidconnect.googleapis.com/v1/userinfo";
const GOOGLE_SCOPE: &str = "openid email profile";

/// OAuth state and PKCE verifier expire after 10 minutes.
pub const PENDING_AUTH_TTL: Duration = Duration::from_secs(10 * 60);
/// Upper bound on simultaneous in-flight sign-ins, so an unauthenticated flood cannot grow memory.
const MAX_PENDING_AUTH: usize = 1024;

#[derive(Clone, Debug)]
pub struct GoogleEndpoints {
    pub authorize_url: String,
    pub token_url: String,
    pub userinfo_url: String,
}

impl GoogleEndpoints {
    /// Google's fixed production endpoints. Never read from a request or command-line argument.
    pub fn production() -> GoogleEndpoints {
        GoogleEndpoints {
            authorize_url: GOOGLE_AUTHORIZE_URL.into(),
            token_url: GOOGLE_TOKEN_URL.into(),
            userinfo_url: GOOGLE_USERINFO_URL.into(),
        }
    }
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct GoogleUser {
    pub subject: String,
    pub email: String,
    pub name: String,
}

#[derive(Debug)]
pub enum AuthError {
    Random(getrandom::Error),
    Http(reqwest::Error),
    ProviderStatus { step: &'static str, status: u16 },
    ProviderPayload(&'static str),
    UnverifiedEmail,
}

impl fmt::Display for AuthError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            AuthError::Random(error) => write!(f, "random generator: {error}"),
            AuthError::Http(error) => write!(f, "google request failed: {error}"),
            AuthError::ProviderStatus { step, status } => write!(f, "google {step} returned HTTP {status}"),
            AuthError::ProviderPayload(reason) => write!(f, "google response invalid: {reason}"),
            AuthError::UnverifiedEmail => write!(f, "google account email is not verified"),
        }
    }
}

impl From<getrandom::Error> for AuthError {
    fn from(error: getrandom::Error) -> Self {
        AuthError::Random(error)
    }
}

impl From<reqwest::Error> for AuthError {
    fn from(error: reqwest::Error) -> Self {
        AuthError::Http(error)
    }
}

#[derive(Clone, Debug)]
pub struct PendingAuth {
    pub verifier: String,
    pub return_to: String,
    created_at: Instant,
}

/// Short-lived, single-use OAuth state and PKCE verifiers kept in memory for 10 minutes.
pub struct PendingAuthStore {
    entries: Mutex<HashMap<String, PendingAuth>>,
}

impl PendingAuthStore {
    pub fn new() -> PendingAuthStore {
        PendingAuthStore { entries: Mutex::new(HashMap::new()) }
    }

    pub fn insert(&self, state: String, verifier: String, return_to: String) {
        self.insert_at(state, verifier, return_to, Instant::now());
    }

    pub fn take(&self, state: &str) -> Option<PendingAuth> {
        self.take_at(state, Instant::now())
    }

    fn insert_at(&self, state: String, verifier: String, return_to: String, now: Instant) {
        let mut map = self.entries.lock().unwrap_or_else(PoisonError::into_inner);
        map.retain(|_, entry| now.saturating_duration_since(entry.created_at) <= PENDING_AUTH_TTL);
        while map.len() >= MAX_PENDING_AUTH {
            let Some(oldest_key) = map.iter().min_by_key(|(_, entry)| entry.created_at).map(|(k, _)| k.clone()) else {
                break;
            };
            map.remove(&oldest_key);
        }
        map.insert(state, PendingAuth { verifier, return_to, created_at: now });
    }

    fn take_at(&self, state: &str, now: Instant) -> Option<PendingAuth> {
        let mut map = self.entries.lock().unwrap_or_else(PoisonError::into_inner);
        let entry = map.remove(state)?;
        if now.saturating_duration_since(entry.created_at) <= PENDING_AUTH_TTL { Some(entry) } else { None }
    }
}

/// Talks exclusively to Google's fixed token and userinfo endpoints.
pub struct GoogleOAuthClient {
    config: GoogleConfig,
    endpoints: GoogleEndpoints,
    http: reqwest::Client,
}

#[derive(Deserialize)]
struct TokenResponse {
    access_token: String,
}

#[derive(Deserialize)]
struct UserInfoResponse {
    sub: String,
    email: String,
    email_verified: Option<bool>,
    name: Option<String>,
}

impl GoogleOAuthClient {
    pub fn new(config: GoogleConfig, endpoints: GoogleEndpoints) -> Result<GoogleOAuthClient, AuthError> {
        let http = reqwest::Client::builder()
            .redirect(reqwest::redirect::Policy::none())
            .connect_timeout(Duration::from_secs(5))
            .timeout(Duration::from_secs(10))
            .build()?;
        Ok(GoogleOAuthClient { config, endpoints, http })
    }

    pub fn redirect_uri(&self) -> String {
        format!("{}/api/auth/google/callback", self.config.public_origin)
    }

    pub fn public_origin(&self) -> &str {
        &self.config.public_origin
    }

    pub fn public_host(&self) -> &str {
        self.config.public_host()
    }

    pub fn is_https(&self) -> bool {
        self.config.is_https()
    }

    pub fn authorize_url(&self, state: &str, code_challenge: &str) -> String {
        let redirect_uri = self.redirect_uri();
        let params = [
            ("client_id", self.config.client_id.as_str()),
            ("redirect_uri", redirect_uri.as_str()),
            ("response_type", "code"),
            ("scope", GOOGLE_SCOPE),
            ("state", state),
            ("code_challenge", code_challenge),
            ("code_challenge_method", "S256"),
            ("prompt", "select_account"),
        ];
        let query = params
            .iter()
            .map(|(k, v)| format!("{}={}", percent_encode(k), percent_encode(v)))
            .collect::<Vec<_>>()
            .join("&");
        let separator = if self.endpoints.authorize_url.contains('?') { '&' } else { '?' };
        format!("{}{separator}{query}", self.endpoints.authorize_url)
    }

    pub async fn exchange_code_and_fetch_user(&self, code: &str, code_verifier: &str) -> Result<GoogleUser, AuthError> {
        let redirect_uri = self.redirect_uri();
        let form = [
            ("grant_type", "authorization_code"),
            ("code", code),
            ("client_id", self.config.client_id.as_str()),
            ("client_secret", self.config.client_secret.as_str()),
            ("redirect_uri", redirect_uri.as_str()),
            ("code_verifier", code_verifier),
        ];
        let token_response = self.http.post(&self.endpoints.token_url).form(&form).send().await?;
        if !token_response.status().is_success() {
            return Err(AuthError::ProviderStatus { step: "token", status: token_response.status().as_u16() });
        }
        let token: TokenResponse =
            token_response.json().await.map_err(|_| AuthError::ProviderPayload("missing access_token"))?;
        if token.access_token.trim().is_empty() {
            return Err(AuthError::ProviderPayload("empty access_token"));
        }

        let userinfo_response =
            self.http.get(&self.endpoints.userinfo_url).bearer_auth(&token.access_token).send().await?;
        if !userinfo_response.status().is_success() {
            return Err(AuthError::ProviderStatus { step: "userinfo", status: userinfo_response.status().as_u16() });
        }
        let info: UserInfoResponse =
            userinfo_response.json().await.map_err(|_| AuthError::ProviderPayload("missing userinfo fields"))?;
        if info.email_verified == Some(false) {
            return Err(AuthError::UnverifiedEmail);
        }
        let subject = info.sub.trim();
        let email = info.email.trim();
        if subject.is_empty() || email.is_empty() {
            return Err(AuthError::ProviderPayload("empty sub or email"));
        }
        let name = info
            .name
            .as_deref()
            .map(str::trim)
            .filter(|value| !value.is_empty())
            .unwrap_or_else(|| email.split('@').next().unwrap_or(email));

        Ok(GoogleUser { subject: subject.to_string(), email: email.to_string(), name: name.to_string() })
    }
}

/// Cryptographically random URL-safe base64 token of `num_bytes` bytes of entropy (32 = 256 bits).
pub fn random_token(num_bytes: usize) -> Result<String, AuthError> {
    let mut bytes = vec![0u8; num_bytes];
    getrandom::fill(&mut bytes)?;
    Ok(URL_SAFE_NO_PAD.encode(&bytes))
}

/// Lowercase hex SHA-256 of a session token; only this hash is written to SQLite.
pub fn sha256_hex(token: &str) -> String {
    let digest = Sha256::digest(token.as_bytes());
    let mut hex = String::with_capacity(digest.len() * 2);
    for byte in digest {
        use std::fmt::Write;
        let _ = write!(&mut hex, "{byte:02x}");
    }
    hex
}

/// RFC 7636 PKCE `S256` challenge: `BASE64URL(SHA256(code_verifier))`.
pub fn pkce_challenge(verifier: &str) -> String {
    let digest = Sha256::digest(verifier.as_bytes());
    URL_SAFE_NO_PAD.encode(digest)
}

/// Keeps post-login redirects strictly on the same origin. Accepts relative paths and hash routes
/// such as `/`, `/#/writer`, or `/#/studio&slide=2`, and falls back to `/` for anything else.
pub fn sanitize_return_to(raw: Option<&str>) -> String {
    let Some(value) = raw else {
        return "/".into();
    };
    let trimmed = value.trim();
    if trimmed.is_empty()
        || !trimmed.starts_with('/')
        || trimmed.starts_with("//")
        || trimmed.starts_with("/\\")
        || trimmed.len() > 256
        || trimmed.bytes().any(|byte| byte < 0x20 || byte == 0x7f)
    {
        return "/".into();
    }
    trimmed.to_string()
}

fn percent_encode(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    for byte in input.bytes() {
        if byte.is_ascii_alphanumeric() || matches!(byte, b'-' | b'.' | b'_' | b'~') {
            out.push(byte as char);
        } else {
            use std::fmt::Write;
            let _ = write!(&mut out, "%{byte:02X}");
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn pkce_challenge_matches_rfc_7636_appendix_b_vector() {
        let verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
        assert_eq!(pkce_challenge(verifier), "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM");
    }

    #[test]
    fn return_to_rejects_open_redirects_and_keeps_suite_routes() {
        assert_eq!(sanitize_return_to(None), "/");
        assert_eq!(sanitize_return_to(Some("/")), "/");
        assert_eq!(sanitize_return_to(Some("/#/writer")), "/#/writer");
        assert_eq!(sanitize_return_to(Some("/#/studio&slide=3")), "/#/studio&slide=3");
        assert_eq!(sanitize_return_to(Some("https://evil.example/")), "/");
        assert_eq!(sanitize_return_to(Some("//evil.example/path")), "/");
        assert_eq!(sanitize_return_to(Some("/\\evil.example")), "/");
        assert_eq!(sanitize_return_to(Some("/#/cv\r\nSet-Cookie: bad")), "/");
    }

    #[test]
    fn pending_auth_state_is_single_use_and_expires_after_ten_minutes() {
        let store = PendingAuthStore::new();
        let t0 = Instant::now();
        store.insert_at("state-1".into(), "ver-1".into(), "/#/cv".into(), t0);

        let taken = store.take_at("state-1", t0 + Duration::from_secs(60)).expect("valid within TTL");
        assert_eq!(taken.verifier, "ver-1");
        assert_eq!(taken.return_to, "/#/cv");
        assert!(store.take_at("state-1", t0 + Duration::from_secs(61)).is_none(), "single-use");

        store.insert_at("state-2".into(), "ver-2".into(), "/".into(), t0);
        assert!(store.take_at("state-2", t0 + PENDING_AUTH_TTL + Duration::from_secs(1)).is_none(), "expired");
    }

    #[test]
    fn random_tokens_have_256_bits_and_hash_deterministically() {
        let a = random_token(32).unwrap();
        let b = random_token(32).unwrap();
        assert_eq!(a.len(), 43);
        assert_ne!(a, b);
        let hash = sha256_hex(&a);
        assert_eq!(hash.len(), 64);
        assert_eq!(hash, sha256_hex(&a));
    }
}
