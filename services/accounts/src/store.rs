//! The accounts database: one SQLite file, its schema kept by numbered migrations.

use rusqlite::{Connection, OptionalExtension};
use serde::Serialize;
use std::fmt;
use std::path::Path;
use std::sync::{Mutex, PoisonError};

/// Sessions stay valid for 30 days from their last use.
pub const SESSION_TTL_MS: i64 = 30 * 24 * 60 * 60 * 1000;
/// Only refresh `last_used_at` after a minute has passed, so rapid reads don't write every time.
const SESSION_TOUCH_INTERVAL_MS: i64 = 60 * 1000;

/// Each entry takes the schema one version up, and `PRAGMA user_version` records how far a
/// database has come. Append only: a migration that has reached the Pi is never edited.
const MIGRATIONS: &[&str] = &[
    // 1 (1.5.0): accounts, the Google identities that sign in to them, their sessions, and one
    // draft per app. Everything an account owns goes when the account does. Times are Unix
    // milliseconds.
    "CREATE TABLE accounts (
         id         TEXT PRIMARY KEY,
         email      TEXT NOT NULL,
         name       TEXT NOT NULL,
         created_at INTEGER NOT NULL
     ) STRICT;
     CREATE TABLE identities (
         provider   TEXT NOT NULL,
         subject    TEXT NOT NULL,
         account_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
         PRIMARY KEY (provider, subject)
     ) STRICT, WITHOUT ROWID;
     CREATE INDEX identities_by_account ON identities(account_id);
     CREATE TABLE sessions (
         token_hash   TEXT PRIMARY KEY,
         account_id   TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
         created_at   INTEGER NOT NULL,
         last_used_at INTEGER NOT NULL
     ) STRICT, WITHOUT ROWID;
     CREATE INDEX sessions_by_account ON sessions(account_id);
     CREATE INDEX sessions_by_last_use ON sessions(last_used_at);
     CREATE TABLE drafts (
         account_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
         app        TEXT NOT NULL CHECK (app IN ('studio', 'writer', 'canvas', 'cv')),
         content    TEXT NOT NULL CHECK (octet_length(content) <= 4194304),
         revision   INTEGER NOT NULL,
         updated_at INTEGER NOT NULL,
         PRIMARY KEY (account_id, app)
     ) STRICT;",
    // 2 (1.5.0): documents moved to the person's own Google Drive before draft sync was built, so
    // its table goes, unused.
    "DROP TABLE drafts;",
];

/// The schema version this build creates and understands.
pub const SCHEMA_VERSION: u32 = MIGRATIONS.len() as u32;

#[derive(Clone, Debug, PartialEq, Eq, Serialize)]
pub struct Account {
    pub id: String,
    pub email: String,
    pub name: String,
}

/// What the account page shows about the account itself.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct AccountProfile {
    pub id: String,
    pub email: String,
    pub name: String,
    pub created_at: i64,
}

/// A signed-in device, known only by its session's hash and times.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct SessionRecord {
    pub token_hash: String,
    pub created_at: i64,
    pub last_used_at: i64,
}

/// A sign-in method attached to an account.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct IdentityRecord {
    pub provider: String,
    pub subject: String,
}

#[derive(Debug)]
pub enum StoreError {
    Sqlite(rusqlite::Error),
    Random(getrandom::Error),
    /// The database was migrated by a newer release. Running on it could lose what that release
    /// stores, so this one refuses.
    NewerSchema {
        found: u32,
        known: u32,
    },
}

impl fmt::Display for StoreError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            StoreError::Sqlite(error) => write!(f, "database: {error}"),
            StoreError::Random(error) => write!(f, "random generator: {error}"),
            StoreError::NewerSchema { found, known } => {
                write!(f, "the database has schema {found}, from a newer release; this one knows up to {known}")
            }
        }
    }
}

impl From<rusqlite::Error> for StoreError {
    fn from(error: rusqlite::Error) -> Self {
        StoreError::Sqlite(error)
    }
}

impl From<getrandom::Error> for StoreError {
    fn from(error: getrandom::Error) -> Self {
        StoreError::Random(error)
    }
}

pub struct Store {
    connection: Mutex<Connection>,
}

