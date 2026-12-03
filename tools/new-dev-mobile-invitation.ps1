[CmdletBinding()]
param(
    [Parameter(Mandatory)][guid]$PersonId,
    [ValidateRange(1, 90)][int]$ValidityDays = 30
)

$ErrorActionPreference = 'Stop'
$person = $PersonId.ToString()
if ($PersonId -eq [guid]::Empty) { throw 'PersonId is required' }

$bytes = [byte[]]::new(24)
$random = [Security.Cryptography.RandomNumberGenerator]::Create()
try { $random.GetBytes($bytes) } finally { $random.Dispose() }
$code = [Convert]::ToBase64String($bytes).Replace('+', '-').Replace('/', '_')
$sha = [Security.Cryptography.SHA256]::Create()
try { $digest = ($sha.ComputeHash([Text.Encoding]::UTF8.GetBytes($code)) | ForEach-Object { $_.ToString('x2') }) -join '' }
finally { $sha.Dispose() }

# This helper targets the existing local DEV MySQL container exclusively.
$sql = @"
INSERT INTO mobile_web_invitation(person_id,code_hash,expires_at)
SELECT id,'$digest',UTC_TIMESTAMP(6)+INTERVAL $ValidityDays DAY
FROM person_profile WHERE id='$person' AND status='ACTIVE'
ON DUPLICATE KEY UPDATE
  code_hash=IF(completed_at IS NULL,VALUES(code_hash),code_hash),
  expires_at=IF(completed_at IS NULL,VALUES(expires_at),expires_at);
SELECT COUNT(*) FROM mobile_web_invitation WHERE person_id='$person' AND code_hash='$digest';
"@
$result = $sql | docker exec -i jualn-campus-local-mysql-1 sh -c 'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysql --batch --skip-column-names --user=root jualncampus'
if ($LASTEXITCODE -ne 0 -or $result -ne '1') { throw 'Invitation not issued. Verify the active Person, V103 migration and existing binding state.' }
Write-Output $code
