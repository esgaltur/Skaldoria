//! The command line and credentials: where the service listens, where its database is, and
//! whether Google sign-in is configured.

use std::net::{Ipv4Addr, SocketAddr};
use std::path::{Path, PathBuf};

pub const USAGE: &str = "\
usage: skaldoria-accounts --database <file> [--listen 127.0.0.1:8099] [--public-origin <origin>]
       skaldoria-accounts --version";

const DEFAULT_LISTEN: SocketAddr = SocketAddr::new(std::net::IpAddr::V4(Ipv4Addr::LOCALHOST), 8099);
pub const DEFAULT_PUBLIC_ORIGIN: &str = "https://skaldoria.app";

/// What the command line asks for.
#[derive(Debug, PartialEq)]
pub enum Command {
    Serve(Config),
    Version,
}

#[derive(Debug, PartialEq)]
pub struct Config {
    pub listen: SocketAddr,
    pub database: PathBuf,
    pub public_origin: Option<String>,
}

/// Google OAuth 2.0 client settings. The id and secret come from systemd credentials only, never a
/// command line or the environment, so they don't appear in `ps`, unit files or `/proc`.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct GoogleConfig {
    pub client_id: String,
    pub client_secret: String,
    pub public_origin: String,
}

impl GoogleConfig {
    /// Loads the `google-client-id` and `google-client-secret` credentials that
    /// scripts/configure-accounts.ps1 installs, from systemd's `$CREDENTIALS_DIRECTORY`. The public
    /// origin is `--public-origin`, else `SKALDORIA_PUBLIC_ORIGIN` (which that script's drop-in sets
    /// for a site other than skaldoria.app), else https://skaldoria.app. `Ok(None)` when sign-in
    /// isn't configured.
    pub fn load(cli_public_origin: Option<&str>) -> Result<Option<GoogleConfig>, String> {
        let credentials_dir = std::env::var_os("CREDENTIALS_DIRECTORY").map(PathBuf::from);
        let env_origin = std::env::var("SKALDORIA_PUBLIC_ORIGIN").ok();
        GoogleConfig::load_from(credentials_dir.as_deref(), cli_public_origin.or(env_origin.as_deref()))
    }

    pub(crate) fn load_from(
        credentials_dir: Option<&Path>,
        origin: Option<&str>,
    ) -> Result<Option<GoogleConfig>, String> {
        let Some(dir) = credentials_dir else {
            return Ok(None);
        };
        let client_id = read_optional_credential(&dir.join("google-client-id"))?;
        let client_secret = read_optional_credential(&dir.join("google-client-secret"))?;
        match (client_id, client_secret) {
            (None, None) => Ok(None),
            (Some(_), None) => Err("Google client id is set, but its client secret is missing".into()),
            (None, Some(_)) => Err("Google client secret is set, but its client id is missing".into()),
            (Some(client_id), Some(client_secret)) => {
                let public_origin = validate_public_origin(origin.unwrap_or(DEFAULT_PUBLIC_ORIGIN))?;
                Ok(Some(GoogleConfig { client_id, client_secret, public_origin }))
            }
        }
    }

    /// The authority (`host` or `host:port`) extracted from `public_origin`.
    pub fn public_host(&self) -> &str {
        origin_host(&self.public_origin)
    }

    /// True when the site is served over HTTPS, so the session cookie uses the `__Host-` prefix
    /// and the `Secure` attribute.
    pub fn is_https(&self) -> bool {
        self.public_origin.starts_with("https://")
    }
}