impl Store {
    /// Opens the database at [path], creating it if needed, and brings its schema up to date.
    pub fn open(path: &Path) -> Result<Store, StoreError> {
        Store::prepare(Connection::open(path)?, MIGRATIONS)
    }

    fn prepare(mut connection: Connection, migrations: &[&str]) -> Result<Store, StoreError> {
        connection.execute_batch(
            "PRAGMA journal_mode = WAL;
             PRAGMA synchronous = NORMAL;
             PRAGMA foreign_keys = ON;
             PRAGMA busy_timeout = 5000;",
        )?;
        migrate(&mut connection, migrations)?;
        Ok(Store { connection: Mutex::new(connection) })
    }

    pub fn schema_version(&self) -> Result<u32, StoreError> {
        // A panic elsewhere can't leave the connection half-changed: an unfinished transaction
        // rolls back when it is dropped.
        let connection = self.connection.lock().unwrap_or_else(PoisonError::into_inner);
        Ok(user_version(&connection)?)
    }

    /// Finds the account for a Google subject id, or creates one if this is the person's first
    /// sign-in. Always keyed by `(provider, subject)` — never by email, which can change hands.
    pub fn upsert_google_account(
        &self,
        subject: &str,
        email: &str,
        name: &str,
        now_ms: i64,
    ) -> Result<Account, StoreError> {
        let mut connection = self.connection.lock().unwrap_or_else(PoisonError::into_inner);
        let transaction = connection.transaction()?;
        let existing_id: Option<String> = transaction
            .query_row(
                "SELECT account_id FROM identities WHERE provider = 'google' AND subject = ?1",
                [subject],
                |row| row.get(0),
            )
            .optional()?;
        let account = match existing_id {
            Some(id) => {
                transaction.execute("UPDATE accounts SET email = ?1, name = ?2 WHERE id = ?3", (email, name, &id))?;
                Account { id, email: email.to_string(), name: name.to_string() }
            }
            None => {
                let id = random_account_id()?;
                transaction.execute(
                    "INSERT INTO accounts (id, email, name, created_at) VALUES (?1, ?2, ?3, ?4)",
                    (&id, email, name, now_ms),
                )?;
                transaction.execute(
                    "INSERT INTO identities (provider, subject, account_id) VALUES ('google', ?1, ?2)",
                    (subject, &id),
                )?;
                Account { id, email: email.to_string(), name: name.to_string() }
            }
        };
        transaction.commit()?;
        Ok(account)
    }

    /// Stores a new session token hash and prunes sessions that have been idle past the 30-day TTL.
    pub fn create_session(&self, token_hash: &str, account_id: &str, now_ms: i64) -> Result<(), StoreError> {
        let mut connection = self.connection.lock().unwrap_or_else(PoisonError::into_inner);
        let transaction = connection.transaction()?;
        let expired_before = now_ms.saturating_sub(SESSION_TTL_MS);
        transaction.execute("DELETE FROM sessions WHERE last_used_at < ?1", [expired_before])?;
        transaction.execute(
            "INSERT INTO sessions (token_hash, account_id, created_at, last_used_at) VALUES (?1, ?2, ?3, ?3)",
            (token_hash, account_id, now_ms),
        )?;
        transaction.commit()?;
        Ok(())
    }

    /// Looks up a session by its SHA-256 hash. Expired sessions are deleted and treated as absent;
    /// valid sessions slide their `last_used_at` timestamp forward.
    pub fn authenticate_session(&self, token_hash: &str, now_ms: i64) -> Result<Option<Account>, StoreError> {
        let mut connection = self.connection.lock().unwrap_or_else(PoisonError::into_inner);
        let transaction = connection.transaction()?;
        let row: Option<(String, String, String, i64)> = transaction
            .query_row(
                "SELECT a.id, a.email, a.name, s.last_used_at
                 FROM sessions s
                 JOIN accounts a ON a.id = s.account_id
                 WHERE s.token_hash = ?1",
                [token_hash],
                |row| Ok((row.get(0)?, row.get(1)?, row.get(2)?, row.get(3)?)),
            )
            .optional()?;
        let Some((id, email, name, last_used_at)) = row else {
            return Ok(None);
        };
        if now_ms.saturating_sub(last_used_at) > SESSION_TTL_MS {
            transaction.execute("DELETE FROM sessions WHERE token_hash = ?1", [token_hash])?;
            transaction.commit()?;
            return Ok(None);
        }
        if now_ms.saturating_sub(last_used_at) >= SESSION_TOUCH_INTERVAL_MS {
            transaction.execute("UPDATE sessions SET last_used_at = ?1 WHERE token_hash = ?2", (now_ms, token_hash))?;
            transaction.commit()?;
        }
        Ok(Some(Account { id, email, name }))
    }

