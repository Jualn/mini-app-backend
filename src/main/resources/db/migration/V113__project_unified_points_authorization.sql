-- Project the pinned unified-points and learning authorization catalog. Retired assignments remain historical.

UPDATE rbac_permission_definition SET catalog_digest = '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f'
WHERE catalog_digest = 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4'
  AND code NOT IN ('points:service-hours-report', 'points:service-person-history-report');

INSERT INTO rbac_permission_definition (code, description, namespaces, catalog_digest)
VALUES
    ('learning-submission:correct', '复核已办结学习成果', '["LEARNING_TASK"]', '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f'),
    ('learning-task:manage-credit', '更正及补算任务积分', '["LEARNING_TASK"]', '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f'),
    ('learning-task:manage-window', '补开个人首交期限', '["LEARNING_TASK"]', '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f'),
    ('points:classify', '复核同一事实的计分归类', '["POINTS"]', '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f'),
    ('points:competition-review', '审核及更正竞赛记录', '["POINTS"]', '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f'),
    ('points:person-history-report', '统计指定人员方案范围内的历史积分', '["POINTS"]', '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f'),
    ('points:policy-manage', '维护计分方案和版本', '["POINTS"]', '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f'),
    ('points:report', '查询及导出原归属组织积分', '["POINTS"]', '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f');

UPDATE rbac_role SET catalog_digest = '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f'
WHERE catalog_digest = 'e17c0567212e8d9baa73d3a2e0586ef123c806d8746234a81a5a95e6e5558fe4'
  AND code NOT IN ('SERVICE_HOURS_REPORT_V1', 'SERVICE_PERSON_HISTORY_REPORT_V1');

INSERT INTO rbac_role (code, name, namespaces, catalog_digest)
VALUES
    ('LEARNING_CREDIT_MANAGE_V1', '更正及补算任务积分', '["LEARNING_TASK"]', '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f'),
    ('LEARNING_REVIEW_CORRECT_V1', '复核已办结学习成果', '["LEARNING_TASK"]', '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f'),
    ('LEARNING_WINDOW_MANAGE_V1', '补开个人首交期限', '["LEARNING_TASK"]', '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f'),
    ('POINTS_CLASSIFICATION_REVIEW_V1', '复核同一事实的计分归类', '["POINTS"]', '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f'),
    ('POINTS_COMPETITION_REVIEW_V1', '审核及更正竞赛记录', '["POINTS"]', '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f'),
    ('POINTS_HOURS_REPORT_V1', '查询及导出原归属组织积分', '["POINTS"]', '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f'),
    ('POINTS_PERSON_HISTORY_REPORT_V1', '统计指定人员方案范围内的历史积分', '["POINTS"]', '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f'),
    ('POINTS_POLICY_MANAGE_V1', '维护计分方案和版本', '["POINTS"]', '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f');

INSERT INTO rbac_role_permission (role_code, permission_code)
VALUES
    ('LEARNING_CREDIT_MANAGE_V1', 'learning-task:manage-credit'),
    ('LEARNING_REVIEW_CORRECT_V1', 'learning-submission:correct'),
    ('LEARNING_WINDOW_MANAGE_V1', 'learning-task:manage-window'),
    ('POINTS_CLASSIFICATION_REVIEW_V1', 'points:classify'),
    ('POINTS_COMPETITION_REVIEW_V1', 'points:competition-review'),
    ('POINTS_HOURS_REPORT_V1', 'points:report'),
    ('POINTS_PERSON_HISTORY_REPORT_V1', 'points:person-history-report'),
    ('POINTS_POLICY_MANAGE_V1', 'points:policy-manage');
