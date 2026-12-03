-- Formal Authorization V1. No ROOT initialization, personnel grants or environment publication.
-- Run the matching read-only preflight first; preserve its instance identity and classification evidence.
CREATE TEMPORARY TABLE authorization_v102_guard
(
    issue VARCHAR(96) NOT NULL,
    valid BOOLEAN     NOT NULL,
    CONSTRAINT ck_authorization_v102_guard CHECK (valid = TRUE)
);
INSERT INTO authorization_v102_guard
SELECT 'AUTHORITY_COVERAGE_OR_SOURCE',
       NOT EXISTS(SELECT 1
                  FROM user_profile u
                           LEFT JOIN rbac_authorization_authority a ON a.user_id = u.id
                  WHERE a.user_id IS NULL
                     OR a.source <> 'ASSIGNMENT'
                     OR a.version NOT REGEXP '[^[:space:]]');
INSERT INTO authorization_v102_guard
SELECT 'ROOT_FACT',
       (NOT EXISTS(SELECT 1 FROM user_profile) OR
        ((SELECT COUNT(*) FROM rbac_user_role_assignment WHERE role_code = 'ROOT' AND revoked_at IS NULL) = 1 AND
         EXISTS(SELECT 1
                FROM rbac_user_role_assignment a
                         JOIN user_profile u ON u.id = a.user_id
                WHERE a.role_code = 'ROOT'
                  AND a.revoked_at IS NULL
                  AND a.namespace = 'AUTHORIZATION'
                  AND a.scope_type = 'GLOBAL'
                  AND a.expires_at IS NULL
                  AND a.granted_at <= UTC_TIMESTAMP(6)
                  AND u.status = 1
                  AND u.deleted_at IS NULL)));
INSERT INTO authorization_v102_guard
SELECT 'LEGACY_PERSON_SCOPE_REQUIRES_CLASSIFICATION',
       NOT EXISTS(SELECT 1
                  FROM person_scope_grant
                  WHERE revoked_at IS NULL
                    AND valid_from <= UTC_TIMESTAMP(6)
                    AND (valid_until IS NULL OR valid_until > UTC_TIMESTAMP(6)));
