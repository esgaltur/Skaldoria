#Requires -Version 7
<#
.SYNOPSIS
    Builds the accounts service and deploys it to the Pi at 192.168.0.29, rolling back if it
    doesn't come up healthy.

.DESCRIPTION
    Runs the service's tests here, builds its Linux ARM64 binary in Docker
    (services/accounts/Dockerfile), and stages it on the Pi as a versioned release in
    /opt/skaldoria-accounts/releases, which current points to.

    A new release may migrate the database, and an older release refuses a newer schema. So before
    switching, the script stops the service and copies the database
    (/var/lib/skaldoria-accounts/accounts.db) to /var/backups/skaldoria (root, 0600). If the new
    release doesn't report healthy within 10 s, the previous release, its unit and that copy come
    back. The newest three releases are kept, and at most five copies. A daily timer
    (skaldoria-accounts-prune.timer) deletes copies once they are 14 days old, so a deleted
    account doesn't live on in them.

    nginx serves the service at /api/. That route is in services/relay/nginx-skaldoria.conf, which
    scripts/deploy-web.ps1 installs.

.EXAMPLE
    .\scripts\deploy-accounts.ps1
#>
param(
    [string]$PiHost = '192.168.0.29',
    [string]$SshKey = "$env:USERPROFILE/.agents/skills/connect-to-mantis-pi/keys/id_ed25519",
    [switch]$SkipTests
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$service = Join-Path $projectRoot 'services/accounts'
$releaseId = Get-Date -Format 'yyyyMMddHHmmss'
$output = Join-Path $projectRoot "build/accounts-$releaseId"
$sshOptions = @('-i', $SshKey, '-o', 'BatchMode=yes', '-o', 'ConnectTimeout=10')
$piLogin = "root@$PiHost"
$staged = "/tmp/skaldoria-accounts-$releaseId"

if (-not $SkipTests) {
    & cargo test --locked --manifest-path (Join-Path $service 'Cargo.toml')
    if ($LASTEXITCODE -ne 0) { throw 'The accounts tests failed.' }
}
& docker build --platform linux/amd64 --output "type=local,dest=$output" $service
if ($LASTEXITCODE -ne 0) { throw 'Building the accounts service for the Pi failed. Is Docker running?' }

$remoteScript = @'
set -eu
release=__RELEASE__
staged=/tmp/skaldoria-accounts-$release
root=/opt/skaldoria-accounts
dir=$root/releases/$release
unit=/etc/systemd/system/skaldoria-accounts.service
state=/var/lib/private/skaldoria-accounts
database=$state/accounts.db
backups=/var/backups/skaldoria

install -d -o root -g root -m 0755 "$root" "$root/releases" "$dir"
install -o root -g root -m 0755 "$staged/skaldoria-accounts" "$dir/skaldoria-accounts"
install -o root -g root -m 0644 "$staged/skaldoria-accounts.service" "$dir/skaldoria-accounts.service"
install -o root -g root -m 0644 "$staged/skaldoria-accounts-prune.service" "$staged/skaldoria-accounts-prune.timer" "$dir/"
rm -rf "$staged"
# It runs on this processor before anything changes.
"$dir/skaldoria-accounts" --version

mkdir -p "$backups"
old=$(readlink -f "$root/current" 2>/dev/null || true)
old_unit=
if [ -f "$unit" ]; then
    old_unit=$backups/accounts-$release.service
    cp "$unit" "$old_unit"
fi

# Stopped, the database is whole in its file: closing it checkpoints the write-ahead log, and
# whatever a killed process left in the log is copied with it.
systemctl stop skaldoria-accounts 2>/dev/null || true
saved=
if [ -f "$database" ]; then
    saved=$backups/accounts-$release.db
    install -o root -g root -m 0600 "$database" "$saved"
    if [ -f "$database-wal" ]; then install -o root -g root -m 0600 "$database-wal" "$saved-wal"; fi
fi

rollback() {
    echo "Release $release did not come up healthy. Rolling back." >&2
    journalctl -u skaldoria-accounts -n 20 --no-pager -o cat >&2 || true
    systemctl stop skaldoria-accounts 2>/dev/null || true
    # No copy means there was no database, so this release created what is there now.
    rm -f "$database" "$database-wal" "$database-shm"
    if [ -n "$saved" ]; then
        owner=$(stat -c %u:%g "$state")
        install -o "${owner%:*}" -g "${owner#*:}" -m 0600 "$saved" "$database"
        if [ -f "$saved-wal" ]; then install -o "${owner%:*}" -g "${owner#*:}" -m 0600 "$saved-wal" "$database-wal"; fi
    fi
    if [ -n "$old" ] && [ -n "$old_unit" ]; then
        ln -sfn "$old" "$root/current"
        cp "$old_unit" "$unit"
        systemctl daemon-reload
        systemctl start skaldoria-accounts || true
        echo "Release $(basename "$old") is back." >&2
    else
        systemctl disable skaldoria-accounts 2>/dev/null || true
        rm -f "$root/current" "$unit"
        systemctl daemon-reload
    fi
    exit 1
}

ln -sfn "$dir" "$root/current.next"
mv -Tf "$root/current.next" "$root/current"
install -o root -g root -m 0644 "$dir/skaldoria-accounts.service" "$unit"
systemctl daemon-reload
systemd-analyze verify "$unit" || rollback
systemctl enable skaldoria-accounts >/dev/null 2>&1 || rollback
systemctl start skaldoria-accounts || rollback
healthy=false
for attempt in $(seq 1 30); do
    if curl --fail --silent --max-time 2 http://127.0.0.1:8099/api/health | python3 -c 'import json,sys; assert json.load(sys.stdin).get("ok") is True' 2>/dev/null; then
        healthy=true
        break
    fi
    sleep 0.3
done
[ "$healthy" = true ] || rollback

# Keep the three newest releases and the five newest copies.
ls -1dt "$root"/releases/* | tail -n +4 | while read -r stale; do
    if [ "$stale" != "$dir" ] && [ "$stale" != "$old" ]; then rm -rf "$stale"; fi
done
ls -1t "$backups"/accounts-*.db 2>/dev/null | tail -n +6 | while read -r stale; do rm -f "$stale" "$stale-wal"; done
ls -1t "$backups"/accounts-*.service 2>/dev/null | tail -n +6 | while read -r stale; do rm -f "$stale"; done
# And none older than 14 days, daily whether or not anything is deployed.
for prune in skaldoria-accounts-prune.service skaldoria-accounts-prune.timer; do
    install -o root -g root -m 0644 "$dir/$prune" "/etc/systemd/system/$prune"
done
systemctl daemon-reload
systemd-analyze verify /etc/systemd/system/skaldoria-accounts-prune.service /etc/systemd/system/skaldoria-accounts-prune.timer
systemctl enable --now skaldoria-accounts-prune.timer >/dev/null 2>&1
systemctl start skaldoria-accounts-prune.service

printf '\nAccounts release %s is live: %s\n' "$release" "$(curl --silent http://127.0.0.1:8099/api/health)"
systemd-analyze security skaldoria-accounts --no-pager | tail -n 1
if curl --fail --silent --max-time 2 http://127.0.0.1:8090/api/health >/dev/null; then
    echo 'nginx serves it at /api/.'
else
    echo 'nginx does not route /api/ to it yet: run scripts/deploy-web.ps1.'
fi
'@

& ssh @sshOptions $piLogin "mkdir -m 0700 $staged"
if ($LASTEXITCODE -ne 0) { throw 'Could not stage the release on the Pi.' }
$scriptFile = Join-Path $output 'deploy.sh'
[IO.File]::WriteAllText($scriptFile, $remoteScript.Replace('__RELEASE__', $releaseId).Replace("`r`n", "`n"), [Text.UTF8Encoding]::new($false))
$units = 'skaldoria-accounts.service', 'skaldoria-accounts-prune.service', 'skaldoria-accounts-prune.timer' | ForEach-Object { Join-Path $service $_ }
& scp @sshOptions -q "$output/skaldoria-accounts" @units $scriptFile "${piLogin}:$staged/"
if ($LASTEXITCODE -ne 0) { throw 'Uploading the release failed.' }
& ssh @sshOptions $piLogin "bash $staged/deploy.sh"
if ($LASTEXITCODE -ne 0) { throw "Deploying accounts release $releaseId failed; see above." }
