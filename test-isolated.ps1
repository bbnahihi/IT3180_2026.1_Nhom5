# Run in a child PowerShell process. All test data lives in a new, disposable MySQL instance.
param([string]$Tests = '')
$ErrorActionPreference = 'Stop'
if (Test-Path "$PSScriptRoot/.tools/jdk25/jdk-25.0.5+8/bin/java.exe") {
    $env:JAVA_HOME = (Resolve-Path "$PSScriptRoot/.tools/jdk25/jdk-25.0.5+8").Path
}
$env:MYSQL_ROOT_PASSWORD = [guid]::NewGuid().ToString('N')
$env:MYSQL_PWD = $env:MYSQL_ROOT_PASSWORD
$instance = docker run --detach --rm --tmpfs /var/lib/mysql:rw --publish 127.0.0.1::3306 --env MYSQL_ROOT_PASSWORD --env MYSQL_ROOT_HOST=% mysql:8.4
if ($LASTEXITCODE -ne 0 -or $instance -notmatch '^[0-9a-f]{64}$') { throw 'Could not start temporary MySQL.' }
try {
    $endpoint = docker port $instance 3306/tcp
    if ($endpoint -notmatch '^127\.0\.0\.1:\d+$') { throw 'Expected a local-only test database.' }
    $deadline = (Get-Date).AddMinutes(2)
    do {
        docker exec -e MYSQL_PWD $instance mysqladmin --protocol=tcp --silent ping 2>$null | Out-Null
        if ($LASTEXITCODE -eq 0) { break }
        if ((Get-Date) -gt $deadline) { throw 'Temporary MySQL did not start.' }
        Start-Sleep -Milliseconds 500
    } while ($true)
    docker exec -e MYSQL_PWD $instance mysql -e 'CREATE DATABASE bluemoon; CREATE DATABASE close_qa; CREATE DATABASE notices_qa; CREATE DATABASE paging_qa; CREATE DATABASE billing_qa; CREATE DATABASE corrections_qa; CREATE DATABASE bluemoon_residence_qa; CREATE DATABASE household_qa; CREATE DATABASE community_qa; CREATE DATABASE facilities_qa; CREATE DATABASE webfinance_qa; CREATE DATABASE records_qa; CREATE DATABASE latefees_qa; CREATE DATABASE billingweb_qa; CREATE DATABASE autolate_qa; CREATE DATABASE scenario_qa; CREATE DATABASE race_qa;'
    if ($LASTEXITCODE) { throw 'Failed to initialize test schemas.' }
    foreach ($file in @('src/main/resources/db/schema.sql','src/main/resources/db/household.sql','database/demo-data.sql')) {
        docker cp "$PSScriptRoot/$file" "${instance}:/tmp/fixture.sql"
        if ($LASTEXITCODE) { throw 'Failed to copy SQL fixture.' }
        docker exec -e MYSQL_PWD $instance sh -c 'mysql --default-character-set=utf8mb4 bluemoon < /tmp/fixture.sql'
        if ($LASTEXITCODE) { throw 'Failed to load test fixture.' }
    }
    $env:BLUEMOON_IT_DB_USER = $env:BLUEMOON_RESIDENCE_TEST_DB_USER = 'root'
    $env:BLUEMOON_IT_DB_PASSWORD = $env:BLUEMOON_RESIDENCE_TEST_DB_PASSWORD = $env:MYSQL_ROOT_PASSWORD
    $env:BLUEMOON_IT_EXISTING_DB = 'true'
    $env:BLUEMOON_IT_DB_LEGACY = 'false'
    $env:BLUEMOON_IT_DB_URL = "jdbc:mysql://$endpoint/bluemoon?connectionTimeZone=Asia/Ho_Chi_Minh"
    $env:BLUEMOON_IT_PAGING_DB_URL = "jdbc:mysql://$endpoint/paging_qa"
    $env:BLUEMOON_IT_NOTICES_DB_URL = "jdbc:mysql://$endpoint/notices_qa"
    $env:BLUEMOON_IT_CLOSE_DB_URL = "jdbc:mysql://$endpoint/close_qa"
    $env:BLUEMOON_IT_BANK_VARIANCE_DB_URL = $env:BLUEMOON_IT_DB_URL
    $env:BLUEMOON_IT_BILLING_DB_URL = "jdbc:mysql://$endpoint/billing_qa"
    $env:BLUEMOON_IT_CORRECTIONS_DB_URL = "jdbc:mysql://$endpoint/corrections_qa"
    $env:BLUEMOON_RESIDENCE_TEST_DB_URL = "jdbc:mysql://$endpoint/bluemoon_residence_qa"
    foreach ($module in 'household','community','facilities','webfinance','records','latefees','billingweb','autolate','scenario','race') {
        [Environment]::SetEnvironmentVariable("BLUEMOON_IT_$($module.ToUpperInvariant())_DB_URL", "jdbc:mysql://$endpoint/${module}_qa")
    }
    $env:BLUEMOON_PROFILE = 'demo'
    $env:BLUEMOON_BANK_BIN = '000000'
    $env:BLUEMOON_BANK_ACCOUNT = '0000000001'
    $env:BLUEMOON_BANK_HOLDER = 'QA HOLDER'
    $env:BLUEMOON_BANK_NAME = 'QA BANK'
    $env:BLUEMOON_DB_URL = $env:BLUEMOON_IT_DB_URL
    $env:BLUEMOON_DB_USER = $env:BLUEMOON_IT_DB_USER
    $env:BLUEMOON_DB_PASSWORD = $env:BLUEMOON_IT_DB_PASSWORD
    $env:BLUEMOON_DESKTOP_DEMO_OTP = 'true'
    $env:BLUEMOON_ISOLATED_UI = 'true'
    $options = @('-f', "$PSScriptRoot/pom.xml", 'test')
    if ($Tests) { $options += "-Dtest=$Tests" }
    & "$PSScriptRoot/mvnw.cmd" @options
    if ($LASTEXITCODE) { throw 'Verification failed.' }
} finally {
    docker stop --time 5 $instance | Out-Null
}
