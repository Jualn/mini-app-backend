[CmdletBinding()]
param(
    [ValidateSet('Start','Stop','Status','Logs','Migrate','Info','Validate','Baseline','Prepare','Health')][string]$Action='Start',
    [ValidateSet('All','MySQL','Redis','Flyway','Gateway')][string]$Service='All',
    [ValidateSet('Dev','Test','Special')][string]$Environment='Dev',
    [string]$Instance,
    [ValidatePattern('^[0-9]+$')][string]$BaselineVersion
)
$ErrorActionPreference='Stop'
$entry=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../../operations/scripts/local/environment.ps1'))
if (-not (Test-Path -LiteralPath $entry)) { throw 'The sibling Operations checkout is required for project infrastructure.' }
$parameters=@{Environment=$Environment;Action=$Action;Service=$Service}
if ($Instance) { $parameters.Instance=$Instance }
if ($BaselineVersion) { $parameters.BaselineVersion=$BaselineVersion }
& $entry @parameters