    /// Removes one session on sign-out. Returns whether a session existed.
    pub fn delete_session(&self, token_hash: &str) -> Result<bool, StoreError> {
        let connection = self.connection.lock().unwrap_or_else(PoisonError::into_inner);
        let deleted = connection.execute("DELETE FROM sessions WHERE token_hash = ?1", [token_hash])?;
        Ok(deleted > 0)
    }

    pub fn account_profile(&self, account_id: &str) -> Result<Option<AccountProfile>, StoreError> {
        let connection = self.connection.lock().unwrap_or_else(PoisonError::into_inner);
        Ok(connection
            .query_row("SELECT id, email, name, created_at FROM accounts WHERE id = ?1", [account_id], |row| {
                Ok(AccountProfile { id: row.get(0)?, email: row.get(1)?, name: row.get(2)?, created_at: row.get(3)? })
            })
            .optional()?)
    }

    /// Deletes the account's sessions idle past the 30 days, then returns the rest, most recently
    /// used first. What the account page and the export show is then exactly what is stored.
    pub fn live_sessions(&self, account_id: &str, now_ms: i64) -> Result<Vec<SessionRecord>, StoreError> {
        let mut connection = self.connection.lock().unwrap_or_else(PoisonError::into_inner);
        let transaction = connection.transaction()?;
        transaction.execute(
            "DELETE FROM sessions WHERE account_id = ?1 AND last_used_at < ?2",
            (account_id, now_ms.saturating_sub(SESSION_TTL_MS)),
        )?;
        let sessions = {
            let mut statement = transaction.prepare(
                "SELECT token_hash, created_at, last_used_at FROM sessions WHERE account_id = ?1
                 ORDER BY last_used_at DESC, created_at DESC",
            )?;
            let rows = statement.query_map([account_id], |row| {
                Ok(SessionRecord { token_hash: row.get(0)?, created_at: row.get(1)?, last_used_at: row.get(2)? })
            })?;
            rows.collect::<Result<Vec<_>, _>>()?
        };
        transaction.commit()?;
        Ok(sessions)
    }

    pub fn identities(&self, account_id: &str) -> Result<Vec<IdentityRecord>, StoreError> {
        let connection = self.connection.lock().unwrap_or_else(PoisonError::into_inner);
        let mut statement =
            connection.prepare("SELECT provider, subject FROM identities WHERE account_id = ?1 ORDER BY provider")?;
        let rows = statement
            .query_map([account_id], |row| Ok(IdentityRecord { provider: row.get(0)?, subject: row.get(1)? }))?;
        Ok(rows.collect::<Result<_, _>>()?)
    }

    /// Ends one of the account's sessions; another account's session is never touched.
    pub fn end_account_session(&self, account_id: &str, token_hash: &str) -> Result<bool, StoreError> {
        let connection = self.connection.lock().unwrap_or_else(PoisonError::into_inner);
        let deleted = connection
            .execute("DELETE FROM sessions WHERE account_id = ?1 AND token_hash = ?2", (account_id, token_hash))?;
        Ok(deleted > 0)
    }

    /// Ends every session of the account except `keep`. Returns how many ended.
    pub fn end_other_sessions(&self, account_id: &str, keep: &str) -> Result<usize, StoreError> {
        let connection = self.connection.lock().unwrap_or_else(PoisonError::into_inner);
        Ok(connection.execute("DELETE FROM sessions WHERE account_id = ?1 AND token_hash <> ?2", (account_id, keep))?)
    }