CREATE TEMPORARY TABLE authorization_v102_duties
(
    code      VARCHAR(128) COLLATE utf8mb4_0900_bin PRIMARY KEY,
    role_code VARCHAR(64) COLLATE utf8mb4_0900_bin,
    namespace VARCHAR(32) COLLATE utf8mb4_0900_bin
);
INSERT INTO authorization_v102_duties
VALUES ('PARTY_ORG_PERSONNEL_MANAGE', 'PARTY_ORG_PERSONNEL_MANAGER_V1', 'ORGANIZATION'),
       ('HOME_BANNER_MANAGE', 'HOME_BANNER_MANAGER_V1', 'HOME'),
       ('PERSON_IDENTITY_MAINTAIN', 'PERSON_FACT_STEWARD_V1', 'IDENTITY'),
       ('ORG_MEMBER_MAINTAIN', 'PERSON_FACT_STEWARD_V1', 'ORGANIZATION'),
       ('POINTS_REVIEW', 'POINTS_REVIEWER', 'POINTS'),
       ('POINTS_PERSON_LEDGER', 'POINTS_READER_V1', 'POINTS'),
       ('POINTS_STATS_CURRENT', 'POINTS_READER_V1', 'POINTS'),
       ('POINTS_STATS_ACCEPTING', 'POINTS_READER_V1', 'POINTS'),
       ('LEARNING_MANAGE', 'LEARNING_MANAGER', 'LEARNING_TASK'),
       ('LEARNING_REVIEW', 'LEARNING_REVIEWER', 'LEARNING_TASK'),
       ('ARTICLE_EDIT', 'CONTENT_EDITOR', 'ARTICLE'),
       ('ARTICLE_PUBLISH', 'CONTENT_PUBLISHER', 'ARTICLE'),
       ('ARTICLE_CATEGORY_MAINTAIN', 'ARTICLE_CATEGORY_STEWARD_V1', 'ARTICLE'),
       ('POST_DICTIONARY_MAINTAIN', 'POST_DICTIONARY_STEWARD_V1', 'POST'),
       ('POST_MODERATE', 'POST_MODERATOR_V1', 'POST'),
       ('OFFICIAL_CONTENT_EDIT', 'CONTENT_EDITOR', 'OFFICIAL_CONTENT'),
       ('OFFICIAL_CONTENT_PUBLISH', 'CONTENT_PUBLISHER', 'OFFICIAL_CONTENT'),
       ('ACTIVITY_MANAGE', 'EVENT_OPERATOR', 'ACTIVITY'),
       ('PUBLIC_EVENT_MANAGE', 'EVENT_OPERATOR', 'PUBLIC_EVENT'),
       ('ACTIVITY_REGISTRATION_READ', 'REGISTRATION_READER', 'ACTIVITY'),
       ('ACTIVITY_REGISTRATION_EXPORT', 'REGISTRATION_EXPORTER', 'ACTIVITY'),
       ('PERSON_IDENTITY_READ', 'PERSON_FACT_READER_V1', 'IDENTITY'),
       ('ORG_MEMBER_READ', 'PERSON_FACT_READER_V1', 'ORGANIZATION'),
       ('PERSON_ORGANIZATION_READ', 'PERSON_FACT_READER_V1', 'ORGANIZATION'),
       ('USER_ACCOUNT_GOVERN', 'USER_GOVERNOR', 'USER'),
       ('REPORT_HANDLE', 'REPORT_HANDLER', 'REPORT'),
       ('NOTICE_MONITOR', 'NOTICE_MONITOR', 'NOTIFICATION'),
       ('SYSTEM_MONITOR', 'NOTICE_MONITOR', 'SYSTEM'),
       ('POST_SAFETY_REVIEW', 'CONTENT_REVIEWER', 'POST'),
       ('ACTIVITY_SAFETY_REVIEW', 'CONTENT_REVIEWER', 'ACTIVITY'),
       ('PUBLIC_EVENT_COMMENT_REVIEW', 'CONTENT_REVIEWER', 'PUBLIC_EVENT'),
       ('ACTIVITY_COMMENT_MODERATE', 'CONTENT_OPERATOR', 'ACTIVITY'),
       ('PUBLIC_EVENT_COMMENT_MODERATE', 'CONTENT_OPERATOR', 'PUBLIC_EVENT'),
       ('POINTS_ACCEPTANCE_MANAGE', 'POINTS_ACCEPTANCE_STEWARD_V1', 'POINTS'),
       ('POINTS_CORRECTION', 'POINTS_MANAGER', 'POINTS'),
       ('MENTOR_MANAGE', 'MENTOR_REGISTRAR', 'MENTOR'),
       ('ACTIVITY_REGISTRATION_DISPOSE', 'REGISTRATION_DISPOSER_V1', 'ACTIVITY'),
       ('MENTOR_READ', 'MENTOR_READER_V1', 'MENTOR'),
       ('MENTOR_CREATE', 'MENTOR_CREATOR_V1', 'MENTOR'),
       ('MENTOR_PROFILE_MAINTAIN', 'MENTOR_PROFILE_EDITOR_V1', 'MENTOR'),
       ('MENTOR_QUALIFICATION_MANAGE', 'MENTOR_QUALIFICATION_MANAGER_V1', 'MENTOR'),
       ('MENTOR_BINDING_MANAGE', 'MENTOR_BINDING_MANAGER_V1', 'MENTOR'),
       ('PARTY_PERSONNEL_READ', 'PARTY_PERSONNEL_READER_V1', 'ORGANIZATION'),
       ('PARTY_PERSONNEL_ADD', 'PARTY_PERSONNEL_ADDER_V1', 'ORGANIZATION'),
       ('PARTY_PERSONNEL_PROFILE_MAINTAIN', 'PARTY_PERSONNEL_PROFILE_EDITOR_V1', 'ORGANIZATION'),
       ('PARTY_PERSONNEL_REMOVE', 'PARTY_PERSONNEL_REMOVER_V1', 'ORGANIZATION'),
       ('PARTY_PERSONNEL_ROSTER_VERIFY', 'PARTY_PERSONNEL_ROSTER_VERIFIER_V1', 'ORGANIZATION'),
       ('PARTY_PERSONNEL_BINDING_MANAGE', 'PARTY_PERSONNEL_BINDING_MANAGER_V1', 'ORGANIZATION'),
       ('ACTIVITY_READ', 'ACTIVITY_READ_V1', 'ACTIVITY'),
       ('ACTIVITY_EDIT', 'ACTIVITY_EDIT_V1', 'ACTIVITY'),
       ('ACTIVITY_PUBLICATION_MANAGE', 'ACTIVITY_PUBLICATION_MANAGE_V1', 'ACTIVITY'),
       ('ACTIVITY_LIFECYCLE_MANAGE', 'ACTIVITY_LIFECYCLE_MANAGE_V1', 'ACTIVITY'),
       ('PUBLIC_EVENT_READ', 'PUBLIC_EVENT_READ_V1', 'PUBLIC_EVENT'),
       ('PUBLIC_EVENT_EDIT', 'PUBLIC_EVENT_EDIT_V1', 'PUBLIC_EVENT'),
       ('PUBLIC_EVENT_PUBLICATION_MANAGE', 'PUBLIC_EVENT_PUBLICATION_MANAGE_V1', 'PUBLIC_EVENT'),
       ('PUBLIC_EVENT_LIFECYCLE_MANAGE', 'PUBLIC_EVENT_LIFECYCLE_MANAGE_V1', 'PUBLIC_EVENT'),
       ('POST_READ', 'POST_READ_V1', 'POST'),
       ('POST_CURATE', 'POST_CURATE_V1', 'POST'),
       ('POST_DISPOSE', 'POST_DISPOSE_V1', 'POST'),
       ('POST_COMMENT_MODERATE', 'POST_COMMENT_MODERATE_V1', 'POST'),
       ('OFFICIAL_CONTENT_READ', 'OFFICIAL_CONTENT_READ_V1', 'OFFICIAL_CONTENT'),
       ('ARTICLE_READ', 'ARTICLE_READ_V1', 'ARTICLE'),
       ('ARTICLE_CATEGORY_READ', 'ARTICLE_CATEGORY_READ_V1', 'ARTICLE'),
       ('POST_DICTIONARY_READ', 'POST_DICTIONARY_READ_V1', 'POST'),
       ('USER_ACCOUNT_READ', 'USER_ACCOUNT_READ_V1', 'USER'),
       ('LEARNING_READ', 'LEARNING_READ_V1', 'LEARNING_TASK'),
       ('LEARNING_EDIT', 'LEARNING_EDIT_V1', 'LEARNING_TASK'),
       ('LEARNING_AUDIENCE_MANAGE', 'LEARNING_AUDIENCE_MANAGE_V1', 'LEARNING_TASK'),
       ('LEARNING_PUBLISH', 'LEARNING_PUBLISH_V1', 'LEARNING_TASK'),
       ('LEARNING_LIFECYCLE_MANAGE', 'LEARNING_LIFECYCLE_MANAGE_V1', 'LEARNING_TASK'),
       ('LEARNING_ASSIGNMENT_REVOKE', 'LEARNING_ASSIGNMENT_REVOKE_V1', 'LEARNING_TASK'),
       ('LEARNING_SUBMISSION_READ', 'LEARNING_SUBMISSION_READ_V1', 'LEARNING_TASK'),
       ('REPORT_READ', 'REPORT_READ_V1', 'REPORT'),
       ('POST_SAFETY_READ', 'POST_SAFETY_READ_V1', 'POST'),
       ('ACTIVITY_SAFETY_READ', 'ACTIVITY_SAFETY_READ_V1', 'ACTIVITY'),
       ('PUBLIC_EVENT_COMMENT_REVIEW_READ', 'PUBLIC_EVENT_COMMENT_REVIEW_READ_V1', 'PUBLIC_EVENT'),
       ('REPORT_RESOLVE', 'REPORT_RESOLVER_V1', 'REPORT'),
       ('POINTS_APPLICATION_READ', 'POINTS_READER_V1', 'POINTS'),
       ('POINTS_LEDGER_READ', 'POINTS_READER_V1', 'POINTS'),
       ('POINTS_GRANT_CORRECT', 'POINTS_MANAGER', 'POINTS'),
       ('POINTS_GRANT_REVOKE', 'POINTS_MANAGER', 'POINTS');
