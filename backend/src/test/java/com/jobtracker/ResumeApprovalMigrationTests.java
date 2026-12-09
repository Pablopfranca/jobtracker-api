package com.jobtracker;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.DriverManager;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

class ResumeApprovalMigrationTests {
    @Test
    void approvesPreviouslySavedVersionsAndPreservesExistingApprovalDates() throws Exception {
        try (var connection = DriverManager.getConnection("jdbc:h2:mem:resume_approval_migration");
                var statement = connection.createStatement()) {
            statement.execute(
                    "CREATE TABLE resume_versions (id BIGINT, created_at TIMESTAMP, approved_at TIMESTAMP)");
            statement.execute(
                    "INSERT INTO resume_versions VALUES (1, TIMESTAMP '2026-12-01 10:00:00', NULL), (2, TIMESTAMP '2026-12-01 10:00:00', TIMESTAMP '2026-12-02 11:00:00')");
            ScriptUtils.executeSqlScript(
                    connection,
                    new ClassPathResource("db/migration/V14__approve_saved_resume_versions.sql"));
            try (var result =
                    statement.executeQuery(
                            "SELECT id, approved_at FROM resume_versions ORDER BY id")) {
                assertTrue(result.next());
                assertEquals(
                        java.sql.Timestamp.valueOf("2026-12-01 10:00:00"),
                        result.getTimestamp("approved_at"));
                assertTrue(result.next());
                assertEquals(
                        java.sql.Timestamp.valueOf("2026-12-02 11:00:00"),
                        result.getTimestamp("approved_at"));
            }
        }
    }
}
