//! Skaldoria accounts: sign-in and synced drafts for skaldoria.app. See docs/ACCOUNTS_PLAN.md.
//!
//! It listens on loopback only. nginx serves it at `/api/`, to the LAN directly and to the public
//! through the Cloudflare Tunnel.

mod account;
mod api;
mod auth;
mod config;
mod export;
mod store;

use api::{AppState, AuthRuntime};
use auth::{GoogleEndpoints, GoogleOAuthClient};
use config::{Command, GoogleConfig};
use std::process::ExitCode;
use std::sync::Arc;
use store::Store;

#[tokio::main]
async fn main() -> ExitCode {
    let config = match Command::parse(std::env::args().skip(1)) {
        Ok(Command::Serve(config)) => config,
        Ok(Command::Version) => {
            println!("skaldoria-accounts {}", api::VERSION);
            return ExitCode::SUCCESS;
        }
        Err(problem) => {
            eprintln!("{problem}\n{}", config::USAGE);
            return ExitCode::from(2);
        }
    };
    let google_config = match GoogleConfig::load(config.public_origin.as_deref()) {
        Ok(google) => google,
        Err(problem) => {
            eprintln!("Google sign-in configuration: {problem}");
            return ExitCode::from(2);
        }
    };
    let auth = match google_config {
        Some(google) => match GoogleOAuthClient::new(google, GoogleEndpoints::production()) {
            Ok(client) => Some(Arc::new(AuthRuntime::new(client))),
            Err(error) => {
                eprintln!("initializing Google client: {error}");
                return ExitCode::FAILURE;
            }
        },
        None => None,
    };
    let store = match Store::open(&config.database) {
        Ok(store) => store,
        Err(error) => {
            eprintln!("{}: {error}", config.database.display());
            return ExitCode::FAILURE;
        }
    };
    let listener = match tokio::net::TcpListener::bind(config.listen).await {
        Ok(listener) => listener,
        Err(error) => {
            eprintln!("listening on {}: {error}", config.listen);
            return ExitCode::FAILURE;
        }
    };
    let sign_in_summary = match auth.as_deref() {
        Some(runtime) => format!("Google sign-in enabled for {}", runtime.google.public_origin()),
        None => "sign-in disabled (no Google credentials)".to_string(),
    };
    eprintln!(
        "Skaldoria accounts {} on {}, schema {}; {sign_in_summary}",
        api::VERSION,
        config.listen,
        store::SCHEMA_VERSION
    );
    let state = AppState { store: Arc::new(store), auth };
    let served = axum::serve(listener, api::router(state)).with_graceful_shutdown(stop_requested()).await;
    // Returning drops the store, and closing the database checkpoints its write-ahead log, so a
    // deploy can copy the database file whole once the service has stopped.
    match served {
        Ok(()) => ExitCode::SUCCESS,
        Err(error) => {
            eprintln!("serving: {error}");
            ExitCode::FAILURE
        }
    }
}

/// Ctrl+C, or systemd's SIGTERM on stop.
async fn stop_requested() {
    #[cfg(unix)]
    {
        use tokio::signal::unix::{SignalKind, signal};
        match signal(SignalKind::terminate()) {
            Ok(mut terminate) => {
                tokio::select! {
                    _ = tokio::signal::ctrl_c() => {}
                    _ = terminate.recv() => {}
                }
            }
            Err(_) => {
                let _ = tokio::signal::ctrl_c().await;
            }
        }
    }
    #[cfg(not(unix))]
    {
        let _ = tokio::signal::ctrl_c().await;
    }
}