    /// Deletes the account; its identities and sessions go with it (ON DELETE CASCADE).
    pub fn delete_account(&self, account_id: &str) -> Result<bool, StoreError> {
        let connection = self.connection.lock().unwrap_or_else(PoisonError::into_inner);
        Ok(connection.execute("DELETE FROM accounts WHERE id = ?1", [account_id])? > 0)
    }
}

fn random_account_id() -> Result<String, StoreError> {
    let mut bytes = [0u8; 16];
    getrandom::fill(&mut bytes)?;
    let mut hex = String::with_capacity(bytes.len() * 2);
    for byte in bytes {
        use std::fmt::Write;
        let _ = write!(&mut hex, "{byte:02x}");
    }
    Ok(hex)
}

fn user_version(connection: &Connection) -> rusqlite::Result<u32> {
    connection.pragma_query_value(None, "user_version", |row| row.get(0))
}

/// Applies the migrations a database hasn't had yet, each in its own transaction with the
/// version it reaches, so a failing one leaves the database as the one before left it.
fn migrate(connection: &mut Connection, migrations: &[&str]) -> Result<(), StoreError> {
    let found = user_version(connection)?;
    let known = migrations.len() as u32;
    if found > known {
        return Err(StoreError::NewerSchema { found, known });
    }
    for (index, sql) in migrations.iter().enumerate().skip(found as usize) {
        let transaction = connection.transaction()?;
        transaction.execute_batch(sql)?;
        transaction.pragma_update(None, "user_version", index as u32 + 1)?;
        transaction.commit()?;
    }
    Ok(())
}

#[cfg(test)]
pub(crate) mod tests {
    use super::*;
    use std::path::PathBuf;
    use std::sync::atomic::{AtomicU32, Ordering};

    /// A database file in the temp folder, deleted with its WAL files when dropped.
    pub(crate) struct TempDatabase(pub PathBuf);

    impl TempDatabase {
        pub(crate) fn new() -> TempDatabase {
            static NEXT: AtomicU32 = AtomicU32::new(0);
            let name = format!("skaldoria-accounts-{}-{}.db", std::process::id(), NEXT.fetch_add(1, Ordering::Relaxed));
            TempDatabase(std::env::temp_dir().join(name))
        }
    }

    impl Drop for TempDatabase {
        fn drop(&mut self) {
            for suffix in ["", "-wal", "-shm"] {
                let mut path = self.0.clone().into_os_string();
                path.push(suffix);
                let _ = std::fs::remove_file(path);
            }
        }
    }

    fn count(connection: &Connection, table: &str) -> i64 {
        connection.query_row(&format!("SELECT count(*) FROM {table}"), [], |row| row.get(0)).unwrap()
    }

    fn with_account(connection: &Connection) {
        connection
            .execute_batch(
                "INSERT INTO accounts VALUES ('a1', 'ada@example.org', 'Ada', 0);
                 INSERT INTO identities VALUES ('google', '1234', 'a1');
                 INSERT INTO sessions VALUES ('hash', 'a1', 0, 0);",
            )
            .unwrap();
    }

    #[test]
    fn a_new_database_gets_the_whole_schema() {
        let file = TempDatabase::new();
        let store = Store::open(&file.0).unwrap();
        assert_eq!(store.schema_version().unwrap(), SCHEMA_VERSION);
        let connection = store.connection.lock().unwrap();
        for table in ["accounts", "identities", "sessions"] {
            assert_eq!(count(&connection, table), 0, "{table}");
        }
        let journal: String = connection.pragma_query_value(None, "journal_mode", |row| row.get(0)).unwrap();
        assert_eq!(journal, "wal");
    }

    #[test]
    fn opening_again_keeps_what_was_stored() {
        let file = TempDatabase::new();
        with_account(&Store::open(&file.0).unwrap().connection.lock().unwrap());
        let reopened = Store::open(&file.0).unwrap();
        assert_eq!(reopened.schema_version().unwrap(), SCHEMA_VERSION);
        assert_eq!(count(&reopened.connection.lock().unwrap(), "sessions"), 1);
    }

    #[test]
    fn a_database_from_a_newer_release_is_refused() {
        let file = TempDatabase::new();
        Connection::open(&file.0).unwrap().pragma_update(None, "user_version", SCHEMA_VERSION + 1).unwrap();
        match Store::open(&file.0) {
            Err(StoreError::NewerSchema { found, known }) => {
                assert_eq!((found, known), (SCHEMA_VERSION + 1, SCHEMA_VERSION))
            }
            other => panic!("expected a refusal, got {:?}", other.map(|_| ())),
        }
    }

