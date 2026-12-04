[CmdletBinding(DefaultParameterSetName = 'PartyWeb')]
param(
    [Parameter(Mandatory)][guid]$PersonId,
    [Parameter(Mandatory, ParameterSetName = 'BindingOnly')][switch]$BindingOnly,
    [Parameter(Mandatory, ParameterSetName = 'MentorWeb')][switch]$MentorWeb,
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
$purpose = 'PARTY_WEB'
$user = 'NULL'
$binding = ''
if ($BindingOnly -or $MentorWeb) {
    $purpose = 'BIND_ONLY'
    $user = 'b.user_id'
    $binding = @'
JOIN person_account_binding b ON b.person_id=p.id AND b.status='ACTIVE' AND b.ended_at IS NULL
    AND b.verification_method IN ('ADMIN_MANUAL','ROSTER_EXACT_MATCH')
    AND b.source_reference IS NOT NULL AND TRIM(b.source_reference)<>''
'@
}
if ($MentorWeb) {
    $purpose = 'MENTOR_WEB'
    $binding += "`nJOIN mentor_profile m ON m.person_id=p.id AND b.verification_method='ADMIN_MANUAL'"
}
$sql = @"
INSERT INTO mobile_web_invitation(person_id,code_hash,expires_at,purpose,user_id)
SELECT p.id,'$digest',UTC_TIMESTAMP(6)+INTERVAL $ValidityDays DAY,'$purpose',$user
FROM person_profile p
$binding
WHERE p.id='$person' AND p.status='ACTIVE'
ON DUPLICATE KEY UPDATE
  code_hash=IF(person_id='$person' AND completed_at IS NULL AND purpose='$purpose',VALUES(code_hash),code_hash),
  expires_at=IF(person_id='$person' AND completed_at IS NULL AND code_hash='$digest',VALUES(expires_at),expires_at),
  revoked_at=IF(person_id='$person' AND completed_at IS NULL AND code_hash='$digest',NULL,revoked_at),
  user_id=IF(person_id='$person' AND completed_at IS NULL AND code_hash='$digest' AND purpose<>'PARTY_WEB',VALUES(user_id),user_id);
SELECT COUNT(*) FROM mobile_web_invitation WHERE person_id='$person' AND code_hash='$digest';
"@
$result = $sql | docker exec -i jualn-campus-local-mysql-1 sh -c 'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysql --batch --skip-column-names --user=root jualncampus'
if ($LASTEXITCODE -ne 0 -or $result -ne '1') { throw 'Invitation not issued. Verify the active Person, invitation purpose, migrations and existing binding state.' }
Write-Output $code