-- Validate the original submitted Scope, not merely a READY flag. No unproven row may gain effect.
INSERT INTO authorization_v102_guard
SELECT 'ACTIVE_DUTY_ORIGINAL_APPROVAL',
       NOT EXISTS(SELECT 1
                  FROM person_business_scope s
                           JOIN rbac_user_role_assignment a ON a.id = s.assignment_id
                           LEFT JOIN authorization_v102_duties t ON t.code = s.duty_code
                  WHERE s.revoked_at IS NULL
                    AND a.revoked_at IS NULL
                    AND (s.expires_at IS NULL OR s.expires_at > UTC_TIMESTAMP(6))
                    AND (t.code IS NULL OR t.role_code <> a.role_code OR t.namespace <> a.namespace OR
                         NOT EXISTS(SELECT 1
                                    FROM rbac_unified_command c
                                             JOIN JSON_TABLE(c.audit_json, '$[*]' COLUMNS (
                                        scope_id VARCHAR(36) PATH '$.id', assignment_id VARCHAR(36) PATH '$.assignmentId',
                                        duty_code VARCHAR(128) PATH '$.dutyCode', grantee BIGINT UNSIGNED PATH '$.granteeUserId',
                                        issuer BIGINT UNSIGNED PATH '$.grantedBy', root_id VARCHAR(36) PATH '$.rootAssignmentId' NULL ON EMPTY,
                                        authority_id VARCHAR(36) PATH '$.authorityId' NULL ON EMPTY,
                                        selection_json LONGTEXT PATH '$.selection', bindings_json LONGTEXT PATH '$.memberBindings',
                                        granted_at VARCHAR(64) PATH '$.grantedAt', expires_at VARCHAR(64) PATH '$.expiresAt' NULL ON EMPTY
                                        )) original
                                    WHERE c.id = s.change_id
                                      AND c.operation = 'commitDutyChange'
                                      AND c.actor = s.granted_by
                                      AND original.scope_id = s.id
                                      AND original.assignment_id = s.assignment_id
                                      AND original.duty_code = s.duty_code
                                      AND original.grantee = s.grantee_user_id
                                      AND original.issuer = s.granted_by
                                      AND (original.root_id <=> s.root_assignment_id)
                                      AND (original.authority_id <=> s.authority_id)
                                      AND CAST(original.selection_json AS JSON) = s.selection
                                      AND CAST(original.bindings_json AS JSON) = s.member_bindings
                                      AND CAST(REPLACE(original.granted_at, 'T', ' ') AS DATETIME(6)) = s.granted_at
                                      AND (CAST(REPLACE(original.expires_at, 'T', ' ') AS DATETIME(6)) <=>
                                           s.expires_at))));
-- Delegation is also a real appointment, not a directory publication side effect.
INSERT INTO authorization_v102_guard
SELECT 'DELEGATION_ORIGINAL_APPROVAL',
       NOT EXISTS(SELECT 1
                  FROM rbac_delegation_authority a
                  WHERE a.revoked_at IS NULL
                    AND a.expires_at > UTC_TIMESTAMP(6)
                    AND NOT EXISTS(SELECT 1
                                   FROM rbac_unified_command c
                                            JOIN JSON_TABLE(c.audit_json, '$' COLUMNS (
                                       authority_id VARCHAR(36) PATH '$.id',grantee BIGINT UNSIGNED PATH '$.granteeUserId',issuer BIGINT UNSIGNED PATH '$.grantedBy',
                                       root_id VARCHAR(36) PATH '$.rootAssignmentId',ceilings_json LONGTEXT PATH '$.ceilings',bindings_json LONGTEXT PATH '$.memberBindings',
                                       recipient_rule VARCHAR(32) PATH '$.recipientRule',granted_at VARCHAR(64) PATH '$.grantedAt',expires_at VARCHAR(64) PATH '$.expiresAt'
                                       )) original
                                   WHERE c.id = a.change_id
                                     AND c.operation = 'grantDelegationAuthority'
                                     AND c.actor = a.granted_by
                                     AND original.authority_id = a.id
                                     AND original.grantee = a.grantee_user_id
                                     AND original.issuer = a.granted_by
                                     AND original.root_id = a.root_assignment_id
                                     AND CAST(original.ceilings_json AS JSON) = a.ceilings
                                     AND CAST(original.bindings_json AS JSON) = a.member_bindings
                                     AND original.recipient_rule = a.recipient_rule
                                     AND CAST(REPLACE(original.granted_at, 'T', ' ') AS DATETIME(6)) = a.granted_at
                                     AND CAST(REPLACE(original.expires_at, 'T', ' ') AS DATETIME(6)) = a.expires_at));
-- Preserve the former definition states and member matrix as evidence before dropping progress columns.
INSERT INTO rbac_unified_command(id, actor, operation, target, command_key, fingerprint, request_json, result_json,
                                 audit_json, occurred_at)
SELECT UUID(),
       u.user_id,
       'migrateAuthorizationV1',
       'catalog',
       'authorization-v1-r1',
       SHA2('authorization-v1-r1', 256),
       JSON_OBJECT('target', 'authorization-v1-r1'),
       JSON_OBJECT('result', 'MIGRATED'),
       JSON_OBJECT('permissions',
                   (SELECT JSON_ARRAYAGG(JSON_OBJECT('code', code, 'namespaces', namespaces, 'lifecycle', lifecycle,
                                                     'readiness', readiness, 'grantable', grantable, 'reason',
                                                     unavailable_reason, 'digest', catalog_digest))
                    FROM rbac_permission_definition),
                   'roles',
                   (SELECT JSON_ARRAYAGG(JSON_OBJECT('code', code, 'name', name, 'namespaces', namespaces, 'lifecycle',
                                                     lifecycle, 'readiness', readiness, 'grantable', grantable,
                                                     'reason', unavailable_reason, 'digest', catalog_digest))
                    FROM rbac_role),
                   'members', (SELECT JSON_ARRAYAGG(JSON_OBJECT('role', role_code, 'permission', permission_code))
                               FROM rbac_role_permission)),
       UTC_TIMESTAMP(6)
FROM rbac_user_role_assignment u
WHERE u.role_code = 'ROOT'
  AND u.revoked_at IS NULL;

UPDATE rbac_permission_definition
SET description='在授权党组织内维护党建人员、导入及名单完整性',
    namespaces='[
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'party-personnel:manage';
UPDATE rbac_permission_definition
SET description='读取及保存平台首页精选配置，并查询可关联的公开内容选项',
    namespaces='[
      "HOME"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'home-banner:manage';
UPDATE rbac_permission_definition
SET description='创建/编辑主体聚合 / 生成Activity草稿建议',
    namespaces='[
      "ACTIVITY"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'activity:edit';
UPDATE rbac_permission_definition
SET description='取消/提前结束',
    namespaces='[
      "ACTIVITY"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'activity:lifecycle';
UPDATE rbac_permission_definition
SET description='发布或改动公开表示',
    namespaces='[
      "ACTIVITY"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'activity:publish';
UPDATE rbac_permission_definition
SET description='管理读取',
    namespaces='[
      "ACTIVITY"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'activity:read';
UPDATE rbac_permission_definition
SET description='管理员作废报名',
    namespaces='[
      "ACTIVITY"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'activity:registration:dispose';
UPDATE rbac_permission_definition
SET description='导出报名',
    namespaces='[
      "ACTIVITY"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'activity:registration:export';
UPDATE rbac_permission_definition
SET description='管理查看报名',
    namespaces='[
      "ACTIVITY"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'activity:registration:read';
UPDATE rbac_permission_definition
SET description='下架',
    namespaces='[
      "ACTIVITY"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'activity:unpublish';
UPDATE rbac_permission_definition
SET description='维护分类',
    namespaces='[
      "ARTICLE"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'article-category:manage';
