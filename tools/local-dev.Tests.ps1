# Isolated Git history and a recording Operations entry. No Docker or real environment.
$ErrorActionPreference = 'Stop'
$fixture = Join-Path ([IO.Path]::GetTempPath()) ("local-dev-" + [guid]::NewGuid())
$repo = Join-Path $fixture 'backend'
$db = 'src/main/resources/db/migration'
$entry = Join-Path $repo 'tools/local-dev.ps1'
function Assert-Route([string]$Expected, [hashtable]$Options) {
    $actual = & $entry @Options
    if ($actual -cne "$Expected|$repo") { throw "Unexpected route: $actual" }
}
function Assert-Rejected([scriptblock]$Command, [string]$Reason) {
    try { & $Command }
    catch {
        if ($_.Exception.Message -notlike "*$Reason*") { throw }
        return
    }
    throw "Expected rejection: $Reason"
}
function Invoke-FixtureGit {
    & git -c user.name=Fixture -c user.email=fixture@example.invalid -c commit.gpgsign=false @args
    if ($LASTEXITCODE -ne 0) { throw "Fixture Git failure: $args" }
}
$savedLocal = $env:LOCALAPPDATA
New-Item -ItemType Directory -Path $fixture | Out-Null
$env:LOCALAPPDATA = $fixture
try {
    foreach ($path in @('operations/scripts/local','JualnCampus/environments','backend/tools','backend/.github/scripts',"backend/$db")) {
        New-Item -ItemType Directory -Path (Join-Path $fixture $path) | Out-Null
    }
    Copy-Item "$PSScriptRoot/local-dev.ps1" $entry
    Copy-Item "$PSScriptRoot/../.github/scripts/check-migration-policy.sh" "$repo/.github/scripts/"
    @'
param($Environment,$Instance,$BackendRoot,$Action,$Service,$BackendEnvFile,$IdeaSession,$BackendArtifact)
if ($Action -eq 'Prepare') {
    New-Item -ItemType File -Path "$env:LOCALAPPDATA/JualnCampus/environments/special-$Instance.env" | Out-Null
}
if ($Action -eq 'Idea' -and $BackendArtifact -ne (Join-Path $BackendRoot 'target/classes')) { throw 'Wrong IDE build' }
if (!$BackendRoot) { $BackendRoot = $PWD.Path }
"$Environment|$Instance|$BackendRoot"
'@ | Set-Content "$fixture/operations/scripts/local/environment.ps1"
    Push-Location -LiteralPath $repo
    try {
        Invoke-FixtureGit init -q -b main
        'SELECT 1;' | Set-Content "$db/V1__initial.sql"
        'SELECT 3;' | Set-Content "$db/V3__shared.sql"
        Invoke-FixtureGit add $db tools .github
        Invoke-FixtureGit commit -qm baseline
        Invoke-FixtureGit update-ref refs/remotes/origin/main HEAD
        Assert-Route 'Special|main-dev' @{Action='Preflight'}
        Invoke-FixtureGit switch -qc codex/service-hours-points
        Assert-Route 'Dev|' @{Action='Run'}
        Invoke-FixtureGit switch -qc codex/feature
        Assert-Route 'Special|main-dev' @{Action='Info'}
        Assert-Rejected { & $entry -Action Stop } 'shared services'
        Assert-Rejected { & $entry -Action Migrate } 'explicitly'
        Assert-Route 'Special|feature' @{Action='Migrate';Environment='Special';Instance='feature'}
        'SELECT 4;' | Set-Content "$db/V4__feature.sql"
        Assert-Rejected { & $entry -Action Preflight } 'No dedicated environment'
        $bound = & $entry -Action Prepare
        if ($bound -notmatch '^Special\|(branch-[a-f0-9]{20})\|') { throw "Invalid dedicated route: $bound" }
        $name = $Matches[1]
        Assert-Route "Special|$name" @{Action='Status'}
        Assert-Rejected { & $entry -Action Run } 'Missing isolated application configuration'
        Set-Content "$fixture/JualnCampus/environments/special-$name-backend.env" 'ENVIRONMENT_KIND=test'
        Assert-Route "Special|$name" @{Action='Idea';IdeaSession=[guid]::NewGuid()}
        Invoke-FixtureGit switch -q main
        Assert-Route 'Special|main-dev' @{Action='Status'}
        Invoke-FixtureGit switch -q codex/feature
        Assert-Route "Special|$name" @{Action='Preflight'}
        $linked = Join-Path $fixture 'outside/linked tree'
        Invoke-FixtureGit worktree add --quiet --detach $linked HEAD
        $other = & "$linked/tools/local-dev.ps1" -Action Prepare
        if (!$other.EndsWith("|$linked") -or $other.Contains($name)) { throw "Worktree isolation failed: $other" }
        if ((& "$linked/tools/local-dev.ps1" -Action Preflight) -ne $other) { throw 'Detached worktree lost its environment' }
        Invoke-FixtureGit switch -q main
        Invoke-FixtureGit -C $linked switch -q codex/feature
        if ((& "$linked/tools/local-dev.ps1" -Action Preflight) -ne "Special|$name|$linked") { throw 'Branch lost its binding in linked worktree' }

        & $entry -Action Compare
        'SELECT 2;' | Set-Content "$db/V2__late.sql"
        Assert-Rejected { & $entry -Action Compare 2>$null } 'comparison failed'
        Remove-Item -LiteralPath "$db/V2__late.sql"
        'SELECT 0;' | Set-Content "$db/V3__shared.sql"
        Assert-Rejected { & $entry -Action Compare 2>$null } 'comparison failed'
        Rename-Item -LiteralPath "$db/V3__shared.sql" -NewName V3__conflict.sql
        Assert-Rejected { & $entry -Action Compare 2>$null } 'comparison failed'
        Write-Host 'Local routing and migration policy PASS'
    } finally { Pop-Location }
} finally {
    $env:LOCALAPPDATA = $savedLocal
    if ((Resolve-Path -LiteralPath $fixture).Path -eq $fixture) {
        Remove-Item -LiteralPath $fixture -Recurse -Force
    }
}
