#Requires -Version 7
<#
.SYNOPSIS
    The Cloudflare Tunnel that serves skaldoria.app from the Raspberry Pi at 192.168.0.29.

.DESCRIPTION
    Remotely managed, like TengenGo's and Twin Circuit's tunnels. The tunnel and its route live in
    the Cloudflare dashboard: Zero Trust -> Networks -> Tunnels -> skaldoria. On the Pi,
    services/tunnel/cloudflared-skaldoria.service runs it, hardened, with its token in
    /etc/cloudflared/skaldoria.token (root, 0600). Nothing on the Pi listens for the internet.

    Only Skaldoria, and the other sites listed in -RoutesFile, are public from this Pi, each from
    its own loopback port, with 404 for anything else; Mantis stays on the LAN. Skaldoria's route is
    skaldoria.app -> http://127.0.0.1:8090, and port 8090 serves Skaldoria alone. Status and
    -Install check both: the routes as the connector last received them from Cloudflare, and nginx
    on the Pi. Another public site needs its route in the dashboard and in -RoutesFile.

    -RoutesFile is a PowerShell data file kept outside this repository, because those sites aren't
    Skaldoria's to publish: @{ 'example.org' = 'http://127.0.0.1:3100' }. Without it, only
    Skaldoria may be public.

    -Install takes the tunnel's token from where the dashboard's install command left it
    (/etc/cloudflared/token, with the stock cloudflared.service, which it replaces). Without one it
    asks for the token at a hidden prompt and sends it to the Pi over SSH's standard input only: the
    long text after "service install" in the dashboard's install command. The token never appears
    on screen or in the repository.

    Deploy the site with scripts/deploy-web.ps1 first: it installs the hardening the public site
    relies on (visitor addresses from Cloudflare, the relay's rate limit, security headers).

.EXAMPLE
    .\scripts\tunnel.ps1             # status: the Pi's service, its routes, public health
.EXAMPLE
    .\scripts\tunnel.ps1 -Install    # run the tunnel in the hardened service, or rotate its token
.EXAMPLE
    .\scripts\tunnel.ps1 -Remove     # stop it and delete its token from the Pi
#>
param(
    [switch]$Install,
    [switch]$Remove,
    [string]$PiHost = '192.168.0.29',
    [string]$SshKey = "$env:USERPROFILE/.agents/skills/connect-to-mantis-pi/keys/id_ed25519",
    [string]$RoutesFile = (Join-Path $env:USERPROFILE '.skaldoria/tunnel-routes.psd1')
)
$ErrorActionPreference = 'Stop'
if ($Install -and $Remove) { throw 'Choose -Install or -Remove, not both.' }

$Hostname = 'skaldoria.app'
$Origin = 'http://127.0.0.1:8090'
# Everything this Pi may serve to the internet: Skaldoria, and the sites in $RoutesFile.
$PublicRoutes = @{ $Hostname = $Origin }
if (Test-Path -LiteralPath $RoutesFile) {
    $listed = Import-PowerShellDataFile -LiteralPath $RoutesFile
    foreach ($site in $listed.Keys) { $PublicRoutes[$site] = $listed[$site] }
}
$Unit = 'cloudflared-skaldoria'
$TokenPath = '/etc/cloudflared/skaldoria.token'
# What the dashboard's "sudo cloudflared service install <token>" leaves behind.
$StockToken = '/etc/cloudflared/token'
$StockUnits = 'cloudflared.service cloudflared-update.service cloudflared-update.timer'
$SshOptions = @('-i', $SshKey, '-o', 'BatchMode=yes', '-o', 'ConnectTimeout=10')
$PiLogin = "root@$PiHost"

function Invoke-Pi([string]$Command) {
    & ssh @SshOptions $PiLogin $Command
    if ($LASTEXITCODE -ne 0) { throw "On the Pi, '$Command' failed with exit code $LASTEXITCODE." }
}

# The routes the connector last received from Cloudflare, from its own log, or null if none yet.
function Get-Routes {
    $line = & ssh @SshOptions $PiLogin "journalctl -u $Unit --no-pager -o cat | grep 'Updated to new configuration' | tail -n 1"
    $match = [regex]::Match("$line", 'config="(.+)" version=')
    if (-not $match.Success) { return $null }
    $config = $match.Groups[1].Value.Replace('\"', '"') | ConvertFrom-Json
    @($config.ingress)
}

function Format-Routes([object[]]$Rules) {
    ($Rules | ForEach-Object { "$(if ($_.hostname) { $_.hostname } else { '*' }) -> $($_.service)" }) -join ', '
}

# Routes that aren't in $PublicRoutes or the 404 catch-all.
function Get-ExtraRoutes([object[]]$Rules) {
    @($Rules | Where-Object {
        -not (($_.hostname -and $PublicRoutes[$_.hostname] -eq $_.service) -or (-not $_.hostname -and $_.service -eq 'http_status:404'))
    })
}

# The route reaches port 8090, so that port must serve Skaldoria alone. Refuses if another nginx
# site, Mantis's for one, ever listens there too.
function Assert-OnlySkaldoriaOnPort {
    $listeners = & ssh @SshOptions $PiLogin "nginx -T 2>/dev/null | grep -cE '^\s*listen\s+8090\b'"
    if ($LASTEXITCODE -ne 0 -and "$listeners" -ne '0') { throw 'Could not read the nginx configuration on the Pi.' }
    if ([int]"$listeners" -ne 1) {
        throw "nginx on the Pi has $listeners server blocks on port 8090; expected only Skaldoria's. Nothing else may be public."
    }
}

# Asks Cloudflare's resolver directly, so a stale "no such name" in a local cache doesn't hide it.
function Test-PublicHealth {
    $address = Resolve-DnsName $Hostname -Type A -Server 1.1.1.1 -DnsOnly -ErrorAction SilentlyContinue |
        Where-Object Type -eq 'A' | Select-Object -First 1 -ExpandProperty IPAddress
    if (-not $address) { return $false }
    $body = & curl.exe --silent --max-time 10 --resolve "${Hostname}:443:$address" "https://$Hostname/relay/health"
    $LASTEXITCODE -eq 0 -and "$body" -match '"ok":\s*true'
}

function Show-Routes {
    $rules = Get-Routes
    if ($null -eq $rules) {
        Write-Host "Routes:  none received yet. In the dashboard, add the public hostname $Hostname -> HTTP 127.0.0.1:8090." -ForegroundColor Yellow
        return
    }
    Write-Host "Routes:  $(Format-Routes $rules)"
    $extra = Get-ExtraRoutes $rules
    if ($extra.Count -gt 0) {
        Write-Host "         Not allowed: $(Format-Routes $extra). Remove it in the dashboard, or, if it is meant to be public and isn't Mantis, add it to $RoutesFile." -ForegroundColor Red
    } elseif (-not ($rules | Where-Object { $_.hostname -eq $Hostname })) {
        Write-Host "         $Hostname has no route yet: add it in the dashboard, as HTTP 127.0.0.1:8090." -ForegroundColor Yellow
    }
}

function Show-Status {
    # The current run only: its invocation id tags every line it logged.
    $state = & ssh @SshOptions $PiLogin "systemctl is-active $Unit; journalctl _SYSTEMD_INVOCATION_ID=`$(systemctl show $Unit -p InvocationID --value) --no-pager -o cat 2>/dev/null | grep -c 'Registered tunnel connection'" 2>$null
    if (-not $state) { Write-Host 'Pi:      unreachable' -ForegroundColor Red; return }
    Write-Host "Pi:      $Unit is $($state[0]), $($state[1]) connection(s) registered since it started"
    Show-Routes
    Write-Host "Public:  https://$Hostname/relay/health $(if (Test-PublicHealth) { 'answers' } else { 'does not answer' })"
}

function Install-Tunnel {
    Assert-OnlySkaldoriaOnPort

    # The unit first; it is not secret.
    $unitSource = Join-Path $PSScriptRoot "..\services\tunnel\$Unit.service"
    & scp @SshOptions -q $unitSource "${PiLogin}:/tmp/$Unit.service"
    if ($LASTEXITCODE -ne 0) { throw 'Copying the unit to the Pi failed.' }
    Invoke-Pi "install -o root -g root -m 0644 /tmp/$Unit.service /etc/systemd/system/$Unit.service && rm /tmp/$Unit.service && systemd-analyze verify /etc/systemd/system/$Unit.service 2>&1 | grep -v world-writable || true"

    # Then the token: the one the dashboard's install command left, or one pasted here.
    $stock = & ssh @SshOptions $PiLogin "test -s $StockToken && echo yes || echo no"
    if ("$stock" -eq 'yes') {
        Invoke-Pi "install -o root -g root -m 0600 $StockToken $TokenPath"
        Write-Host "Token taken from $StockToken, which the dashboard's install command left."
    } else {
        $secure = Read-Host 'Paste the tunnel token (hidden)' -AsSecureString
        $token = [System.Net.NetworkCredential]::new('', $secure).Password.Trim()
        $secure.Dispose()
        # A tunnel token is base64 of {"a": account, "t": tunnel id, "s": secret}. Checked here, so a
        # wrong paste fails on this PC instead of in a restart loop on the Pi.
        try {
            $fields = [System.Text.Encoding]::UTF8.GetString([System.Convert]::FromBase64String($token)) | ConvertFrom-Json
            if (-not ($fields.a -and $fields.t -and $fields.s)) { throw 'missing fields' }
        } catch {
            $token = $null
            throw 'That is not a Cloudflare Tunnel token (the long text after "service install").'
        }
        Write-Host "Tunnel $($fields.t)"
        $token | & ssh @SshOptions $PiLogin "umask 077; mkdir -p /etc/cloudflared; head -c 4096 > $TokenPath.new && mv $TokenPath.new $TokenPath"
        $written = $LASTEXITCODE
        $token = $null
        if ($written -ne 0) { throw 'Writing the tunnel token on the Pi failed.' }
    }

    # One connector only: the hardened one replaces the stock service and its no-op update timer
    # (cloudflared updates through apt). If it doesn't connect, the stock service comes back.
    Invoke-Pi "systemctl daemon-reload && systemctl disable --now $StockUnits 2>/dev/null; systemctl enable $Unit >/dev/null 2>&1 && systemctl restart $Unit"
    $deadline = (Get-Date).AddSeconds(60)
    do {
        Start-Sleep -Seconds 3
        $count = [int](& ssh @SshOptions $PiLogin "journalctl -u $Unit --since '-1min' --no-pager -o cat | grep -c 'Registered tunnel connection' || true")
    } while ($count -lt 1 -and (Get-Date) -lt $deadline)
    if ($count -lt 1) {
        Invoke-Pi "journalctl -u $Unit -n 20 --no-pager -o cat"
        Invoke-Pi "systemctl disable --now $Unit; if [ -s $StockToken ]; then systemctl enable --now cloudflared.service; fi"
        throw 'The tunnel did not connect within 60 s (its last log lines are above). The stock service is back if it was there.'
    }
    Invoke-Pi "rm -f $StockToken; cd /etc/systemd/system && rm -f $StockUnits; systemctl daemon-reload"
    Write-Host "Connected: $count connection(s) to Cloudflare from the hardened service." -ForegroundColor Green
    Start-Sleep -Seconds 3
    Show-Routes
}

function Remove-Tunnel {
    Invoke-Pi "systemctl disable --now $Unit 2>/dev/null || true; rm -f /etc/systemd/system/$Unit.service $TokenPath; systemctl daemon-reload"
    Write-Host 'Tunnel stopped and its token deleted from the Pi. Delete the tunnel in the Cloudflare dashboard too, or its token stays valid there.' -ForegroundColor Yellow
}

if ($Install) { Install-Tunnel }
elseif ($Remove) { Remove-Tunnel }
else { Show-Status }
