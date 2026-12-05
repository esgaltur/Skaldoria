//! "Download my data": everything the service stores about an account, written for a person to
//! read, with dates in UTC rather than the database's Unix milliseconds.

use crate::store::{AccountProfile, IdentityRecord, SessionRecord};
use serde::Serialize;

/// Where a person's documents are, since the export holds none of them.
const DOCUMENTS: &str = "Skaldoria's server stores no documents. Your drafts stay in your browser, and the files you save are wherever you saved them.";

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AccountExport {
    site: String,
    exported_at: String,
    account: ExportedAccount,
    sign_in_methods: Vec<ExportedIdentity>,
    signed_in_devices: Vec<ExportedSession>,
    documents: &'static str,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct ExportedAccount {
    id: String,
    email: String,
    name: String,
    created_at: String,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct ExportedIdentity {
    provider: String,
    /// The provider's id for the person, which is how sign-in finds the account.
    account_id_at_provider: String,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct ExportedSession {
    signed_in_at: String,
    last_used_at: String,
}

impl AccountExport {
    pub fn new(
        site: &str,
        profile: &AccountProfile,
        identities: &[IdentityRecord],
        sessions: &[SessionRecord],
        now_ms: i64,
    ) -> AccountExport {
        AccountExport {
            site: site.to_string(),
            exported_at: utc_timestamp(now_ms),
            account: ExportedAccount {
                id: profile.id.clone(),
                email: profile.email.clone(),
                name: profile.name.clone(),
                created_at: utc_timestamp(profile.created_at),
            },
            sign_in_methods: identities
                .iter()
                .map(|identity| ExportedIdentity {
                    provider: identity.provider.clone(),
                    account_id_at_provider: identity.subject.clone(),
                })
                .collect(),
            signed_in_devices: sessions
                .iter()
                .map(|session| ExportedSession {
                    signed_in_at: utc_timestamp(session.created_at),
                    last_used_at: utc_timestamp(session.last_used_at),
                })
                .collect(),
            documents: DOCUMENTS,
        }
    }
}

/// Unix milliseconds as an ISO 8601 UTC time to the second, such as `2026-12-05T08:09:10Z`.
pub fn utc_timestamp(unix_ms: i64) -> String {
    let seconds = unix_ms.div_euclid(1000);
    let (days, second_of_day) = (seconds.div_euclid(86_400), seconds.rem_euclid(86_400));
    let (year, month, day) = civil_from_days(days);
    let (hour, minute, second) = (second_of_day / 3600, second_of_day % 3600 / 60, second_of_day % 60);
    format!("{year:04}-{month:02}-{day:02}T{hour:02}:{minute:02}:{second:02}Z")
}

/// The proleptic Gregorian date `days` after 1970-01-01: Howard Hinnant's `civil_from_days`
/// (http://howardhinnant.github.io/date_algorithms.html), counted in 400-year eras.
fn civil_from_days(days: i64) -> (i64, i64, i64) {
    let shifted = days + 719_468; // Days since 0000-03-01, so leap days fall at the end of a year.
    let era = shifted.div_euclid(146_097);
    let day_of_era = shifted.rem_euclid(146_097);
    let year_of_era = (day_of_era - day_of_era / 1460 + day_of_era / 36_524 - day_of_era / 146_096) / 365;
    let day_of_year = day_of_era - (365 * year_of_era + year_of_era / 4 - year_of_era / 100);
    let month_from_march = (5 * day_of_year + 2) / 153;
    let day = day_of_year - (153 * month_from_march + 2) / 5 + 1;
    let month = if month_from_march < 10 { month_from_march + 3 } else { month_from_march - 9 };
    let year = year_of_era + era * 400 + i64::from(month <= 2);
    (year, month, day)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn utc_timestamps_match_the_calendar() {
        assert_eq!(utc_timestamp(0), "1970-01-01T00:00:00Z");
        assert_eq!(utc_timestamp(951_782_400_000), "2000-02-29T00:00:00Z", "a leap day in a 400-year leap year");
        assert_eq!(utc_timestamp(1_796_458_150_999), "2026-12-05T08:09:10Z", "milliseconds are cut, not rounded");
        assert_eq!(utc_timestamp(-1), "1969-12-31T23:59:59Z", "before 1970");
    }

    #[test]
    fn the_export_says_where_documents_are_and_holds_no_session_token() {
        let profile = AccountProfile {
            id: "a1".into(),
            email: "ada@example.org".into(),
            name: "Ada".into(),
            created_at: 951_782_400_000,
        };
        let identities = [IdentityRecord { provider: "google".into(), subject: "sub-1".into() }];
        let sessions = [SessionRecord { token_hash: "secret-hash".into(), created_at: 0, last_used_at: -1 }];
        let export = AccountExport::new("skaldoria.app", &profile, &identities, &sessions, 1_796_458_150_000);
        let json = serde_json::to_value(&export).unwrap();
        assert_eq!(
            json,
            serde_json::json!({
                "site": "skaldoria.app",
                "exportedAt": "2026-12-05T08:09:10Z",
                "account": { "id": "a1", "email": "ada@example.org", "name": "Ada", "createdAt": "2000-02-29T00:00:00Z" },
                "signInMethods": [{ "provider": "google", "accountIdAtProvider": "sub-1" }],
                "signedInDevices": [{ "signedInAt": "1970-01-01T00:00:00Z", "lastUsedAt": "1969-12-31T23:59:59Z" }],
                "documents": DOCUMENTS,
            })
        );
        assert!(!json.to_string().contains("secret-hash"));
    }
}