UPDATE rbac_permission_definition
SET description='分类管理读取',
    namespaces='[
      "ARTICLE"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'article-category:read';
UPDATE rbac_permission_definition
SET description='创建草稿 / 编辑资讯',
    namespaces='[
      "ARTICLE"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'article:edit';
UPDATE rbac_permission_definition
SET description='人工发布/重新发布',
    namespaces='[
      "ARTICLE"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'article:publish';
UPDATE rbac_permission_definition
SET description='管理读取',
    namespaces='[
      "ARTICLE"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'article:read';
UPDATE rbac_permission_definition
SET description='撤下资讯',
    namespaces='[
      "ARTICLE"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'article:unpublish';
UPDATE rbac_permission_definition
SET description='按职责查询审计/授权历史',
    namespaces='[
      "AUTHORIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'audit-log:read';
UPDATE rbac_permission_definition
SET description='授予/调整/撤销普通角色assignment',
    namespaces='[
      "AUTHORIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'authorization:assignment-manage';
UPDATE rbac_permission_definition
SET description='读取系统权限目录/角色/授权记录',
    namespaces='[
      "AUTHORIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'authorization:read';
UPDATE rbac_permission_definition
SET description='最高权限主体任免/保护',
    namespaces='[
      "AUTHORIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'authorization:root-manage';
UPDATE rbac_permission_definition
SET description='管理删除/下架/恢复',
    namespaces='[
      "POST",
      "ACTIVITY",
      "PUBLIC_EVENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'comment:dispose';
UPDATE rbac_permission_definition
SET description='聚合读取管理内容',
    namespaces='[
      "POST",
      "ACTIVITY",
      "PUBLIC_EVENT",
      "OFFICIAL_CONTENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'content:read';
UPDATE rbac_permission_definition
SET description='维护政治身份映射',
    namespaces='[
      "IDENTITY"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'identity:map-manage';
UPDATE rbac_permission_definition
SET description='管理读取成果/提交历史 / 成果审核通过/驳回 / 管理员读取私有成果文件',
    namespaces='[
      "LEARNING_TASK"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'learning-submission:read';
UPDATE rbac_permission_definition
SET description='成果审核通过/驳回',
    namespaces='[
      "LEARNING_TASK"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'learning-submission:review';
UPDATE rbac_permission_definition
SET description='预览受众/读取预览及名单 / 首次发布与初始分配 / 追加接收对象',
    namespaces='[
      "LEARNING_TASK"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'learning-task:assign';
UPDATE rbac_permission_definition
SET description='创建/编辑草稿',
    namespaces='[
      "LEARNING_TASK"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'learning-task:edit';
UPDATE rbac_permission_definition
SET description='调整截止/取消/关闭',
    namespaces='[
      "LEARNING_TASK"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'learning-task:lifecycle';
UPDATE rbac_permission_definition
SET description='首次发布与初始分配',
    namespaces='[
      "LEARNING_TASK"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'learning-task:publish';
UPDATE rbac_permission_definition
SET description='管理任务列表/详情 / 查询分配和统计',
    namespaces='[
      "LEARNING_TASK"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'learning-task:read';
UPDATE rbac_permission_definition
SET description='撤销未参与分配 / 例外撤销已参与分配',
    namespaces='[
      "LEARNING_TASK"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'learning-task:revoke';
UPDATE rbac_permission_definition
SET description='管理读取可复用媒体',
    namespaces='[
      "ACTIVITY",
      "PUBLIC_EVENT",
      "OFFICIAL_CONTENT",
      "ARTICLE"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'media:read';
UPDATE rbac_permission_definition
SET description='管理上传/登记/绑定媒体',
    namespaces='[
      "ACTIVITY",
      "PUBLIC_EVENT",
      "OFFICIAL_CONTENT",
      "ARTICLE"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'media:write';
UPDATE rbac_permission_definition
SET description='确认/撤销/到期导师资格',
    namespaces='[
      "MENTOR"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'mentor:qualification-manage';
UPDATE rbac_permission_definition
SET description='只读通知计划',
    namespaces='[
      "NOTIFICATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'notice:read';
UPDATE rbac_permission_definition
SET description='创建/编辑草稿或候选正文',
    namespaces='[
      "OFFICIAL_CONTENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'official-content:edit';
UPDATE rbac_permission_definition
SET description='发布或修改公开表示',
    namespaces='[
      "OFFICIAL_CONTENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'official-content:publish';
UPDATE rbac_permission_definition
SET description='管理读取',
    namespaces='[
      "OFFICIAL_CONTENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'official-content:read';
UPDATE rbac_permission_definition
SET description='撤下',
    namespaces='[
      "OFFICIAL_CONTENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'official-content:unpublish';
UPDATE rbac_permission_definition
SET description='维护组织目录与成员关系',
    namespaces='[
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'organization:map-manage';
UPDATE rbac_permission_definition
SET description='对当前有效积分授予发起完整撤销或原子改分，不提供任意加分',
    namespaces='[
      "POINTS"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'points:adjust';
UPDATE rbac_permission_definition
SET description='在同一单管理员操作内确认积分撤销或改分；与points:adjust同时具备，不要求第二人审批',
    namespaces='[
      "POINTS"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'points:adjust-approve';
UPDATE rbac_permission_definition
SET description='管理查看人员积分',
    namespaces='[
      "POINTS"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'points:read';
UPDATE rbac_permission_definition
SET description='审核积分来源事项',
    namespaces='[
      "POINTS"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'points:review';
UPDATE rbac_permission_definition
SET description='维护字典',
    namespaces='[
      "POST"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'post-dictionary:manage';
UPDATE rbac_permission_definition
SET description='管理读取字典',
    namespaces='[
      "POST"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'post-dictionary:read';
UPDATE rbac_permission_definition
SET description='置顶/精选及取消；Post（NORMAL/MENTOR_QA）分类归属维护，不含字典维护或用户原文改写',
    namespaces='[
      "POST"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'post:curate';
UPDATE rbac_permission_definition
SET description='管理员下架及安全恢复NORMAL/MENTOR_QA；恢复须来源可证明、未作者删除且当前安全通过，不含作者终止删除',
    namespaces='[
      "POST"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'post:dispose';
UPDATE rbac_permission_definition
SET description='创建/编辑主体聚合 / 生成PublicEvent草稿建议',
    namespaces='[
      "PUBLIC_EVENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'public-event:edit';
UPDATE rbac_permission_definition
SET description='取消/提前结束',
    namespaces='[
      "PUBLIC_EVENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'public-event:lifecycle';
UPDATE rbac_permission_definition
SET description='发布或改动公开表示',
    namespaces='[
      "PUBLIC_EVENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'public-event:publish';
UPDATE rbac_permission_definition
SET description='管理读取',
    namespaces='[
      "PUBLIC_EVENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'public-event:read';
