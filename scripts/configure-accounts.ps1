#Requires -Version 7
<#
.SYNOPSIS
    Verifies and installs the Google OAuth 2.0 client id and secret for skaldoria-accounts on
    the Raspberry Pi at 192.168.0.29.

.DESCRIPTION
    Checks the client id and secret directly against Google's token endpoint before touching the Pi,
    then sends each value over SSH standard input only and encrypts it on the Pi with
    `systemd-creds encrypt --with-key=host` into /etc/skaldoria (root, 0600). A systemd drop-in
    passes them into the DynamicUser service via $CREDENTIALS_DIRECTORY and opens outbound access
    so the service can reach Google's fixed OAuth endpoints.

    Secrets never appear on screen, on a command line, or in the repository.

    Keep the Google OAuth consent screen in Testing mode (with your own account as a test user)
    until phase 5 adds the privacy page, data export, and account deletion.

.EXAMPLE
    .\scripts\configure-accounts.ps1             # status: credentials, service, /api/me probes
.EXAMPLE
    .\scripts\configure-accounts.ps1 -Install    # prompt for client id & secret, verify, install
.EXAMPLE
    .\scripts\configure-accounts.ps1 -Remove     # delete credentials and revert to loopback-only
#>
param(
    [switch]$Install,
    [switch]$Remove,
    [switch]$SkipCheck,
    [string]$PublicOrigin = 'https://skaldoria.app',
    [string]$PiHost = '192.168.0.29',
    [string]$SshKey = "$env:USERPROFILE/.agents/skills/connect-to-mantis-pi/keys/id_ed25519"
)
$ErrorActionPreference = 'Stop'
if ($Install -and $Remove) { throw 'Choose -Install or -Remove, not both.' }

$PublicOrigin = $PublicOrigin.Trim().TrimEnd('/')
$PublicHost = ($PublicOrigin -replace '^https?://', '')
$Unit = 'skaldoria-accounts'
$CredDir = '/etc/skaldoria'
$DropInDir = "/etc/systemd/system/$Unit.service.d"
$DropInFile = "$DropInDir/google.conf"
$SshOptions = @('-i', $SshKey, '-o', 'BatchMode=yes', '-o', 'ConnectTimeout=10')
$PiLogin = "root@$PiHost"

function Invoke-Pi([string]$Command) {
    & ssh @SshOptions $PiLogin $Command
    if ($LASTEXITCODE -ne 0) { throw "On the Pi, '$Command' failed with exit code $LASTEXITCODE." }
}

function Read-SecretPrompt([string]$Prompt) {
    $secure = Read-Host $Prompt -AsSecureString
    try {
        [System.Net.NetworkCredential]::new('', $secure).Password.Trim()
    } finally {
        $secure.Dispose()
    }
}

# Google's token endpoint authenticates client_id + client_secret before checking the authorization
# code. A dummy code returns error="invalid_grant" when the pair is valid, and "invalid_client"
# when either value is wrong.
function Test-GoogleCredentials([string]$ClientId, [string]$ClientSecret) {
    $client = [System.Net.Http.HttpClient]::new()
    $client.Timeout = [TimeSpan]::FromSeconds(15)
    try {
        $pairs = [System.Collections.Generic.Dictionary[string, string]]::new()
        $pairs['grant_type'] = 'authorization_code'
        $pairs['code'] = 'skaldoria-credential-check'
        $pairs['redirect_uri'] = "$PublicOrigin/api/auth/google/callback"
        $pairs['client_id'] = $ClientId
        $pairs['client_secret'] = $ClientSecret
        $content = [System.Net.Http.FormUrlEncodedContent]::new($pairs)
        $response = $client.PostAsync('https://oauth2.googleapis.com/token', $content).GetAwaiter().GetResult()
        $body = $response.Content.ReadAsStringAsync().GetAwaiter().GetResult()
    } finally {
        $client.Dispose()
    }
    try {
        $json = $body | ConvertFrom-Json
    } catch {
        throw "Unexpected response from Google (HTTP $([int]$response.StatusCode))."
    }
    if ($json.error -eq 'invalid_grant') {
        Write-Host 'Google accepted the client id and secret.' -ForegroundColor Green
        return
    }
    if ($json.error -eq 'invalid_client') {
        $detail = if ($json.error_description) { ": $($json.error_description)" } else { '' }
        throw "Google rejected the client id or secret (invalid_client$detail). Nothing on the Pi was changed."
    }
    $description = if ($json.error_description) { "$($json.error): $($json.error_description)" } else { "$($json.error)" }
    throw "Could not verify credentials with Google ($description). Nothing on the Pi was changed."
}

