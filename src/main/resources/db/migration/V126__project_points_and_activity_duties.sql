-- Keep existing assignments. New duties require explicit appointment.

UPDATE rbac_permission_definition SET catalog_digest = '109e1328995be0ab6e4273270208be80157df4b57d1eb14fe3baaee86b7f8545'
WHERE catalog_digest = '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f';

INSERT INTO rbac_permission_definition (code, description, namespaces, catalog_digest) VALUES
    ('activity:organization-manage', '组织活动发布与维护', '["ACTIVITY"]', '109e1328995be0ab6e4273270208be80157df4b57d1eb14fe3baaee86b7f8545'),
    ('points:volunteer-coordinate', '志愿活动发布、安排及认定', '["POINTS"]', '109e1328995be0ab6e4273270208be80157df4b57d1eb14fe3baaee86b7f8545'),
    ('points:practice-coordinate', '社会实践发布、安排及认定', '["POINTS"]', '109e1328995be0ab6e4273270208be80157df4b57d1eb14fe3baaee86b7f8545'),
    ('points:duty-coordinate', '办公室排班及到岗认定', '["POINTS"]', '109e1328995be0ab6e4273270208be80157df4b57d1eb14fe3baaee86b7f8545'),
    ('points:assessment-manage', '组织考核及结果确认', '["POINTS"]', '109e1328995be0ab6e4273270208be80157df4b57d1eb14fe3baaee86b7f8545'),
    ('points:notice-publish', '组织内积分公示', '["POINTS"]', '109e1328995be0ab6e4273270208be80157df4b57d1eb14fe3baaee86b7f8545'),
    ('points:appeal-review', '积分异议核对', '["POINTS"]', '109e1328995be0ab6e4273270208be80157df4b57d1eb14fe3baaee86b7f8545'),
    ('points:appeal-confirm', '积分异议确认', '["POINTS"]', '109e1328995be0ab6e4273270208be80157df4b57d1eb14fe3baaee86b7f8545');

UPDATE rbac_role SET catalog_digest = '109e1328995be0ab6e4273270208be80157df4b57d1eb14fe3baaee86b7f8545'
WHERE catalog_digest = '522e060f352ecbee23904dda5360df0cd76fe8483883c9d5890f4ab27289ae4f';

INSERT INTO rbac_role (code, name, namespaces, catalog_digest) VALUES
    ('ACTIVITY_ORGANIZATION_MANAGE_V1', '组织活动发布与维护', '["ACTIVITY"]', '109e1328995be0ab6e4273270208be80157df4b57d1eb14fe3baaee86b7f8545'),
    ('VOLUNTEER_COORDINATE_V1', '志愿活动发布、安排及认定', '["POINTS"]', '109e1328995be0ab6e4273270208be80157df4b57d1eb14fe3baaee86b7f8545'),
    ('PRACTICE_COORDINATE_V1', '社会实践发布、安排及认定', '["POINTS"]', '109e1328995be0ab6e4273270208be80157df4b57d1eb14fe3baaee86b7f8545'),
    ('DUTY_COORDINATE_V1', '办公室排班及到岗认定', '["POINTS"]', '109e1328995be0ab6e4273270208be80157df4b57d1eb14fe3baaee86b7f8545'),
    ('POINTS_ASSESSMENT_MANAGE_V1', '组织考核及结果确认', '["POINTS"]', '109e1328995be0ab6e4273270208be80157df4b57d1eb14fe3baaee86b7f8545'),
    ('POINTS_NOTICE_PUBLISH_V1', '组织内积分公示', '["POINTS"]', '109e1328995be0ab6e4273270208be80157df4b57d1eb14fe3baaee86b7f8545'),
    ('POINTS_APPEAL_REVIEW_V1', '积分异议核对', '["POINTS"]', '109e1328995be0ab6e4273270208be80157df4b57d1eb14fe3baaee86b7f8545'),
    ('POINTS_APPEAL_CONFIRM_V1', '积分异议确认', '["POINTS"]', '109e1328995be0ab6e4273270208be80157df4b57d1eb14fe3baaee86b7f8545');

INSERT INTO rbac_role_permission (role_code, permission_code) VALUES
    ('ACTIVITY_ORGANIZATION_MANAGE_V1', 'activity:organization-manage'),
    ('VOLUNTEER_COORDINATE_V1', 'points:volunteer-coordinate'),
    ('PRACTICE_COORDINATE_V1', 'points:practice-coordinate'),
    ('DUTY_COORDINATE_V1', 'points:duty-coordinate'),
    ('POINTS_ASSESSMENT_MANAGE_V1', 'points:assessment-manage'),
    ('POINTS_NOTICE_PUBLISH_V1', 'points:notice-publish'),
    ('POINTS_APPEAL_REVIEW_V1', 'points:appeal-review'),
    ('POINTS_APPEAL_CONFIRM_V1', 'points:appeal-confirm');
