# Run in a child PowerShell process; this stack never mounts a persistent database.
param([switch]$TunnelOrigin)
$ErrorActionPreference = 'Stop'
$env:NODE_PATH = Join-Path $PSScriptRoot '.tools/web-qa/node_modules'
if (!$TunnelOrigin -and !(Test-Path "$env:NODE_PATH/playwright")) { throw 'Install Playwright as described in README.md first.' }
$env:WEB_ORIGIN = 'https://localhost:18443'
$env:WEB_SITE = 'https://localhost'
$env:WEB_DB_PASSWORD = [guid]::NewGuid().ToString('N')
$env:WEB_ROOT_PASSWORD = [guid]::NewGuid().ToString('N')
$env:WEB_ACCESS_KEY = [guid]::NewGuid().ToString('N')
$env:WEB_ACCESS_HASH = $env:WEB_ACCESS_KEY | docker run --rm -i caddy:2-alpine sh -c 'tr -dc 0-9a-f | caddy hash-password --bcrypt-cost 12'
if ($LASTEXITCODE) { throw 'Could not configure the temporary access gate.' }
$project = 'web-qa-' + [guid]::NewGuid().ToString('N').Substring(0, 10)
$compose = @('compose','-p',$project,'-f',"$PSScriptRoot/compose.web.yaml",'-f',"$PSScriptRoot/src/test/web/compose.qa.yaml")
if ($TunnelOrigin) {
    $env:WEB_ORIGIN = 'https://billing.example.invalid'
    $env:WEB_SITE = 'http://billing.example.invalid'
    $env:TUNNEL_TOKEN = 'qa-unused'
    $compose += @('-f', "$PSScriptRoot/compose.tunnel.yaml")
    $config = docker @compose config --format json | ConvertFrom-Json
    if ($LASTEXITCODE -or !$config.services.cloudflared -or !$config.services.app.mem_limit -or
        $config.services.proxy.ports -or $config.services.app.ports -or $config.services.db.ports -or
        $config.services.cloudflared.ports -or ($config.services.cloudflared.networks.PSObject.Properties.Name -join ',') -ne 'public') {
        throw 'Expected a private tunnel origin with no host ports.'
    }
}
try {
    if ($TunnelOrigin) {
        # Start only the origin. The probe takes the connector's place on the public network.
        docker @compose up --build -d --wait --wait-timeout 180 proxy
        if ($LASTEXITCODE) { throw 'Could not start the isolated origin.' }
        $probe = @'
set -eu
host='Host: billing.example.invalid'
auth="Authorization: Basic $(printf preview:%s "$WEB_ACCESS_KEY" | base64)"
wget -S -O /dev/null --header="$host" http://proxy:80/login 2>&1 | grep -q '401 Unauthorized'
test "$(wget -qO- --header="$host" --header="$auth" http://proxy:80/healthz)" = ok
wget -qO- --header="$host" --header="$auth" http://proxy:80/login | grep -q 'action="/login"'
'@
        $probe | docker run --rm -i --network "${project}_public" -e WEB_ACCESS_KEY caddy:2-alpine sh -c 'tr -d ''\r'' | sh'
        if ($LASTEXITCODE) { throw 'Tunnel origin probe failed.' }
        Write-Output 'Private HTTP origin passed. No Cloudflare connection was opened.'
        return
    }
    docker @compose up --build -d --wait --wait-timeout 180
    if ($LASTEXITCODE) { throw 'Could not start the isolated HTTPS stack.' }
    node "$PSScriptRoot/src/test/web/browser.cjs"
    if ($LASTEXITCODE) { throw 'Browser verification failed.' }
} finally {
    docker @compose down --rmi local
}
