-- A physical shift keeps its own effective grants, including an intentional empty override.
ALTER TABLE duty_plan_session
 ADD COLUMN attendance_overridden BOOLEAN NOT NULL DEFAULT FALSE COMMENT 'Explicit onsite helper override';

UPDATE duty_plan SET configuration=JSON_SET(configuration,
    '$.attendanceMethod',IF(configuration->>'$.attendanceRule.mode'='CHECK_IN_OUT','SELF','MANUAL'),
    '$.attendancePersonIds',JSON_ARRAY())
WHERE JSON_EXTRACT(configuration,'$.attendanceMethod') IS NULL;

ALTER TABLE service_session ADD COLUMN roster_source VARCHAR(24) NOT NULL DEFAULT 'DIRECT'
    COMMENT 'Authoritative roster editor: DIRECT, DUTY_PLAN or VOLUNTEER_SCHEDULE';
UPDATE service_session s JOIN activity_session_binding b ON b.session_id=s.id
JOIN activity_management a ON a.activity_id=b.activity_id AND a.item_id=s.item_id
SET s.roster_source='VOLUNTEER_SCHEDULE' WHERE a.participation_plan->>'$.category'='VOLUNTEERING';

UPDATE service_session s JOIN duty_plan_session d ON d.session_id=s.id
SET s.roster_source='DUTY_PLAN',s.service_start=d.starts_at,s.service_end=d.ends_at,
    s.attendance_method=IF(s.attendance_mode='CHECK_IN_OUT','SELF','MANUAL')
WHERE s.attendance_method IS NULL;
