[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidateSet('AdminAudit','Async','AdminQr')][string]$Suite,
    [string]$TestSelector,
    [string]$JavaHome=$env:JAVA_HOME,
    [switch]$KeepFailedResources
)
$ErrorActionPreference='Stop'
$repo=Split-Path $PSScriptRoot -Parent
$sessionEntry=[IO.Path]::GetFullPath((Join-Path $repo '../Operations/scripts/local/test-session.ps1'))
if (-not (Test-Path -LiteralPath $sessionEntry)) {throw 'The project Operations test session entry is required.'}
$classes=@{AdminAudit=@('AdminBusinessContractDatabaseTest');Async=@('AsyncInfrastructureIntegrationTest','PendingDeltaRedisTest');AdminQr=@('AdminQrLoginRedisTest')}
$allowedClasses=$classes[$Suite]
if (-not $TestSelector) {$TestSelector=$allowedClasses[0]}
if ($TestSelector -match '^([A-Za-z0-9]+)(#[A-Za-z0-9_*]+)?$' -and $Matches[1] -in $allowedClasses) {
    $selectedClass=$Matches[1]
} else {throw 'Selector must stay within the selected managed suite.'}
# PendingDelta uses Lua and counter/set operations, outside the shared TEST Stream ACL.
$pendingDelta=$selectedClass -eq 'PendingDeltaRedisTest'
$backendSuite=$Suite
$resourceSuite=if ($pendingDelta) {'AdminQr'} else {$backendSuite}
& $sessionEntry -Suite $resourceSuite -KeepFailedResources:$KeepFailedResources -Run {
        param($resource)
        $properties=@{'jualn.project.test'='true'}
        if ($pendingDelta) {
            if ($resource.Environment -notmatch '^special-test-[a-f0-9]{16}$' -or $resource.MySqlPort -ne 0) {
                throw 'Pending delta verification requires an exclusive Redis-only Special session.'
            }
            $properties['redis.it']='true'
        } elseif ($backendSuite -eq 'Async') {
            $properties['async.it']='true';$properties['mysql.it']='true';$properties['redis.it']='true'
        }
        if ($backendSuite -eq 'AdminQr') {$properties['admin.qr.test.port']=[string]$resource.RedisPort}
        $log=Join-Path (Split-Path $env:JUALN_TEST_RESOURCE_FILE -Parent) 'maven.log'
        $started=Get-Date
        $testFailure=$null
        try {
            & {
                Write-Output "Backend suite: $backendSuite; selector: $TestSelector; Operations profile: $resourceSuite; environment: $($resource.Environment)"
                & (Join-Path $repo 'tools/validate-event-information.ps1') -JavaHome $JavaHome -TestNames @($selectedClass) `
                    -TestSelector $TestSelector -SystemProperties $properties
            } 2>&1 | Tee-Object -FilePath $log
        } catch {$testFailure=$_}
        $report=@(Get-ChildItem (Join-Path $repo 'target/event-validation/surefire-reports') -Filter "TEST-*.$selectedClass.xml" -ErrorAction SilentlyContinue |
            Where-Object {$_.LastWriteTime -ge $started})
        foreach ($item in $report) {Copy-Item -LiteralPath $item.FullName -Destination (Split-Path $log -Parent)}
        if ($testFailure) {throw $testFailure}
        if (@($report).Count -ne 1) {throw 'Expected one current suite report.'}
        [xml]$xml=[IO.File]::ReadAllText($report[0].FullName)
        if ([int]$xml.testsuite.tests -lt 1 -or [int]$xml.testsuite.skipped -gt 0 -or [int]$xml.testsuite.failures -gt 0 -or [int]$xml.testsuite.errors -gt 0) {
            throw 'Managed suite did not complete all selected tests successfully.'
        }
        Write-Host "Executed $($xml.testsuite.tests) tests; report archived with this session."
}