UPDATE rbac_permission_definition
SET description='下架',
    namespaces='[
      "PUBLIC_EVENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'public-event:unpublish';
UPDATE rbac_permission_definition
SET description='单条处理/聚合正常结案/违规结案',
    namespaces='[
      "REPORT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'report:handle';
UPDATE rbac_permission_definition
SET description='管理查询举报/事项 / 单条处理/聚合正常结案/违规结案',
    namespaces='[
      "REPORT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'report:read';
UPDATE rbac_permission_definition
SET description='人工审核通过/拒绝',
    namespaces='[
      "POST",
      "ACTIVITY",
      "PUBLIC_EVENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'review:decide';
UPDATE rbac_permission_definition
SET description='查看审核队列/详情 / 人工审核通过/拒绝',
    namespaces='[
      "POST",
      "ACTIVITY",
      "PUBLIC_EVENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'review:read';
UPDATE rbac_permission_definition
SET description='只读平台监测',
    namespaces='[
      "SYSTEM"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'system:read';
UPDATE rbac_permission_definition
SET description='禁言/封禁/恢复',
    namespaces='[
      "USER"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'user:manage';
UPDATE rbac_permission_definition
SET description='管理查询/详情',
    namespaces='[
      "USER"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'user:read';
UPDATE rbac_permission_definition
SET description='受控读取本地业务身份及历史',
    namespaces='[
      "IDENTITY"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'identity:read';
UPDATE rbac_permission_definition
SET description='受控读取平面目录、成员核实事实及历史',
    namespaces='[
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'organization:read';
UPDATE rbac_permission_definition
SET description='读取明确ADMINISTER控制范围内的人员管理授权',
    namespaces='[
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'person-scope:read';
UPDATE rbac_permission_definition
SET description='在独立ADMINISTER事实允许范围内授予/撤销OPERATE目标授权',
    namespaces='[
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'person-scope:manage';
UPDATE rbac_permission_definition
SET description='管理组织积分受理资格',
    namespaces='[
      "POINTS"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'points:acceptance-manage';
UPDATE rbac_permission_definition
SET description='查看导师；仅导师业务范围，包含完成操作所需的受限读取，不开放通用人员或账号管理',
    namespaces='[
      "MENTOR"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'mentor:read';
UPDATE rbac_permission_definition
SET description='新增导师；仅导师业务范围，包含完成操作所需的受限读取，不开放通用人员或账号管理',
    namespaces='[
      "MENTOR"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'mentor:create';
UPDATE rbac_permission_definition
SET description='修改导师资料；仅导师业务范围，包含完成操作所需的受限读取，不开放通用人员或账号管理',
    namespaces='[
      "MENTOR"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'mentor:profile-maintain';
UPDATE rbac_permission_definition
SET description='核准与撤销导师资格；仅导师业务范围，包含完成操作所需的受限读取，不开放通用人员或账号管理',
    namespaces='[
      "MENTOR"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'mentor:qualification-decide';
UPDATE rbac_permission_definition
SET description='关联与更换导师账号；仅导师业务范围，包含完成操作所需的受限读取，不开放通用人员或账号管理',
    namespaces='[
      "MENTOR"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'mentor:binding-manage';
UPDATE rbac_permission_definition
SET description='查看人员；仅授权党组织及当前成员，包含完成该操作所需的受限读取，不开放全局人员或账号管理',
    namespaces='[
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'party-personnel:read';
UPDATE rbac_permission_definition
SET description='添加人员；仅授权党组织及当前成员，包含完成该操作所需的受限读取，不开放全局人员或账号管理',
    namespaces='[
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'party-personnel:add';
UPDATE rbac_permission_definition
SET description='修改人员资料；仅授权党组织及当前成员，包含完成该操作所需的受限读取，不开放全局人员或账号管理',
    namespaces='[
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'party-personnel:profile-maintain';
UPDATE rbac_permission_definition
SET description='移出人员；仅授权党组织及当前成员，包含完成该操作所需的受限读取，不开放全局人员或账号管理',
    namespaces='[
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'party-personnel:remove';
UPDATE rbac_permission_definition
SET description='核验完整名单；仅授权党组织及当前成员，包含完成该操作所需的受限读取，不开放全局人员或账号管理',
    namespaces='[
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'party-personnel:roster-verify';
UPDATE rbac_permission_definition
SET description='管理账号关联；仅授权党组织及当前成员，包含完成该操作所需的受限读取，不开放全局人员或账号管理',
    namespaces='[
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'party-personnel:binding-manage';
UPDATE rbac_permission_definition
SET description='只处置当前获准举报案件的目标，与结案同事务；不授予其他内容管理权',
    namespaces='[
      "REPORT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'report:target-dispose';
UPDATE rbac_role
SET name='党建组织人员管理员',
    namespaces='[
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'PARTY_ORG_PERSONNEL_MANAGER_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'PARTY_ORG_PERSONNEL_MANAGER_V1'
  AND permission_code NOT IN ('party-personnel:manage');
UPDATE rbac_role
SET name='首页精选管理员',
    namespaces='[
      "HOME"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'HOME_BANNER_MANAGER_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'HOME_BANNER_MANAGER_V1'
  AND permission_code NOT IN ('home-banner:manage');
UPDATE rbac_role
SET name='平台所有者 ROOT',
    namespaces='[
      "AUTHORIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'ROOT';
DELETE
FROM rbac_role_permission
WHERE role_code = 'ROOT'
  AND permission_code NOT IN
      ('audit-log:read', 'authorization:assignment-manage', 'authorization:read', 'authorization:root-manage');
UPDATE rbac_role
SET name='用户治理管理员',
    namespaces='[
      "USER"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'USER_GOVERNOR';
DELETE
FROM rbac_role_permission
WHERE role_code = 'USER_GOVERNOR'
  AND permission_code NOT IN ('user:manage', 'user:read');
UPDATE rbac_role
SET name='内容编辑',
    namespaces='[
      "OFFICIAL_CONTENT",
      "ARTICLE"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'CONTENT_EDITOR';
DELETE
FROM rbac_role_permission
WHERE role_code = 'CONTENT_EDITOR'
  AND permission_code NOT IN
      ('article-category:read', 'article:edit', 'article:read', 'content:read', 'media:read', 'media:write',
       'official-content:edit', 'official-content:read');
UPDATE rbac_role
SET name='内容发布',
    namespaces='[
      "OFFICIAL_CONTENT",
      "ARTICLE"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'CONTENT_PUBLISHER';
DELETE
FROM rbac_role_permission
WHERE role_code = 'CONTENT_PUBLISHER'
  AND permission_code NOT IN
      ('article:publish', 'article:read', 'article:unpublish', 'media:read', 'official-content:publish',
       'official-content:read', 'official-content:unpublish');
