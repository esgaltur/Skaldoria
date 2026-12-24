param(
    [string]$PiHost = '192.168.0.29',
    [string]$SshKey = "$env:USERPROFILE/.agents/skills/connect-to-mantis-pi/keys/id_ed25519",
    [switch]$SkipBuild
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Push-Location $projectRoot
try {
    if (-not $SkipBuild) {
        & ./gradlew.bat :skaldoria-web:wasmJsBrowserDistribution -PwarningsAsErrors
        if ($LASTEXITCODE -ne 0) { throw 'Web build failed' }
    }
    $distribution = Join-Path $projectRoot 'apps/web/build/dist/wasmJs/productionExecutable'
    if (-not (Test-Path -LiteralPath "$distribution/index.html")) { throw 'Missing web distribution' }
    $releaseId = Get-Date -Format 'yyyyMMddHHmmss'
    $archive = Join-Path $projectRoot "build/skaldoria-web-$releaseId.tgz"
    & tar -czf $archive -C $distribution .
    if ($LASTEXITCODE -ne 0) { throw 'Could not package web distribution' }
    $sshOptions = @('-i', $SshKey, '-o', 'BatchMode=yes', '-o', 'ConnectTimeout=10')
    & scp @sshOptions $archive "root@${PiHost}:/tmp/skaldoria-web-$releaseId.tgz"
    if ($LASTEXITCODE -ne 0) { throw 'Upload failed' }
    & ssh @sshOptions "root@$PiHost" "mkdir -p /opt/skaldoria-relay/releases/$releaseId"
    if ($LASTEXITCODE -ne 0) { throw 'Could not stage relay' }
    & scp @sshOptions services/relay/server.py services/relay/session_store.py services/relay/portals.py services/relay/skaldoria-relay.service services/relay/nginx-skaldoria.conf services/relay/nginx-skaldoria-http.conf services/relay/nginx-skaldoria-headers.conf "root@${PiHost}:/opt/skaldoria-relay/releases/$releaseId/"
    if ($LASTEXITCODE -ne 0) { throw 'Relay upload failed' }
    $remoteScript = @'
set -eu
release=__RELEASE__
web=/var/www/skaldoria-releases/$release
relay=/opt/skaldoria-relay/releases/$release
mkdir -p "$web"
tar -xzf "/tmp/skaldoria-web-$release.tgz" -C "$web"
test -f "$web/index.html"
test -d "$web/workers"
python3 -m py_compile "$relay/server.py" "$relay/session_store.py" "$relay/portals.py"
old_web=$(readlink -f /var/www/skaldoria-current 2>/dev/null || true)
old_relay=$(readlink -f /opt/skaldoria-relay/current 2>/dev/null || true)
if [ -n "$old_web" ] && [ -d "$old_web/workers" ]; then
    cp -a --update=none "$old_web/workers/." "$web/workers/"
fi
# Old content-hashed wasms are deliberately NOT carried forward: a stale loader requesting one
# must 404 rather than silently run the previous release. Each release ships only its own wasms.
# Windows tar records every file as 666 and every folder as 777, and root keeps those modes when
# it unpacks. The public site's code must be writable by root alone.
chown -R root:root "$web"
chmod -R u=rwX,go=rX "$web"
if [ -n "$(find "$web" ! -type l -perm -o+w)" ]; then echo 'The release is still world-writable' >&2; exit 1; fi
site_config=$(readlink -f /etc/nginx/sites-enabled/skaldoria)
case "$site_config" in /etc/nginx/sites-enabled/skaldoria|/etc/nginx/sites-available/skaldoria) ;; *) exit 1 ;; esac
mkdir -p /var/backups/skaldoria
backup_config=/var/backups/skaldoria/nginx-$release.conf
cp "$site_config" "$backup_config"
# The site's rate-limit zone and header snippet live outside the site file; each is backed up, or
# removed again on rollback when this release is the first to install it.
http_config=/etc/nginx/conf.d/skaldoria-http.conf
headers_config=/etc/nginx/snippets/skaldoria-headers.conf
backup_http=/var/backups/skaldoria/http-$release.conf
backup_headers=/var/backups/skaldoria/headers-$release.conf
if [ -f "$http_config" ]; then cp "$http_config" "$backup_http"; fi
if [ -f "$headers_config" ]; then cp "$headers_config" "$backup_headers"; fi
restore_nginx() {
    cp "$backup_config" "$site_config"
    if [ -f "$backup_http" ]; then cp "$backup_http" "$http_config"; else rm -f "$http_config"; fi
    if [ -f "$backup_headers" ]; then cp "$backup_headers" "$headers_config"; else rm -f "$headers_config"; fi
}
mkdir -p /etc/nginx/snippets
cp "$relay/nginx-skaldoria-http.conf" "$http_config"
cp "$relay/nginx-skaldoria-headers.conf" "$headers_config"
cp "$relay/nginx-skaldoria.conf" "$site_config"
if ! nginx -t; then
    restore_nginx
    exit 1
fi
ln -s "$web" /var/www/skaldoria-current.next
mv -Tf /var/www/skaldoria-current.next /var/www/skaldoria-current
ln -s "$relay" /opt/skaldoria-relay/current.next
mv -Tf /opt/skaldoria-relay/current.next /opt/skaldoria-relay/current
cp "$relay/skaldoria-relay.service" /etc/systemd/system/skaldoria-relay.service
systemctl daemon-reload
systemctl enable skaldoria-relay
systemctl restart skaldoria-relay
systemctl reload nginx
healthy=false
for attempt in $(seq 1 20); do
    if curl --fail --silent http://127.0.0.1:8090/relay/health | python3 -c 'import json,sys; assert json.load(sys.stdin).get("ok") is True' 2>/dev/null; then
        healthy=true
        break
    fi
    sleep 0.3
done
if [ "$healthy" != true ]; then
    if [ -n "$old_web" ]; then ln -sfn "$old_web" /var/www/skaldoria-current; fi
    if [ -n "$old_relay" ]; then ln -sfn "$old_relay" /opt/skaldoria-relay/current; systemctl restart skaldoria-relay; fi
    restore_nginx
    systemctl reload nginx
    exit 1
fi
# A failed deploy leaves its upload here, to look at; a live one doesn't need it.
rm -f "/tmp/skaldoria-web-$release.tgz" "/tmp/deploy-web-$release.sh"
printf '\nRelease %s is live on port 8090\n' "$release"
'@
    $scriptFile = Join-Path $projectRoot "build/deploy-web-$releaseId.sh"
    [IO.File]::WriteAllText($scriptFile, $remoteScript.Replace('__RELEASE__', $releaseId).Replace("`r`n", "`n"), [Text.UTF8Encoding]::new($false))
    & scp @sshOptions $scriptFile "root@${PiHost}:/tmp/deploy-web-$releaseId.sh"
    if ($LASTEXITCODE -ne 0) { throw 'Deploy script upload failed' }
    & ssh @sshOptions "root@$PiHost" "bash /tmp/deploy-web-$releaseId.sh"
    if ($LASTEXITCODE -ne 0) { throw 'Deployment failed' }
    Write-Host "Skaldoria SPA: http://${PiHost}:8090/"
} finally { Pop-Location }
