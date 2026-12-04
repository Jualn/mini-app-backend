-- Run after disabling mobile Web handoff. Set @mobile_web_restore_handoff_id to one verified history ID.
-- The identity values stay inside the database. No matched row means the state needs investigation.
UPDATE mobile_web_wechat_handoff AS h
JOIN user_profile AS u ON u.id=h.user_id AND u.deleted_at IS NULL
JOIN mobile_web_invitation AS i ON i.person_id=h.person_id AND i.user_id=h.user_id AND i.completed_at IS NOT NULL
LEFT JOIN mobile_web_wechat_handoff AS newer ON newer.user_id=h.user_id AND newer.id>h.id
SET u.openid=h.previous_openid,
    u.session_version=u.session_version+1,
    h.restored_at=UTC_TIMESTAMP(6),
    i.completed_at=NULL,
    i.revoked_at=UTC_TIMESTAMP(6)
WHERE h.id=@mobile_web_restore_handoff_id AND h.restored_at IS NULL AND newer.id IS NULL
  AND CAST(u.openid AS BINARY)=CAST(h.applied_openid AS BINARY);

SELECT ROW_COUNT() AS updated_rows;
