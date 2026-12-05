-- Service hours formal authorization projection. Existing assignments are retained as historical evidence.
UPDATE rbac_permission_definition
SET catalog_digest = 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4'
WHERE catalog_digest = '9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
  AND code NOT IN ('points:adjust', 'points:adjust-approve', 'points:read', 'points:review');
UPDATE rbac_role
SET catalog_digest = 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4'
WHERE catalog_digest = '9b93524d5c53e9dd911b5e78e2d90296df9c8cc8c81ee667343d785c171a0c36'
  AND code NOT IN ('POINTS_MANAGER', 'POINTS_READER_V1', 'POINTS_REVIEWER');

INSERT INTO rbac_permission_definition (code, description, namespaces, catalog_digest)
VALUES
    ('points:service-hours-recognize', '认定及登记服务时长', '["POINTS"]', 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4'),
    ('points:service-hours-report', '查询及导出原认定组织时长', '["POINTS"]', 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4'),
    ('points:service-item-manage', '管理服务事项和场次', '["POINTS"]', 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4'),
    ('points:service-person-history-report', '统计指定人员的完整服务时长', '["POINTS"]', 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4'),
    ('points:service-proposal-review', '审核时长提议和读取证明', '["POINTS"]', 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4'),
    ('points:service-record-correct', '更正或撤销服务时长', '["POINTS"]', 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4'),
    ('points:service-record-import', '预览及提交服务记录导入', '["POINTS"]', 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4'),
    ('points:service-roster-manage', '安排服务人员', '["POINTS"]', 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4');

INSERT INTO rbac_role (code, name, namespaces, catalog_digest)
VALUES
    ('SERVICE_HOURS_RECOGNIZE_V1', '认定及登记服务时长', '["POINTS"]', 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4'),
    ('SERVICE_HOURS_REPORT_V1', '查询及导出原认定组织时长', '["POINTS"]', 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4'),
    ('SERVICE_ITEM_MANAGE_V1', '管理服务事项和场次', '["POINTS"]', 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4'),
    ('SERVICE_PERSON_HISTORY_REPORT_V1', '统计指定人员的完整服务时长', '["POINTS"]', 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4'),
    ('SERVICE_PROPOSAL_REVIEW_V1', '审核时长提议和读取证明', '["POINTS"]', 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4'),
    ('SERVICE_RECORD_CORRECT_V1', '更正或撤销服务时长', '["POINTS"]', 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4'),
    ('SERVICE_RECORD_IMPORT_V1', '预览及提交服务记录导入', '["POINTS"]', 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4'),
    ('SERVICE_ROSTER_MANAGE_V1', '安排服务人员', '["POINTS"]', 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4');

INSERT INTO rbac_role_permission (role_code, permission_code)
VALUES
    ('SERVICE_HOURS_RECOGNIZE_V1', 'points:service-hours-recognize'),
    ('SERVICE_HOURS_REPORT_V1', 'points:service-hours-report'),
    ('SERVICE_ITEM_MANAGE_V1', 'points:service-item-manage'),
    ('SERVICE_PERSON_HISTORY_REPORT_V1', 'points:service-person-history-report'),
    ('SERVICE_PROPOSAL_REVIEW_V1', 'points:service-proposal-review'),
    ('SERVICE_RECORD_CORRECT_V1', 'points:service-record-correct'),
    ('SERVICE_RECORD_IMPORT_V1', 'points:service-record-import'),
    ('SERVICE_ROSTER_MANAGE_V1', 'points:service-roster-manage');