UPDATE rbac_role
SET name='内容审核',
    namespaces='[
      "POST",
      "ACTIVITY",
      "PUBLIC_EVENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'CONTENT_REVIEWER';
DELETE
FROM rbac_role_permission
WHERE role_code = 'CONTENT_REVIEWER'
  AND permission_code NOT IN ('review:decide', 'review:read');
UPDATE rbac_role
SET name='内容运营/字典',
    namespaces='[
      "ACTIVITY",
      "PUBLIC_EVENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'CONTENT_OPERATOR';
DELETE
FROM rbac_role_permission
WHERE role_code = 'CONTENT_OPERATOR'
  AND permission_code NOT IN ('comment:dispose', 'content:read');
UPDATE rbac_role
SET name='活动及公共事项管理员',
    namespaces='[
      "ACTIVITY",
      "PUBLIC_EVENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'EVENT_OPERATOR';
DELETE
FROM rbac_role_permission
WHERE role_code = 'EVENT_OPERATOR'
  AND permission_code NOT IN
      ('activity:edit', 'activity:lifecycle', 'activity:publish', 'activity:read', 'activity:unpublish', 'media:read',
       'media:write', 'public-event:edit', 'public-event:lifecycle', 'public-event:publish', 'public-event:read',
       'public-event:unpublish');
UPDATE rbac_role
SET name='报名资料查看',
    namespaces='[
      "ACTIVITY"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'REGISTRATION_READER';
DELETE
FROM rbac_role_permission
WHERE role_code = 'REGISTRATION_READER'
  AND permission_code NOT IN ('activity:registration:read');
UPDATE rbac_role
SET name='报名导出',
    namespaces='[
      "ACTIVITY"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'REGISTRATION_EXPORTER';
DELETE
FROM rbac_role_permission
WHERE role_code = 'REGISTRATION_EXPORTER'
  AND permission_code NOT IN ('activity:registration:export', 'activity:registration:read');
UPDATE rbac_role
SET name='学习任务管理员',
    namespaces='[
      "LEARNING_TASK"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'LEARNING_MANAGER';
DELETE
FROM rbac_role_permission
WHERE role_code = 'LEARNING_MANAGER'
  AND permission_code NOT IN
      ('learning-task:assign', 'learning-task:edit', 'learning-task:lifecycle', 'learning-task:publish',
       'learning-task:read', 'learning-task:revoke');
UPDATE rbac_role
SET name='学习成果审核员',
    namespaces='[
      "LEARNING_TASK"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'LEARNING_REVIEWER';
DELETE
FROM rbac_role_permission
WHERE role_code = 'LEARNING_REVIEWER'
  AND permission_code NOT IN ('learning-submission:read', 'learning-submission:review', 'learning-task:read');
UPDATE rbac_role
SET name='举报处理员',
    namespaces='[
      "REPORT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'REPORT_HANDLER';
DELETE
FROM rbac_role_permission
WHERE role_code = 'REPORT_HANDLER'
  AND permission_code NOT IN ('report:handle', 'report:read');
UPDATE rbac_role
SET name='通知/平台监测查看者',
    namespaces='[
      "NOTIFICATION",
      "SYSTEM"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'NOTICE_MONITOR';
DELETE
FROM rbac_role_permission
WHERE role_code = 'NOTICE_MONITOR'
  AND permission_code NOT IN ('notice:read', 'system:read');
UPDATE rbac_role
SET name='导师资格管理员',
    namespaces='[
      "MENTOR"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'MENTOR_REGISTRAR';
DELETE
FROM rbac_role_permission
WHERE role_code = 'MENTOR_REGISTRAR'
  AND permission_code NOT IN ('mentor:qualification-manage');
UPDATE rbac_role
SET name='积分纠错管理员',
    namespaces='[
      "POINTS"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'POINTS_MANAGER';
DELETE
FROM rbac_role_permission
WHERE role_code = 'POINTS_MANAGER'
  AND permission_code NOT IN ('points:read', 'points:adjust', 'points:adjust-approve');
UPDATE rbac_role
SET name='积分事项审核员',
    namespaces='[
      "POINTS"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'POINTS_REVIEWER';
DELETE
FROM rbac_role_permission
WHERE role_code = 'POINTS_REVIEWER'
  AND permission_code NOT IN ('points:read', 'points:review');
UPDATE rbac_role
SET name='人员事实读取员',
    namespaces='[
      "IDENTITY",
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'PERSON_FACT_READER_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'PERSON_FACT_READER_V1'
  AND permission_code NOT IN ('identity:read', 'organization:read');
UPDATE rbac_role
SET name='本地人员事实维护员',
    namespaces='[
      "IDENTITY",
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'PERSON_FACT_STEWARD_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'PERSON_FACT_STEWARD_V1'
  AND permission_code NOT IN ('identity:read', 'identity:map-manage', 'organization:read', 'organization:map-manage');
UPDATE rbac_role
SET name='积分受控读取员',
    namespaces='[
      "POINTS"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'POINTS_READER_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'POINTS_READER_V1'
  AND permission_code NOT IN ('points:read');
UPDATE rbac_role
SET name='文章栏目与分类维护',
    namespaces='[
      "ARTICLE"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'ARTICLE_CATEGORY_STEWARD_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'ARTICLE_CATEGORY_STEWARD_V1'
  AND permission_code NOT IN ('article-category:manage', 'article-category:read');
UPDATE rbac_role
SET name='帖子分类与话题维护',
    namespaces='[
      "POST"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'POST_DICTIONARY_STEWARD_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'POST_DICTIONARY_STEWARD_V1'
  AND permission_code NOT IN ('post-dictionary:manage', 'post-dictionary:read');
UPDATE rbac_role
SET name='帖子与评论管理',
    namespaces='[
      "POST"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'POST_MODERATOR_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'POST_MODERATOR_V1'
  AND permission_code NOT IN ('comment:dispose', 'content:read', 'post:curate', 'post:dispose');
UPDATE rbac_role
SET name='积分受理组织管理员',
    namespaces='[
      "POINTS"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'POINTS_ACCEPTANCE_STEWARD_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'POINTS_ACCEPTANCE_STEWARD_V1'
  AND permission_code NOT IN ('points:acceptance-manage');
UPDATE rbac_role
SET name='活动报名作废员',
    namespaces='[
      "ACTIVITY"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'REGISTRATION_DISPOSER_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'REGISTRATION_DISPOSER_V1'
  AND permission_code NOT IN ('activity:registration:dispose', 'activity:registration:read');
UPDATE rbac_role
SET name='查看导师',
    namespaces='[
      "MENTOR"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'MENTOR_READER_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'MENTOR_READER_V1'
  AND permission_code NOT IN ('mentor:read');
