param(
    [string]$Domain = '',
    [switch]$Tunnel,
    [switch]$SkipBuild,
    [switch]$NamedTunnel
)
$ErrorActionPreference = 'Stop'
if ($Domain -and ($Domain.Length -gt 253 -or $Domain -notmatch '^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$')) {
    throw 'Supply only a DNS hostname, without scheme, path or port.'
}
if ($NamedTunnel) {
    if ($Tunnel) { throw 'Choose either -NamedTunnel (Docker) or -Tunnel (host).' }
    if (!$Domain -or $Domain -like '*.trycloudflare.com') { throw 'Supply a fixed DNS hostname with -Domain.' }
    if ([string]::IsNullOrWhiteSpace($env:TUNNEL_TOKEN)) { throw 'Set TUNNEL_TOKEN in the current environment first.' }
}
if ($Tunnel -and !$Domain) { throw 'Supply the public Cloudflare hostname with -Domain.' }
if ($Domain -like '*.trycloudflare.com' -and !$Tunnel) { throw 'Quick Tunnel requires -Tunnel.' }
if ($Tunnel -and $env:TUNNEL_TOKEN) { Get-Command cloudflared -ErrorAction Stop | Out-Null }
$private = Join-Path $PSScriptRoot '.tools/web'
$envFile = Join-Path $private '.env'
$keyFile = Join-Path $private 'access.txt'
if (!(Test-Path $private)) { New-Item -ItemType Directory -Path $private | Out-Null }
if (!(Test-Path $envFile)) {
    if (Test-Path $keyFile) { throw 'Existing access file without web environment. Restore the matching .env.' }
    $key = [guid]::NewGuid().ToString('N')
    $hash = $key | docker run --rm -i caddy:2-alpine sh -c 'tr -dc 0-9a-f | caddy hash-password --bcrypt-cost 12'
    if ($LASTEXITCODE -or $hash -notmatch '^\$2[aby]\$12\$[./A-Za-z0-9]{53}$') { throw 'Caddy password hashing failed.' }
    $settings = @(
        "WEB_DB_PASSWORD=$([guid]::NewGuid().ToString('N'))"
        "WEB_ROOT_PASSWORD=$([guid]::NewGuid().ToString('N'))"
        "WEB_ACCESS_HASH='$hash'"
    )
    [IO.File]::WriteAllLines($envFile, [string[]]$settings)
    [IO.File]::WriteAllText($keyFile, $key)
}
$env:WEB_ORIGIN = 'https://localhost:8443'
$env:WEB_SITE = 'https://localhost'
$env:WEB_HTTP_LISTEN = '127.0.0.1:18091'
$env:WEB_HTTPS_LISTEN = '127.0.0.1:8443'
if ($Domain) {
    $env:WEB_ORIGIN = "https://$Domain"
    if ($Tunnel -or $NamedTunnel) {
        # Cloudflare terminates TLS. Caddy must still match the public Host.
        $env:WEB_SITE = "http://$Domain"
    } else {
        $env:WEB_SITE = $env:WEB_ORIGIN
        $env:WEB_HTTP_LISTEN = '0.0.0.0:80'
        $env:WEB_HTTPS_LISTEN = '0.0.0.0:443'
    }
}
$compose = @('compose', '--env-file', $envFile, '-f', (Join-Path $PSScriptRoot 'compose.web.yaml'))
if ($NamedTunnel) { $compose += @('-f', (Join-Path $PSScriptRoot 'compose.tunnel.yaml')) }
$options = @('up', '-d', '--wait', '--wait-timeout', '180')
if (!$SkipBuild) { $options += '--build' }
docker @compose @options
if ($LASTEXITCODE) { throw 'Web deployment failed. Check Docker Compose logs.' }
Write-Output "Web address: $env:WEB_ORIGIN"
Write-Output "Access gate: preview (password in $keyFile). Use only synthetic data with demo OTP."
if ($NamedTunnel) {
    Write-Output 'Docker tunnel origin: http://proxy:80. Preserve Host and verify connector health in Cloudflare.'
}
if ($Tunnel) {
    Write-Output 'Cloudflare Tunnel origin: http://127.0.0.1:18091 (preserve the public Host header).'
    if ($env:TUNNEL_TOKEN) {
        cloudflared tunnel --no-autoupdate run
        if ($LASTEXITCODE) { throw 'Cloudflare Tunnel exited with an error.' }
    }
}
