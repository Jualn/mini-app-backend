-- Existing activities retain their published allocation and attendance rules.
ALTER TABLE activity_management
 ADD COLUMN recruitment_paused BOOLEAN NOT NULL DEFAULT FALSE COMMENT 'Operator pause independent of deadline and capacity',
 ADD COLUMN schedule_revision BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT 'CAS generation for organizer edits',
 ADD COLUMN schedule_published BOOLEAN NOT NULL DEFAULT FALSE COMMENT 'Whether any manual schedule has been announced',
 ADD COLUMN schedule_actor BIGINT UNSIGNED NULL COMMENT 'Most recent scheduling operator User';

ALTER TABLE activity_registration
 ADD COLUMN volunteer_person_id CHAR(36) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NULL COMMENT 'Trusted Person when volunteering, immutable until re-registration',
 ADD COLUMN available_sessions JSON NULL COMMENT 'Explicit session IDs offered by the applicant',
 ADD COLUMN max_sessions SMALLINT UNSIGNED NULL COMMENT 'Null means unlimited within availability',
 ADD COLUMN draft_sessions JSON NULL COMMENT 'Unpublished scheduling choices, null follows actual roster',
 ADD CONSTRAINT ck_volunteer_limit CHECK (max_sessions IS NULL OR max_sessions BETWEEN 1 AND 100);

ALTER TABLE service_session
 ADD COLUMN service_start DATETIME(6) NULL COMMENT 'Precise volunteer service start UTC independent of attendance mode',
 ADD COLUMN service_end DATETIME(6) NULL COMMENT 'Precise volunteer service end UTC',
 ADD COLUMN attendance_method VARCHAR(12) NULL COMMENT 'Null for legacy attendance, otherwise MANUAL, SELF, QR_IN or QR_IN_OUT',
 ADD COLUMN service_location VARCHAR(200) NULL COMMENT 'Volunteer meeting point',
 ADD INDEX ix_volunteer_times (attendance_method, service_start, id),
 ADD CONSTRAINT ck_volunteer_window CHECK ((service_start IS NULL AND service_end IS NULL) OR
 (service_start IS NOT NULL AND service_end IS NOT NULL AND service_end>service_start)),
 ADD CONSTRAINT ck_volunteer_method CHECK (attendance_method IS NULL OR attendance_method IN ('MANUAL','SELF','QR_IN','QR_IN_OUT'));

CREATE TABLE service_attendance_helper (
 session_id CHAR(36) NOT NULL,
 person_id CHAR(36) NOT NULL COMMENT 'Only attendance access to this session, never grants admin duties',
 PRIMARY KEY(session_id,person_id),
 KEY ix_helper_person(person_id,session_id),
 CONSTRAINT fk_helper_session FOREIGN KEY(session_id) REFERENCES service_session(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Published scoped attendance helpers';

CREATE TABLE service_attendance_code (
 session_id CHAR(36) PRIMARY KEY,
 event_type VARCHAR(12) NOT NULL COMMENT 'CHECK_IN or CHECK_OUT',
 token_digest BINARY(32) NOT NULL COMMENT 'SHA-256 of random opaque token, raw code never persisted',
 issuer_user_id BIGINT UNSIGNED NOT NULL,
 expires_at DATETIME(6) NOT NULL COMMENT 'Exclusive expiry UTC',
 CONSTRAINT fk_attendance_session FOREIGN KEY(session_id) REFERENCES service_session(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='At most one current onsite token per session';

CREATE TABLE service_volunteer_calendar (
 person_id CHAR(36) PRIMARY KEY COMMENT 'Serialize exact volunteer commitments per Person across activities'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Ordered per-person schedule write locks';
