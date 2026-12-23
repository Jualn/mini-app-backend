[CmdletBinding()]
param(
    [ValidateSet('Start','Compare','Target','Idea','Run','Stop','Status','Logs','Migrate','Info','Validate','Preflight','Baseline','Prepare','Health')][string]$Action='Start',
    [ValidateSet('All','MySQL','Redis','Flyway','Gateway')][string]$Service='All',
    [ValidateSet('Dev','Test','Special')][string]$Environment='Dev',
    [string]$Instance,
    [ValidatePattern('^[0-9]+$')][string]$BaselineVersion,
    [string]$BackendArtifact,
    [string]$BackendEnvFile,
    [guid]$IdeaSession
)
$ErrorActionPreference='Stop'
$backendRoot=Split-Path -Parent $PSScriptRoot
if ($Action -eq 'Compare') {
    $bash = if ($env:OS -eq 'Windows_NT') {
        Join-Path (Split-Path -Parent (Split-Path -Parent (Get-Command git.exe).Source)) 'bin/bash.exe'
    } else { (Get-Command bash).Source }
    Push-Location -LiteralPath $backendRoot
    try {
        & $bash .github/scripts/check-migration-policy.sh refs/remotes/origin/main local
        if ($LASTEXITCODE -ne 0) { throw 'Migration comparison failed. No database changes were made.' }
    } finally { Pop-Location }
    return
}
# Resolve the trusted Operations checkout from the primary clone, even in a linked worktree.
$common = git -C $backendRoot rev-parse --path-format=absolute --git-common-dir
if ($LASTEXITCODE -ne 0 -or !$common) { throw 'Cannot locate the Backend Git checkout.' }
$primary = Split-Path -Parent $common
$entry = Join-Path (Split-Path -Parent $primary) 'operations/scripts/local/environment.ps1'
if (-not (Test-Path -LiteralPath $entry -PathType Leaf)) { throw 'The primary Backend checkout needs its sibling Operations repository.' }
$branch = git -C $backendRoot branch --show-current
if ($LASTEXITCODE -ne 0) { throw 'Cannot determine the Backend branch.' }
$sourceActions = @('Run','Idea','Preflight','Info','Validate','Migrate','Prepare','Baseline')
function Test-MainCompatible {
    $paths = @('src/main/resources/db/migration','src/main/resources/rbac')
    git -C $backendRoot rev-parse --verify --quiet refs/heads/main | Out-Null
    if ($LASTEXITCODE -ne 0) { return $false }
    git -C $backendRoot merge-base --is-ancestor refs/heads/main HEAD
    if ($LASTEXITCODE -ne 0) { return $false }
    git -C $backendRoot diff --quiet refs/heads/main -- @paths
    if ($LASTEXITCODE -ne 0) { return $false }
    $extra = git -C $backendRoot ls-files --others --exclude-standard -- @paths
    return $LASTEXITCODE -eq 0 -and !$extra
}

$selection = 'explicit'
if (-not $PSBoundParameters.ContainsKey('Environment')) {
    if ($Instance) { throw 'Specify -Environment Special when selecting an instance explicitly.' }
    if ($branch -ceq 'main') {
        $Environment='Special'; $Instance='main-dev'; $selection='main'
    } elseif ($branch -ceq 'codex/service-hours-points') {
        $Environment='Dev'; $selection='points'
    } else {
        # Stable across checkouts of the same branch; detached Codex trees own separate targets.
        $owner = if ($branch) { "branch/$branch" } else { "worktree/$backendRoot" }
        $sha = [Security.Cryptography.SHA256]::Create()
        try { $hash = $sha.ComputeHash([Text.Encoding]::UTF8.GetBytes("$common/$owner")) }
        finally { $sha.Dispose() }
        $Instance = 'branch-' + [BitConverter]::ToString($hash,0,10).Replace('-','').ToLowerInvariant()
        $Environment='Special'
        $selection='dedicated'
        $identityFile = Join-Path $env:LOCALAPPDATA "JualnCampus/environments/special-$Instance.env"
        if (-not (Test-Path -LiteralPath $identityFile -PathType Leaf)) {
            $selection='uninitialized'
            if ($branch -and $Action -notin @('Prepare','Baseline','Migrate') -and (Test-MainCompatible)) {
                $Instance='main-dev'; $selection='compatible'
            }
            if ($selection -eq 'uninitialized' -and $Action -notin @('Prepare','Start','Target','Status')) {
                throw "No dedicated environment for $owner. Run -Action Prepare to create and migrate $Instance, or select an environment explicitly."
            }
            if ($selection -eq 'compatible' -and $Action -eq 'Stop') {
                throw 'Select -Environment Special -Instance main-dev explicitly to stop shared services.'
            }
        }
    }
}
$label = if ($branch) { $branch } else { 'detached' }
Write-Host "Local Backend: $label [$selection] $Action -> $Environment $Instance"
if ($Action -eq 'Target' -or ($Action -eq 'Status' -and $selection -eq 'uninitialized')) {
    if ($selection -eq 'uninitialized') { Write-Host 'Use Start for infrastructure only, or Prepare for infrastructure and migrations.' }
    return
}
if ($Action -in @('Run','Idea') -and !$BackendEnvFile) {
    if ($Environment -eq 'Dev' -or $Instance -eq 'main-dev') {
        $BackendEnvFile = Join-Path $backendRoot '.env.dev'
        if (-not (Test-Path -LiteralPath $BackendEnvFile)) { $BackendEnvFile = Join-Path $primary '.env.dev' }
    } elseif ($Environment -eq 'Special') {
        $BackendEnvFile = Join-Path $env:LOCALAPPDATA "JualnCampus/environments/special-$Instance-backend.env"
        if (-not (Test-Path -LiteralPath $BackendEnvFile -PathType Leaf)) {
            throw "Missing isolated application configuration: $BackendEnvFile. Use ENVIRONMENT_KIND=test and non-production integrations."
        }
    }
}
if ($Action -eq 'Idea') {
    if (!$IdeaSession) { throw 'Use the MiniAppApplication - branch IDEA configuration.' }
    $BackendArtifact = Join-Path $backendRoot 'target/classes'
}
$parameters=@{Environment=$Environment;Action=$Action;Service=$Service}
if ($Instance) { $parameters.Instance=$Instance }
if ($BaselineVersion) { $parameters.BaselineVersion=$BaselineVersion }
if ($BackendArtifact) { $parameters.BackendArtifact=$BackendArtifact }
if ($BackendEnvFile) { $parameters.BackendEnvFile=$BackendEnvFile }
if ($Action -eq 'Idea') { $parameters.IdeaSession=$IdeaSession }
if ($Action -in $sourceActions) { $parameters.BackendRoot=$backendRoot }
& $entry @parameters