    #[test]
    fn a_failing_migration_leaves_the_database_as_the_one_before_it() {
        let file = TempDatabase::new();
        let failing = ["CREATE TABLE first (id INTEGER)", "CREATE TABLE second (id INTEGER); NOT SQL"];
        assert!(Store::prepare(Connection::open(&file.0).unwrap(), &failing).is_err());
        let connection = Connection::open(&file.0).unwrap();
        assert_eq!(user_version(&connection).unwrap(), 1);
        let second: i64 = connection
            .query_row("SELECT count(*) FROM sqlite_schema WHERE name = 'second'", [], |row| row.get(0))
            .unwrap();
        assert_eq!(second, 0, "the failed migration's table was rolled back");
    }

    #[test]
    fn deleting_an_account_deletes_everything_it_owns() {
        let file = TempDatabase::new();
        let store = Store::open(&file.0).unwrap();
        let connection = store.connection.lock().unwrap();
        with_account(&connection);
        connection.execute("DELETE FROM accounts WHERE id = 'a1'", []).unwrap();
        for table in ["identities", "sessions"] {
            assert_eq!(count(&connection, table), 0, "{table}");
        }
    }

    #[test]
    fn the_unused_drafts_table_goes_in_migration_2() {
        let file = TempDatabase::new();
        let first_release = Store::prepare(Connection::open(&file.0).unwrap(), &MIGRATIONS[..1]).unwrap();
        first_release
            .connection
            .lock()
            .unwrap()
            .execute_batch(
                "INSERT INTO accounts VALUES ('a1', 'ada@example.org', 'Ada', 0);
                 INSERT INTO drafts VALUES ('a1', 'studio', '# Deck', 1, 0);",
            )
            .unwrap();
        drop(first_release);

        let upgraded = Store::open(&file.0).unwrap();
        assert_eq!(upgraded.schema_version().unwrap(), 2);
        let connection = upgraded.connection.lock().unwrap();
        let drafts: i64 = connection
            .query_row("SELECT count(*) FROM sqlite_schema WHERE name = 'drafts'", [], |row| row.get(0))
            .unwrap();
        assert_eq!(drafts, 0);
        assert_eq!(count(&connection, "accounts"), 1, "the account stays");
    }

    #[test]
    fn google_accounts_are_keyed_by_subject_never_by_email() {
        let file = TempDatabase::new();
        let store = Store::open(&file.0).unwrap();

        let first = store.upsert_google_account("sub-1", "ada@example.org", "Ada", 1_000).unwrap();
        let updated = store.upsert_google_account("sub-1", "ada.lovelace@example.org", "Ada Lovelace", 2_000).unwrap();
        assert_eq!(first.id, updated.id);
        assert_eq!(updated.email, "ada.lovelace@example.org");
        assert_eq!(updated.name, "Ada Lovelace");

        // A different Google subject reusing the previous email gets a separate account.
        let other = store.upsert_google_account("sub-2", "ada@example.org", "Another Ada", 3_000).unwrap();
        assert_ne!(first.id, other.id);
    }

    #[test]
    fn sessions_slide_for_30_days_expire_when_idle_and_end_on_logout() {
        let file = TempDatabase::new();
        let store = Store::open(&file.0).unwrap();
        let account = store.upsert_google_account("sub-1", "ada@example.org", "Ada", 1_000).unwrap();

        store.create_session("hash-1", &account.id, 10_000).unwrap();
        // Using the session on day 20 slides its last_used_at forward.
        let day20 = 10_000 + 20 * 24 * 60 * 60 * 1000;
        assert_eq!(store.authenticate_session("hash-1", day20).unwrap(), Some(account.clone()));

        // Day 45 is 25 days after day 20, so the session is still active.
        let day45 = 10_000 + 45 * 24 * 60 * 60 * 1000;
        assert_eq!(store.authenticate_session("hash-1", day45).unwrap(), Some(account.clone()));

        // 31 days after day 45 it has expired and is deleted on lookup.
        let day76 = day45 + 31 * 24 * 60 * 60 * 1000;
        assert_eq!(store.authenticate_session("hash-1", day76).unwrap(), None);
        assert_eq!(count(&store.connection.lock().unwrap(), "sessions"), 0);

        // Sign-out removes the session immediately.
        store.create_session("hash-2", &account.id, day76).unwrap();
        assert!(store.delete_session("hash-2").unwrap());
        assert!(!store.delete_session("hash-2").unwrap());
        assert_eq!(store.authenticate_session("hash-2", day76 + 1000).unwrap(), None);
    }

