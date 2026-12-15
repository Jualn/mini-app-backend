ALTER TABLE points_report_row ADD COLUMN sources JSON NULL COMMENT 'Private source versions for review and appeal scope';

CREATE TABLE points_appeal_decision (
 appeal_id CHAR(36) NOT NULL, version BIGINT NOT NULL, actor BIGINT NOT NULL,
 decided_at DATETIME(6) NOT NULL, decision JSON NOT NULL,
 PRIMARY KEY(appeal_id,version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Immutable appeal decisions and evidence';

CREATE TABLE points_report_template (
 id CHAR(36) PRIMARY KEY, organization_id CHAR(36) NOT NULL, plan_id CHAR(36) NOT NULL,
 version BIGINT NOT NULL, definition JSON NOT NULL,
 KEY ix_template_org (organization_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Current reusable report criteria';

CREATE TABLE points_assessment (
 id CHAR(36) PRIMARY KEY, organization_id CHAR(36) NOT NULL, report_id CHAR(36) NOT NULL,
 status VARCHAR(16) NOT NULL, version BIGINT NOT NULL, representation JSON NOT NULL,
 updated_at DATETIME(6) NOT NULL,
 KEY ix_assessment_org (organization_id,updated_at,id),
 KEY ix_assessment_state (status,updated_at,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Versioned assessment and decision history';

CREATE TABLE points_notice (
 id CHAR(36) PRIMARY KEY, assessment_id CHAR(36) NOT NULL, report_id CHAR(36) NOT NULL,
 starts_at DATETIME(6) NOT NULL, ends_at DATETIME(6) NOT NULL, withdrawn_at DATETIME(6) NULL,
 publication JSON NOT NULL,
 KEY ix_notice_window (ends_at,starts_at),
 CONSTRAINT fk_notice_assessment FOREIGN KEY (assessment_id) REFERENCES points_assessment(id),
 CONSTRAINT ck_notice_window CHECK (starts_at < ends_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='One window and audience per publication';

CREATE TABLE points_appeal (
 id CHAR(36) PRIMARY KEY, organization_id CHAR(36) NOT NULL, person_id CHAR(36) NOT NULL,
 submitted_user_id BIGINT NOT NULL, submitted_at DATETIME(6) NOT NULL,
 notice_id CHAR(36) NULL, target_digest CHAR(64) NOT NULL, status VARCHAR(32) NOT NULL,
 version BIGINT NOT NULL, representation JSON NOT NULL,
 open_slot TINYINT GENERATED ALWAYS AS (IF(status IN ('SUBMITTED','AWAITING_CONFIRMATION'),1,NULL)) STORED,
 UNIQUE KEY uk_appeal_target (person_id,target_digest,open_slot),
 KEY ix_appeal_org (organization_id,submitted_at,id),
 KEY ix_appeal_person (person_id,submitted_at,id),
 CONSTRAINT fk_appeal_notice FOREIGN KEY (notice_id) REFERENCES points_notice(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Person appeals including independent review and confirmation';

ALTER TABLE media_point_file
 ADD COLUMN appeal_id CHAR(36) COLLATE utf8mb4_0900_bin NULL,
 ADD CONSTRAINT fk_material_appeal FOREIGN KEY (appeal_id) REFERENCES points_appeal(id),
 DROP CHECK ck_point_material_owner,
 ADD CONSTRAINT ck_point_material_owner CHECK (
  (state='BOUND' AND (application_id IS NOT NULL)+(proposal_id IS NOT NULL)+(competition_claim_id IS NOT NULL)
   +(appeal_id IS NOT NULL)=1 AND unbound_expires_at IS NULL)
  OR (state<>'BOUND' AND application_id IS NULL AND proposal_id IS NULL AND competition_claim_id IS NULL AND appeal_id IS NULL));

ALTER TABLE media_point_access_audit
 ADD COLUMN appeal_id CHAR(36) COLLATE utf8mb4_0900_bin NULL,
 ADD CONSTRAINT fk_access_appeal FOREIGN KEY (appeal_id) REFERENCES points_appeal(id);
