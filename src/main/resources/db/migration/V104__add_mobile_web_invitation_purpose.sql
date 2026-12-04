ALTER TABLE mobile_web_invitation
    ADD COLUMN purpose VARCHAR(24) NOT NULL DEFAULT 'PARTY_WEB',
    ADD CONSTRAINT ck_mobile_web_invitation_purpose CHECK (
        purpose = 'PARTY_WEB' OR (purpose IN ('BIND_ONLY', 'MENTOR_WEB') AND user_id IS NOT NULL)
    );