    #[test]
    fn the_account_page_sees_only_its_own_live_sessions_and_can_end_them() {
        let file = TempDatabase::new();
        let store = Store::open(&file.0).unwrap();
        let ada = store.upsert_google_account("sub-ada", "ada@example.org", "Ada", 1_000).unwrap();
        let bob = store.upsert_google_account("sub-bob", "bob@example.org", "Bob", 1_000).unwrap();
        let day = 24 * 60 * 60 * 1000;
        store.create_session("phone", &ada.id, 2_000).unwrap();
        store.create_session("laptop", &ada.id, 3_000).unwrap();
        store.create_session("bob", &bob.id, 3_000).unwrap();
        store.authenticate_session("laptop", 3_000 + day).unwrap();
        let now = 3_000 + day + 1;

        let profile = store.account_profile(&ada.id).unwrap().unwrap();
        assert_eq!((profile.email.as_str(), profile.created_at), ("ada@example.org", 1_000));
        let hashes = |sessions: Vec<SessionRecord>| sessions.into_iter().map(|s| s.token_hash).collect::<Vec<_>>();
        assert_eq!(hashes(store.live_sessions(&ada.id, now).unwrap()), ["laptop", "phone"], "most recent first");
        assert_eq!(
            store.identities(&ada.id).unwrap(),
            [IdentityRecord { provider: "google".into(), subject: "sub-ada".into() }]
        );

        assert!(!store.end_account_session(&ada.id, "bob").unwrap(), "never another account's session");
        assert!(store.end_account_session(&ada.id, "phone").unwrap());
        store.create_session("tablet", &ada.id, now).unwrap();
        assert_eq!(store.end_other_sessions(&ada.id, "laptop").unwrap(), 1);
        assert_eq!(hashes(store.live_sessions(&ada.id, now).unwrap()), ["laptop"]);
        assert_eq!(hashes(store.live_sessions(&bob.id, now).unwrap()), ["bob"], "Bob is untouched");

        // Listing deletes what has been idle past the 30 days, so the page shows only what's stored.
        store.create_session("old-phone", &ada.id, 2_000).unwrap();
        assert_eq!(hashes(store.live_sessions(&ada.id, 2_000 + 31 * day).unwrap()), ["laptop"], "idle ones go");
        assert!(!store.end_account_session(&ada.id, "old-phone").unwrap(), "deleted, not just hidden");
    }

    #[test]
    fn deleting_an_account_through_the_store_leaves_others_alone() {
        let file = TempDatabase::new();
        let store = Store::open(&file.0).unwrap();
        let ada = store.upsert_google_account("sub-ada", "ada@example.org", "Ada", 1_000).unwrap();
        let bob = store.upsert_google_account("sub-bob", "bob@example.org", "Bob", 1_000).unwrap();
        store.create_session("ada", &ada.id, 2_000).unwrap();
        store.create_session("bob", &bob.id, 2_000).unwrap();

        assert!(store.delete_account(&ada.id).unwrap());
        assert!(!store.delete_account(&ada.id).unwrap(), "already gone");
        assert_eq!(store.account_profile(&ada.id).unwrap(), None);
        assert_eq!(store.authenticate_session("ada", 2_001).unwrap(), None);
        assert!(store.identities(&ada.id).unwrap().is_empty());
        assert_eq!(store.authenticate_session("bob", 2_001).unwrap(), Some(bob));
        // Signing in again with the same Google account starts a new, empty account.
        let again = store.upsert_google_account("sub-ada", "ada@example.org", "Ada", 3_000).unwrap();
        assert_ne!(again.id, ada.id);
    }
}