UPDATE rbac_role
SET name='新增导师',
    namespaces='[
      "MENTOR"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'MENTOR_CREATOR_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'MENTOR_CREATOR_V1'
  AND permission_code NOT IN ('mentor:create');
UPDATE rbac_role
SET name='修改导师资料',
    namespaces='[
      "MENTOR"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'MENTOR_PROFILE_EDITOR_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'MENTOR_PROFILE_EDITOR_V1'
  AND permission_code NOT IN ('mentor:profile-maintain');
UPDATE rbac_role
SET name='核准与撤销导师资格',
    namespaces='[
      "MENTOR"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'MENTOR_QUALIFICATION_MANAGER_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'MENTOR_QUALIFICATION_MANAGER_V1'
  AND permission_code NOT IN ('mentor:qualification-decide');
UPDATE rbac_role
SET name='关联与更换导师账号',
    namespaces='[
      "MENTOR"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'MENTOR_BINDING_MANAGER_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'MENTOR_BINDING_MANAGER_V1'
  AND permission_code NOT IN ('mentor:binding-manage');
UPDATE rbac_role
SET name='查看人员',
    namespaces='[
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'PARTY_PERSONNEL_READER_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'PARTY_PERSONNEL_READER_V1'
  AND permission_code NOT IN ('party-personnel:read');
UPDATE rbac_role
SET name='添加人员',
    namespaces='[
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'PARTY_PERSONNEL_ADDER_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'PARTY_PERSONNEL_ADDER_V1'
  AND permission_code NOT IN ('party-personnel:add');
UPDATE rbac_role
SET name='修改人员资料',
    namespaces='[
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'PARTY_PERSONNEL_PROFILE_EDITOR_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'PARTY_PERSONNEL_PROFILE_EDITOR_V1'
  AND permission_code NOT IN ('party-personnel:profile-maintain');
UPDATE rbac_role
SET name='移出人员',
    namespaces='[
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'PARTY_PERSONNEL_REMOVER_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'PARTY_PERSONNEL_REMOVER_V1'
  AND permission_code NOT IN ('party-personnel:remove');
UPDATE rbac_role
SET name='核验完整名单',
    namespaces='[
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'PARTY_PERSONNEL_ROSTER_VERIFIER_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'PARTY_PERSONNEL_ROSTER_VERIFIER_V1'
  AND permission_code NOT IN ('party-personnel:roster-verify');
UPDATE rbac_role
SET name='管理账号关联',
    namespaces='[
      "ORGANIZATION"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'PARTY_PERSONNEL_BINDING_MANAGER_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'PARTY_PERSONNEL_BINDING_MANAGER_V1'
  AND permission_code NOT IN ('party-personnel:binding-manage');
UPDATE rbac_role
SET name='查看活动',
    namespaces='[
      "ACTIVITY"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'ACTIVITY_READ_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'ACTIVITY_READ_V1'
  AND permission_code NOT IN ('activity:read', 'media:read');
UPDATE rbac_role
SET name='编辑活动',
    namespaces='[
      "ACTIVITY"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'ACTIVITY_EDIT_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'ACTIVITY_EDIT_V1'
  AND permission_code NOT IN ('activity:edit', 'activity:read', 'media:read', 'media:write');
UPDATE rbac_role
SET name='活动发布管理',
    namespaces='[
      "ACTIVITY"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'ACTIVITY_PUBLICATION_MANAGE_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'ACTIVITY_PUBLICATION_MANAGE_V1'
  AND permission_code NOT IN ('activity:publish', 'activity:read', 'activity:unpublish', 'media:read');
UPDATE rbac_role
SET name='活动生命周期管理',
    namespaces='[
      "ACTIVITY"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'ACTIVITY_LIFECYCLE_MANAGE_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'ACTIVITY_LIFECYCLE_MANAGE_V1'
  AND permission_code NOT IN ('activity:lifecycle', 'activity:read', 'media:read');
UPDATE rbac_role
SET name='查看公共事项',
    namespaces='[
      "PUBLIC_EVENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'PUBLIC_EVENT_READ_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'PUBLIC_EVENT_READ_V1'
  AND permission_code NOT IN ('media:read', 'public-event:read');
UPDATE rbac_role
SET name='编辑公共事项',
    namespaces='[
      "PUBLIC_EVENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'PUBLIC_EVENT_EDIT_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'PUBLIC_EVENT_EDIT_V1'
  AND permission_code NOT IN ('media:read', 'media:write', 'public-event:edit', 'public-event:read');
UPDATE rbac_role
SET name='公共事项发布管理',
    namespaces='[
      "PUBLIC_EVENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'PUBLIC_EVENT_PUBLICATION_MANAGE_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'PUBLIC_EVENT_PUBLICATION_MANAGE_V1'
  AND permission_code NOT IN ('media:read', 'public-event:publish', 'public-event:read', 'public-event:unpublish');
UPDATE rbac_role
SET name='公共事项生命周期管理',
    namespaces='[
      "PUBLIC_EVENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'PUBLIC_EVENT_LIFECYCLE_MANAGE_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'PUBLIC_EVENT_LIFECYCLE_MANAGE_V1'
  AND permission_code NOT IN ('media:read', 'public-event:lifecycle', 'public-event:read');
UPDATE rbac_role
SET name='查看帖子',
    namespaces='[
      "POST"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'POST_READ_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'POST_READ_V1'
  AND permission_code NOT IN ('content:read');
UPDATE rbac_role
SET name='帖子置顶与推荐',
    namespaces='[
      "POST"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'POST_CURATE_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'POST_CURATE_V1'
  AND permission_code NOT IN ('content:read', 'post:curate');
UPDATE rbac_role
SET name='帖子下架与恢复',
    namespaces='[
      "POST"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'POST_DISPOSE_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'POST_DISPOSE_V1'
  AND permission_code NOT IN ('content:read', 'post:dispose');
UPDATE rbac_role
SET name='帖子评论下架与恢复',
    namespaces='[
      "POST"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'POST_COMMENT_MODERATE_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'POST_COMMENT_MODERATE_V1'
  AND permission_code NOT IN ('comment:dispose', 'content:read');
UPDATE rbac_role
SET name='查看官方宣传',
    namespaces='[
      "OFFICIAL_CONTENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'OFFICIAL_CONTENT_READ_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'OFFICIAL_CONTENT_READ_V1'
  AND permission_code NOT IN ('content:read', 'media:read', 'official-content:read');
UPDATE rbac_role
SET name='查看文章',
    namespaces='[
      "ARTICLE"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'ARTICLE_READ_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'ARTICLE_READ_V1'
  AND permission_code NOT IN ('article-category:read', 'article:read', 'media:read');
UPDATE rbac_role
SET name='查看文章分类',
    namespaces='[
      "ARTICLE"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'ARTICLE_CATEGORY_READ_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'ARTICLE_CATEGORY_READ_V1'
  AND permission_code NOT IN ('article-category:read');