function Test-PublicSignInAvailable {
    $address = Resolve-DnsName $PublicHost -Type A -Server 1.1.1.1 -DnsOnly -ErrorAction SilentlyContinue |
        Where-Object Type -eq 'A' | Select-Object -First 1 -ExpandProperty IPAddress
    if (-not $address) { return $null }
    $body = & curl.exe --silent --max-time 10 --resolve "${PublicHost}:443:$address" "$PublicOrigin/api/me"
    if ($LASTEXITCODE -ne 0 -or -not $body) { return $null }
    try { ($body | ConvertFrom-Json).signInAvailable } catch { $null }
}

function Show-Status {
    $info = & ssh @SshOptions $PiLogin @"
set -e
printf 'active=%s\n' "`$(systemctl is-active $Unit 2>/dev/null || echo inactive)"
printf 'id_cred=%s\n' "`$(test -s $CredDir/google-client-id.cred && echo yes || echo no)"
printf 'secret_cred=%s\n' "`$(test -s $CredDir/google-client-secret.cred && echo yes || echo no)"
printf 'dropin=%s\n' "`$(test -f $DropInFile && echo yes || echo no)"
printf 'me_public=%s\n' "`$(curl --fail --silent --max-time 2 -H 'Host: $PublicHost' http://127.0.0.1:8099/api/me 2>/dev/null || echo unavailable)"
"@
    if ($LASTEXITCODE -ne 0 -or -not $info) {
        Write-Host 'Pi:          unreachable' -ForegroundColor Red
        return
    }
    $map = @{}
    foreach ($line in $info) {
        $parts = "$line" -split '=', 2
        if ($parts.Length -eq 2) { $map[$parts[0]] = $parts[1] }
    }
    Write-Host "Service:     $Unit is $($map['active'])"
    Write-Host "Credentials: client-id=$($map['id_cred']), client-secret=$($map['secret_cred']), drop-in=$($map['dropin'])"
    Write-Host "Pi /api/me:  $($map['me_public'])"
    $publicState = Test-PublicSignInAvailable
    $publicLabel = if ($null -eq $publicState) { 'unreachable' } elseif ($publicState) { 'signInAvailable=true' } else { 'signInAvailable=false' }
    Write-Host "Public:      $PublicOrigin/api/me -> $publicLabel"
}

