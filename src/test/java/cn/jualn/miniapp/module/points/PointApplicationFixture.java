package cn.jualn.miniapp.module.points;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Synthetic V66 owner keys for application and private-material tests on their own fresh schemas.
 * The caller supplies existing test accounts. No business eligibility, duty or approval is granted.
 */
public record PointApplicationFixture(String personId, String bindingId, String organizationId, String membershipId) {
    public static void organization(JdbcTemplate db, long operator, String organizationId) {
        var change = event(db, operator, "ORGANIZATION", organizationId, null);
        db.update("""
                INSERT INTO person_organization(id, name, description, status, revision, created_at, updated_at,
                                                last_change_id, type)
                VALUES (?, 'CORE TEST ONLY', 'Explicit owner double', 'ACTIVE', 1, UTC_TIMESTAMP(6),
                        UTC_TIMESTAMP(6), ?, 'GENERAL_UNIT')
                """, organizationId, change);
    }

    public static PointApplicationFixture applicant(JdbcTemplate db, long operator, long user, String organizationId) {
        var person = id();
        var binding = id();
        var membership = id();
        var profile = event(db, operator, "PROFILE", person, person);
        db.update("""
                INSERT INTO person_profile(id, real_name, status, revision, binding_revision, created_at, updated_at,
                                           last_change_id)
                VALUES (?, 'Synthetic applicant', 'ACTIVE', 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), ?)
                """, person, profile);
        db.update("INSERT INTO person_account_binding_slot(user_id, revision) VALUES (?, 1)", user);
        db.update("""
                INSERT INTO person_account_binding(id, user_id, person_id, status, revision, started_at,
                                                   verification_method, source_reference, started_by)
                VALUES (?, ?, ?, 'ACTIVE', 1, UTC_TIMESTAMP(6), 'ADMIN_MANUAL', 'synthetic binding', ?)
                """, binding, user, person, operator);
        var membershipChange = event(db, operator, "PERSON", person, person);
        db.update("""
                INSERT INTO person_membership(id, person_id, organization_id, valid_from, created_event_id)
                VALUES (?, ?, ?, UTC_TIMESTAMP(6), ?)
                """, membership, person, organizationId, membershipChange);
        return new PointApplicationFixture(person, binding, organizationId, membership);
    }

    private static String event(JdbcTemplate db, long operator, String type, String aggregate, String person) {
        var event = id();
        var receipt = id();
        db.update("""
                INSERT INTO person_foundation_event(id, aggregate_type, aggregate_id, aggregate_version, operation,
                    after_json, operator_user_id, recorded_at, reason, verification_reference, source, receipt_id, person_id)
                VALUES (?, ?, ?, 1, 'TEST_FIXTURE', JSON_OBJECT('synthetic', true), ?, UTC_TIMESTAMP(6),
                        'isolated core fixture', 'ISOLATED_CORE_OWNER_DOUBLE', 'LOCAL_MAINTENANCE', ?, ?)
                """, event, type, aggregate, operator, receipt, person);
        db.update("""
                INSERT INTO person_command_receipt(id, actor, operation, target, command_key, fingerprint,
                                                   result_json, etag, status, event_id, created_at)
                VALUES (?, ?, 'TEST_FIXTURE', ?, ?, REPEAT('a', 64), JSON_OBJECT('synthetic', true),
                        'fixture', 201, ?, UTC_TIMESTAMP(6))
                """, receipt, operator, aggregate, id(), event);
        return event;
    }

    private static String id() {
        return UUID.randomUUID().toString();
    }
}
