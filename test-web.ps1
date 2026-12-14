# Run in a child PowerShell process; this stack never mounts a persistent database.
$ErrorActionPreference = 'Stop'
$env:NODE_PATH = Join-Path $PSScriptRoot '.tools/web-qa/node_modules'
if (!(Test-Path "$env:NODE_PATH/playwright")) { throw 'Install Playwright as described in README.md first.' }
$env:WEB_ORIGIN = 'https://localhost:18443'
$env:WEB_SITE = 'https://localhost'
$env:BLUEMOON_BANK_BIN = '000000'
$env:BLUEMOON_BANK_ACCOUNT = '0000000001'
$env:BLUEMOON_BANK_HOLDER = 'QA HOLDER'
$env:BLUEMOON_BANK_NAME = 'QA BANK'
$env:WEB_DB_PASSWORD = [guid]::NewGuid().ToString('N')
$env:WEB_ROOT_PASSWORD = [guid]::NewGuid().ToString('N')
$env:WEB_ACCESS_KEY = [guid]::NewGuid().ToString('N')
$env:WEB_ACCESS_HASH = $env:WEB_ACCESS_KEY | docker run --rm -i caddy:2-alpine sh -c 'tr -dc 0-9a-f | caddy hash-password --bcrypt-cost 12'
if ($LASTEXITCODE) { throw 'Could not configure the temporary access gate.' }
$project = 'web-qa-' + [guid]::NewGuid().ToString('N').Substring(0, 10)
$compose = @('compose','-p',$project,'-f',"$PSScriptRoot/compose.web.yaml",'-f',"$PSScriptRoot/src/test/web/compose.qa.yaml")
try {
    docker @compose up --build -d --wait --wait-timeout 180
    if ($LASTEXITCODE) { throw 'Could not start the isolated HTTPS stack.' }
    node "$PSScriptRoot/src/test/web/browser.cjs"
    if ($LASTEXITCODE) { throw 'Browser verification failed.' }
} finally {
    docker @compose down --rmi local
}