function Install-Credentials {
    $clientId = (Read-Host 'Google OAuth Client ID (ends with .apps.googleusercontent.com)').Trim()
    if (-not $clientId -or $clientId -match '\s') {
        throw 'Client ID cannot be empty or contain whitespace.'
    }
    if (-not $SkipCheck -and -not $clientId.EndsWith('.apps.googleusercontent.com')) {
        throw 'That does not look like a Google Web OAuth Client ID (expected *.apps.googleusercontent.com). Pass -SkipCheck to override.'
    }
    $clientSecret = Read-SecretPrompt 'Google OAuth Client Secret (hidden)'
    try {
        if (-not $clientSecret -or $clientSecret -match '\s') {
            throw 'Client Secret cannot be empty or contain whitespace.'
        }
        if (-not $SkipCheck) {
            Test-GoogleCredentials -ClientId $clientId -ClientSecret $clientSecret
        }

        Invoke-Pi "install -d -o root -g root -m 0700 $CredDir && install -d -o root -g root -m 0755 $DropInDir"

        # Pipe each secret over SSH stdin only; strip any CRLF and encrypt with the host key.
        $clientId | & ssh @SshOptions $PiLogin "umask 077; tr -d '\r\n' | systemd-creds encrypt --with-key=host --name=google-client-id - $CredDir/google-client-id.cred.new && mv -f $CredDir/google-client-id.cred.new $CredDir/google-client-id.cred"
        if ($LASTEXITCODE -ne 0) { throw 'Encrypting google-client-id on the Pi failed.' }

        $clientSecret | & ssh @SshOptions $PiLogin "umask 077; tr -d '\r\n' | systemd-creds encrypt --with-key=host --name=google-client-secret - $CredDir/google-client-secret.cred.new && mv -f $CredDir/google-client-secret.cred.new $CredDir/google-client-secret.cred"
        if ($LASTEXITCODE -ne 0) { throw 'Encrypting google-client-secret on the Pi failed.' }
    } finally {
        $clientSecret = $null
    }

    $originLine = if ($PublicOrigin -ne 'https://skaldoria.app') { "`nEnvironment=SKALDORIA_PUBLIC_ORIGIN=$PublicOrigin" } else { '' }
    $dropIn = @"
# Installed by scripts/configure-accounts.ps1. Passes the host-encrypted Google OAuth credentials
# into the DynamicUser service via `$CREDENTIALS_DIRECTORY and allows outbound HTTPS to Google's
# fixed endpoints.
[Service]
LoadCredentialEncrypted=google-client-id:$CredDir/google-client-id.cred
LoadCredentialEncrypted=google-client-secret:$CredDir/google-client-secret.cred$originLine
IPAddressDeny=
IPAddressAllow=
"@
    ($dropIn.Replace("`r`n", "`n")) | & ssh @SshOptions $PiLogin "umask 022; cat > $DropInFile.new && mv -f $DropInFile.new $DropInFile"
    if ($LASTEXITCODE -ne 0) { throw 'Installing the systemd drop-in on the Pi failed.' }

    # If the service doesn't come back healthy with sign-in, the drop-in goes again, so a bad
    # credential costs sign-in only, never the rest of /api/ on the public site.
    $verifyScript = @"
set -eu
revert() {
    echo 'skaldoria-accounts did not come back with sign-in; removing the drop-in so it runs without.' >&2
    journalctl -u $Unit -n 20 --no-pager -o cat >&2 || true
    rm -f $DropInFile
    systemctl daemon-reload
    systemctl restart $Unit || true
    exit 1
}
systemctl daemon-reload
systemd-analyze verify /etc/systemd/system/$Unit.service 2>&1 | grep -v world-writable || true
systemctl restart $Unit || revert
healthy=false
for attempt in `$(seq 1 30); do
    if curl --fail --silent --max-time 2 http://127.0.0.1:8099/api/health | python3 -c 'import json,sys; assert json.load(sys.stdin).get("ok") is True' 2>/dev/null; then
        healthy=true
        break
    fi
    sleep 0.3
done
[ "`$healthy" = true ] || revert
curl --fail --silent --max-time 2 -H 'Host: $PublicHost' http://127.0.0.1:8099/api/me | python3 -c 'import json,sys; d=json.load(sys.stdin); assert d.get("signInAvailable") is True, d' || revert
curl --fail --silent --max-time 2 -H 'Host: ${PiHost}:8090' http://127.0.0.1:8099/api/me | python3 -c 'import json,sys; d=json.load(sys.stdin); assert d.get("signInAvailable") is False, d' || revert
"@
    ($verifyScript.Replace("`r`n", "`n")) | & ssh @SshOptions $PiLogin 'bash -s'
    if ($LASTEXITCODE -ne 0) { throw 'skaldoria-accounts did not start with the Google credentials (see the log above). It is running again without sign-in; the encrypted credentials stay in /etc/skaldoria for another try.' }

    Write-Host "`nGoogle sign-in is configured and active for $PublicOrigin (disabled on LAN)." -ForegroundColor Green
    Write-Host 'Reminder: keep the Google OAuth consent screen in Testing mode (with your test account only) until phase 5 adds the privacy page and account deletion.' -ForegroundColor Yellow
}

function Remove-Credentials {
    Invoke-Pi "rm -f $DropInFile $CredDir/google-client-id.cred $CredDir/google-client-secret.cred; rmdir $DropInDir 2>/dev/null || true; systemctl daemon-reload; systemctl restart $Unit"
    Write-Host 'Google credentials removed. skaldoria-accounts is back to loopback-only with sign-in disabled.' -ForegroundColor Yellow
}

if ($Install) { Install-Credentials }
elseif ($Remove) { Remove-Credentials }
else { Show-Status }