impl Command {
    pub fn parse(args: impl IntoIterator<Item = String>) -> Result<Command, String> {
        let mut args = args.into_iter().peekable();
        if args.peek().is_some_and(|first| first == "--version") {
            return match args.nth(1) {
                None => Ok(Command::Version),
                Some(extra) => Err(format!("--version takes nothing after it, not {extra}")),
            };
        }
        let mut listen = DEFAULT_LISTEN;
        let mut database = None;
        let mut public_origin = None;
        while let Some(option) = args.next() {
            let mut value = || args.next().ok_or_else(|| format!("{option} needs a value"));
            match option.as_str() {
                "--listen" => {
                    let text = value()?;
                    listen = text.parse().map_err(|_| format!("--listen {text}: expected an address and port"))?;
                }
                "--database" => database = Some(PathBuf::from(value()?)),
                "--public-origin" => {
                    let text = value()?;
                    public_origin = Some(validate_public_origin(&text)?);
                }
                _ => return Err(format!("unknown option {option}")),
            }
        }
        // nginx is the only way in: it serves the API on the site's own origin, which the session
        // cookie and the origin checks rely on.
        if !listen.ip().is_loopback() {
            return Err(format!("--listen {listen}: only a loopback address; nginx serves the service to the network"));
        }
        let database = database.ok_or("--database is required")?;
        Ok(Command::Serve(Config { listen, database, public_origin }))
    }
}

/// Validates and normalizes an origin such as `https://skaldoria.app` or `http://127.0.0.1:8099`.
/// Plain HTTP is allowed for loopback development only; public origins must be HTTPS.
pub fn validate_public_origin(raw: &str) -> Result<String, String> {
    let trimmed = raw.trim().trim_end_matches('/');
    let (scheme, authority) = if let Some(rest) = trimmed.strip_prefix("https://") {
        ("https", rest)
    } else if let Some(rest) = trimmed.strip_prefix("http://") {
        ("http", rest)
    } else {
        return Err(format!("public origin {trimmed:?} must start with https:// (or http:// on loopback)"));
    };
    if authority.is_empty()
        || authority.contains('/')
        || authority.contains('?')
        || authority.contains('#')
        || authority.contains('@')
        || authority.chars().any(char::is_whitespace)
    {
        return Err(format!("public origin {trimmed:?} must be scheme and host only, without a path or query"));
    }
    if scheme == "http" && !is_loopback_authority(authority) {
        return Err(format!("public origin {trimmed:?}: plain http:// is only allowed on localhost or 127.0.0.1"));
    }
    Ok(format!("{scheme}://{}", authority.to_ascii_lowercase()))
}

pub fn origin_host(origin: &str) -> &str {
    origin.strip_prefix("https://").or_else(|| origin.strip_prefix("http://")).unwrap_or(origin)
}

fn is_loopback_authority(authority: &str) -> bool {
    let host = if let Some(rest) = authority.strip_prefix('[') {
        rest.split(']').next().unwrap_or("")
    } else {
        authority.split(':').next().unwrap_or("")
    };
    host.eq_ignore_ascii_case("localhost") || host == "127.0.0.1" || host == "::1"
}

fn non_empty(value: Option<&str>) -> Option<String> {
    value.map(str::trim).filter(|s| !s.is_empty()).map(str::to_string)
}

