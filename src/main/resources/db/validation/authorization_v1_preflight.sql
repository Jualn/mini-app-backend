-- Read only; run against each explicitly identified target before V102.
SELECT DATABASE() AS database_name,@@server_uuid AS server_uuid,UTC_TIMESTAMP(6) AS evaluated_at;
SELECT MAX(installed_rank) AS latest_rank,MAX(version+0) AS latest_version FROM flyway_schema_history WHERE success=1;
SELECT a.id,a.user_id,a.role_code,a.namespace,a.granted_at,a.expires_at,a.revoked_at,a.version,
 s.id AS scope_id,s.duty_code,s.root_assignment_id,s.authority_id,s.selection,s.member_bindings,s.change_id,
 CASE WHEN a.revoked_at IS NOT NULL THEN 'REVOKED_HISTORY'
 WHEN a.expires_at<=UTC_TIMESTAMP(6) THEN 'EXPIRED_HISTORY'
 WHEN a.role_code='ROOT' THEN 'ROOT_RETAIN'
 WHEN s.id IS NULL THEN 'STANDALONE_HISTORY_ONLY'
 WHEN s.revoked_at IS NOT NULL THEN 'REVOKED_SCOPE_HISTORY'
 WHEN r.readiness<>'READY' OR EXISTS(SELECT 1 FROM rbac_role_permission m JOIN rbac_permission_definition p ON p.code=m.permission_code WHERE m.role_code=r.code AND p.readiness<>'READY') THEN 'VERIFY_ORIGINAL_APPROVAL_BEFORE_RESTORATION'
 ELSE 'CURRENT_DUTY_VERIFY_SOURCE' END AS migration_class
FROM rbac_user_role_assignment a JOIN rbac_role r ON r.code=a.role_code LEFT JOIN person_business_scope s ON s.assignment_id=a.id ORDER BY a.user_id,a.id;
SELECT id,grantee_user_id,mode,domain,actions,target_type,target_id,valid_from,valid_until,revoked_at,source,authority_grant_id FROM person_scope_grant ORDER BY grantee_user_id,id;
SELECT id,grantee_user_id,root_assignment_id,ceilings,recipient_rule,granted_at,expires_at,revoked_at FROM rbac_delegation_authority ORDER BY grantee_user_id,id;