UPDATE rbac_role
SET name='查看帖子分类与话题',
    namespaces='[
      "POST"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'POST_DICTIONARY_READ_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'POST_DICTIONARY_READ_V1'
  AND permission_code NOT IN ('post-dictionary:read');
UPDATE rbac_role
SET name='查看用户账号',
    namespaces='[
      "USER"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'USER_ACCOUNT_READ_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'USER_ACCOUNT_READ_V1'
  AND permission_code NOT IN ('user:read');
UPDATE rbac_role
SET name='查看学习任务',
    namespaces='[
      "LEARNING_TASK"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'LEARNING_READ_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'LEARNING_READ_V1'
  AND permission_code NOT IN ('learning-task:read');
UPDATE rbac_role
SET name='编辑学习任务',
    namespaces='[
      "LEARNING_TASK"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'LEARNING_EDIT_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'LEARNING_EDIT_V1'
  AND permission_code NOT IN ('learning-task:edit', 'learning-task:read');
UPDATE rbac_role
SET name='分配学习任务受众',
    namespaces='[
      "LEARNING_TASK"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'LEARNING_AUDIENCE_MANAGE_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'LEARNING_AUDIENCE_MANAGE_V1'
  AND permission_code NOT IN ('learning-task:assign', 'learning-task:read');
UPDATE rbac_role
SET name='发布学习任务',
    namespaces='[
      "LEARNING_TASK"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'LEARNING_PUBLISH_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'LEARNING_PUBLISH_V1'
  AND permission_code NOT IN ('learning-task:assign', 'learning-task:publish', 'learning-task:read');
UPDATE rbac_role
SET name='学习任务生命周期管理',
    namespaces='[
      "LEARNING_TASK"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'LEARNING_LIFECYCLE_MANAGE_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'LEARNING_LIFECYCLE_MANAGE_V1'
  AND permission_code NOT IN ('learning-task:lifecycle', 'learning-task:read');
UPDATE rbac_role
SET name='撤回学习任务分配',
    namespaces='[
      "LEARNING_TASK"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'LEARNING_ASSIGNMENT_REVOKE_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'LEARNING_ASSIGNMENT_REVOKE_V1'
  AND permission_code NOT IN ('learning-task:read', 'learning-task:revoke');
UPDATE rbac_role
SET name='查看学习成果',
    namespaces='[
      "LEARNING_TASK"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'LEARNING_SUBMISSION_READ_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'LEARNING_SUBMISSION_READ_V1'
  AND permission_code NOT IN ('learning-submission:read');
UPDATE rbac_role
SET name='查看举报事项',
    namespaces='[
      "REPORT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'REPORT_READ_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'REPORT_READ_V1'
  AND permission_code NOT IN ('report:read');
UPDATE rbac_role
SET name='查看帖子安全审核',
    namespaces='[
      "POST"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'POST_SAFETY_READ_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'POST_SAFETY_READ_V1'
  AND permission_code NOT IN ('review:read');
UPDATE rbac_role
SET name='查看活动安全审核',
    namespaces='[
      "ACTIVITY"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'ACTIVITY_SAFETY_READ_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'ACTIVITY_SAFETY_READ_V1'
  AND permission_code NOT IN ('review:read');
UPDATE rbac_role
SET name='查看公共事项评论审核',
    namespaces='[
      "PUBLIC_EVENT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'PUBLIC_EVENT_COMMENT_REVIEW_READ_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'PUBLIC_EVENT_COMMENT_REVIEW_READ_V1'
  AND permission_code NOT IN ('review:read');
UPDATE rbac_role
SET name='举报结案与处置',
    namespaces='[
      "REPORT"
    ]',
    catalog_digest='9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
WHERE code = 'REPORT_RESOLVER_V1';
DELETE
FROM rbac_role_permission
WHERE role_code = 'REPORT_RESOLVER_V1'
  AND permission_code NOT IN ('report:read', 'report:handle', 'report:target-dispose');
-- Retired definitions remain only when needed by old assignments/evidence. Runtime reads the formal code set.
DELETE m
FROM rbac_role_permission m
WHERE m.role_code IN ('IDENTITY_ORG_STEWARD', 'PERSON_SCOPE_ADMIN_V1')
  AND NOT EXISTS(SELECT 1 FROM rbac_user_role_assignment a WHERE a.role_code = m.role_code);
DELETE r
FROM rbac_role r
WHERE r.code IN ('IDENTITY_ORG_STEWARD', 'PERSON_SCOPE_ADMIN_V1')
  AND NOT EXISTS(SELECT 1 FROM rbac_user_role_assignment a WHERE a.role_code = r.code);
DELETE p
FROM rbac_permission_definition p
WHERE p.code IN ('learning-task:revoke-participated', 'article-publisher:read')
  AND NOT EXISTS(SELECT 1 FROM rbac_role_permission m WHERE m.permission_code = p.code);

ALTER TABLE rbac_permission_definition
    DROP CHECK ck_rbac_permission_state,
    DROP CHECK ck_rbac_permission_available,
    DROP COLUMN lifecycle,
    DROP COLUMN readiness,
    DROP COLUMN grantable,
    DROP COLUMN unavailable_reason;
ALTER TABLE rbac_role
    DROP CHECK ck_rbac_role_state,
    DROP CHECK ck_rbac_role_available,
    DROP COLUMN lifecycle,
    DROP COLUMN readiness,
    DROP COLUMN grantable,
    DROP COLUMN unavailable_reason;
ALTER TABLE rbac_authorization_authority
    DROP CHECK ck_rbac_source,
    DROP COLUMN source;
ALTER TABLE rbac_user_role_assignment
    DROP CHECK ck_rbac_scope,
    DROP CHECK ck_rbac_assignment_slot,
    DROP CHECK ck_rbac_assignment_origin,
    DROP CHECK ck_rbac_assignment_revoke,
    DROP INDEX uk_rbac_current_slot,
    DROP COLUMN scope_type,
    DROP COLUMN current_slot,
    DROP COLUMN origin_kind,
    ADD COLUMN active_root_guard TINYINT GENERATED ALWAYS AS (CASE WHEN role_code = 'ROOT' AND revoked_at IS NULL THEN 1 ELSE NULL END) STORED,
    ADD UNIQUE KEY uk_rbac_single_root (active_root_guard),
    ADD CONSTRAINT ck_rbac_assignment_revoke CHECK ((revoked_at IS NULL AND revoke_change_id IS NULL) OR
                                                    (revoked_at >= granted_at AND revoke_change_id IS NOT NULL));
ALTER TABLE user_profile
    DROP COLUMN role;
DROP TEMPORARY TABLE authorization_v102_duties;
DROP TEMPORARY TABLE authorization_v102_guard;
