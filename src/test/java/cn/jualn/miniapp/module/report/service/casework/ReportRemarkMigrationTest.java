package cn.jualn.miniapp.module.report.service.casework;

import java.util.List;
import java.util.Objects;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Two new schemas on an explicitly owned MySQL 8.4 instance. Never repair, reuse or drop them. */
@EnabledIfSystemProperty(named = "report.remark.test.jdbcUrl",
        matches = "jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/report_remark_test_[a-z0-9]{1,24}")
class ReportRemarkMigrationTest {
    private static DriverManagerDataSource source(String url) {
        return new DriverManagerDataSource(url + "?sslMode=DISABLED&allowPublicKeyRetrieval=true", "root", "");
    }

    @Test
    void freshAndExistingReportsKeepTheirOriginalSemanticsAndFullUnicode() {
        String url = System.getProperty("report.remark.test.jdbcUrl");
        String schema = url.substring(url.lastIndexOf('/') + 1);
        String server = url.substring(0, url.lastIndexOf('/') + 1);
        var admin = new JdbcTemplate(source(server + "mysql"));
        String uuid = Objects.requireNonNull(System.getProperty("report.remark.test.serverUuid"));
        assertEquals(uuid, admin.queryForObject("SELECT @@server_uuid", String.class));
        assertTrue(admin.queryForObject("SELECT VERSION()", String.class).startsWith("8.4."));
        assertEquals(0, admin.queryForObject("""
                SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name IN (?,?)
                """, Integer.class, schema, schema + "_upgrade"));

        for (boolean upgrade : List.of(false, true)) {
            String name = upgrade ? schema + "_upgrade" : schema;
            admin.execute("CREATE DATABASE " + name + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
            var data = source(server + name);
            var db = new JdbcTemplate(data);
            assertEquals(uuid, db.queryForObject("SELECT @@server_uuid", String.class));
            assertTrue(db.queryForObject("SELECT @@sql_mode", String.class).contains("STRICT_"));
            String old = "旧".repeat(254) + "😀";
            if (upgrade) {
                Flyway.configure().dataSource(data).target("133").load().migrate();
                assertEquals(255, capacity(db, "report", "handle_remark"));
                db.update("""
                        INSERT INTO report(reporter_id,target_type,target_id,reason,remark,status,handle_remark)
                        VALUES(1,1,33,5,'原说明',2,?),(2,1,33,5,NULL,0,NULL)
                        """, old);
            }

            var migration = Flyway.configure().dataSource(data).target("134").load();
            var result = migration.migrate();
            assertEquals("134", migration.info().current().getVersion().getVersion());
            if (upgrade) {
                assertEquals(1, result.migrationsExecuted);
                assertEquals(old, db.queryForObject("SELECT handle_remark FROM report WHERE reporter_id=1", String.class));
                assertEquals("原说明", db.queryForObject("SELECT remark FROM report WHERE reporter_id=1", String.class));
                assertNull(db.queryForObject("SELECT handle_remark FROM report WHERE reporter_id=2", String.class));
            }
            migration.validate();
            assertEquals(0, migration.migrate().migrationsExecuted);
            assertEquals(500, capacity(db, "report", "handle_remark"));
            assertEquals(255, capacity(db, "report", "remark"));
            assertEquals(500, capacity(db, "report_resolution", "remark"));
            assertEquals(500, capacity(db, "post_management_history", "reason"));
            assertEquals(255, capacity(db, "comment_management_history", "reason"));
            assertEquals(1, db.queryForObject("""
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema=DATABASE() AND table_name='report' AND column_name='handle_remark'
                      AND is_nullable='YES' AND column_default IS NULL AND column_comment='处理备注'
                      AND data_type='varchar' AND character_set_name='utf8mb4'
                      AND collation_name='utf8mb4_0900_ai_ci'
                    """, Integer.class));

            String full = "😀".repeat(500);
            db.update("INSERT INTO report(reporter_id,target_type,target_id,reason,status,handle_remark) VALUES(3,1,33,5,2,?)", full);
            assertEquals(full, db.queryForObject("SELECT handle_remark FROM report WHERE reporter_id=3", String.class));
            assertThrows(DataIntegrityViolationException.class, () ->
                    db.update("UPDATE report SET handle_remark=? WHERE reporter_id=3", full + "字"));
            assertEquals(full, db.queryForObject("SELECT handle_remark FROM report WHERE reporter_id=3", String.class));
        }
    }

    private static int capacity(JdbcTemplate db, String table, String column) {
        return db.queryForObject("""
                SELECT character_maximum_length FROM information_schema.columns
                WHERE table_schema=DATABASE() AND table_name=? AND column_name=?
                """, Integer.class, table, column);
    }
}