fn read_optional_credential(path: &Path) -> Result<Option<String>, String> {
    match std::fs::read_to_string(path) {
        Ok(content) => Ok(non_empty(Some(&content))),
        Err(error) if error.kind() == std::io::ErrorKind::NotFound => Ok(None),
        Err(error) => Err(format!("reading credential {}: {error}", path.display())),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::atomic::{AtomicU32, Ordering};

    struct TempDir(PathBuf);

    impl TempDir {
        fn new() -> TempDir {
            static NEXT: AtomicU32 = AtomicU32::new(0);
            let path = std::env::temp_dir().join(format!(
                "skaldoria-creds-{}-{}",
                std::process::id(),
                NEXT.fetch_add(1, Ordering::Relaxed)
            ));
            std::fs::create_dir_all(&path).unwrap();
            TempDir(path)
        }
    }

    impl Drop for TempDir {
        fn drop(&mut self) {
            let _ = std::fs::remove_dir_all(&self.0);
        }
    }

    fn parse(args: &[&str]) -> Result<Command, String> {
        Command::parse(args.iter().map(|arg| arg.to_string()))
    }

    #[test]
    fn listens_on_loopback_8099_unless_told_otherwise() {
        assert_eq!(
            parse(&["--database", "accounts.db"]),
            Ok(Command::Serve(Config { listen: DEFAULT_LISTEN, database: "accounts.db".into(), public_origin: None }))
        );
        assert_eq!(
            parse(&["--listen", "[::1]:9000", "--database", "a.db", "--public-origin", "https://skaldoria.app/"]),
            Ok(Command::Serve(Config {
                listen: "[::1]:9000".parse().unwrap(),
                database: "a.db".into(),
                public_origin: Some("https://skaldoria.app".into()),
            }))
        );
    }

    #[test]
    fn refuses_to_listen_beyond_this_machine() {
        let refused = parse(&["--listen", "0.0.0.0:8099", "--database", "a.db"]).unwrap_err();
        assert!(refused.contains("only a loopback address"), "{refused}");
        assert!(parse(&["--listen", "192.168.0.29:8099", "--database", "a.db"]).is_err());
    }

    #[test]
    fn validates_public_origins() {
        assert_eq!(validate_public_origin("https://Skaldoria.App/"), Ok("https://skaldoria.app".into()));
        assert_eq!(validate_public_origin("http://127.0.0.1:8099"), Ok("http://127.0.0.1:8099".into()));
        assert_eq!(validate_public_origin("http://localhost:8090/"), Ok("http://localhost:8090".into()));
        assert!(validate_public_origin("http://192.168.0.29:8090").is_err(), "LAN plain HTTP is refused");
        assert!(validate_public_origin("http://skaldoria.app").is_err(), "public plain HTTP is refused");
        assert!(validate_public_origin("https://skaldoria.app/api").is_err(), "paths are refused");
    }

    #[test]
    fn names_what_is_wrong() {
        assert_eq!(parse(&[]), Err("--database is required".into()));
        assert_eq!(parse(&["--database"]), Err("--database needs a value".into()));
        assert_eq!(parse(&["--port", "1"]), Err("unknown option --port".into()));
        assert!(parse(&["--listen", "localhost", "--database", "a.db"]).unwrap_err().contains("address and port"));
    }

    #[test]
    fn version_stands_alone() {
        assert_eq!(parse(&["--version"]), Ok(Command::Version));
        assert!(parse(&["--version", "--database", "a.db"]).is_err());
    }

    #[test]
    fn loads_google_credentials_from_the_systemd_credentials_directory() {
        assert_eq!(GoogleConfig::load_from(None, None), Ok(None), "no credentials directory");
        let dir = TempDir::new();
        assert_eq!(GoogleConfig::load_from(Some(&dir.0), None), Ok(None), "nothing installed");

        std::fs::write(dir.0.join("google-client-id"), "id-from-cred").unwrap();
        assert!(GoogleConfig::load_from(Some(&dir.0), None).unwrap_err().contains("secret is missing"));
        std::fs::write(dir.0.join("google-client-secret"), "secret-from-cred").unwrap();
        let installed = GoogleConfig::load_from(Some(&dir.0), None).unwrap().unwrap();
        assert_eq!(installed.client_id, "id-from-cred");
        assert_eq!(installed.client_secret, "secret-from-cred");
        assert_eq!(installed.public_origin, DEFAULT_PUBLIC_ORIGIN);
        assert_eq!(installed.public_host(), "skaldoria.app");
        assert!(installed.is_https());

        let local = GoogleConfig::load_from(Some(&dir.0), Some("http://localhost:8099")).unwrap().unwrap();
        assert_eq!(local.public_origin, "http://localhost:8099");
        assert!(!local.is_https());
        assert!(GoogleConfig::load_from(Some(&dir.0), Some("http://192.168.0.29:8090")).is_err());

        std::fs::remove_file(dir.0.join("google-client-id")).unwrap();
        assert!(GoogleConfig::load_from(Some(&dir.0), None).unwrap_err().contains("id is missing"));
    }
}
