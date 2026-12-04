package com.jobtracker;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class StageMigrationTests {
    @Test
    void consolidatesDefaultStagesAndPreservesLegacyApplicationsAndHistory() {
        String url =
                "jdbc:h2:mem:migration_"
                        + UUID.randomUUID()
                        + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE";
        Flyway.configure().dataSource(url, "sa", "").target("5").load().migrate();
        var jdbc = new JdbcTemplate(new DriverManagerDataSource(url, "sa", ""));
        jdbc.update(
                "insert into users (name, email, password, role, created_at) values ('One', 'one@test.com', 'hash', 'USER', CURRENT_TIMESTAMP), ('Two', 'two@test.com', 'hash', 'USER', CURRENT_TIMESTAMP)");
        jdbc.update(
                "insert into companies (name, normalized_name, approval_status, created_by, created_at, updated_at) values ('Company', 'company', 'APPROVED', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
        jdbc.update(
                "insert into application_stages (user_id, name, position, color, is_final, is_active, created_at) values (1, 'Aguardando Resposta', 0, '#64748b', false, true, CURRENT_TIMESTAMP), (2, 'Aguardando Resposta', 0, '#64748b', false, true, CURRENT_TIMESTAMP), (1, 'Etapa antiga', 1, '#2563eb', false, true, CURRENT_TIMESTAMP)");
        jdbc.update(
                "insert into job_applications (user_id, company_id, stage_id, job_title, applied_at, created_at, updated_at) values (1, 1, 1, 'First', CURRENT_DATE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP), (2, 1, 2, 'Second', CURRENT_DATE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP), (1, 1, 3, 'Legacy', CURRENT_DATE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
        jdbc.update(
                "insert into application_history (application_id, previous_stage_id, new_stage_id, changed_by, changed_at) values (1, null, 1, 1, CURRENT_TIMESTAMP), (3, 1, 3, 1, CURRENT_TIMESTAMP)");

        var flyway = Flyway.configure().dataSource(url, "sa", "").load();
        flyway.migrate();
        flyway.migrate();

        assertEquals(
                6,
                jdbc.queryForObject(
                        "select count(*) from application_stages where system_key is not null and is_active = true",
                        Integer.class));
        Long initial =
                jdbc.queryForObject(
                        "select id from application_stages where system_key = 'WAITING_RESPONSE'",
                        Long.class);
        assertEquals(
                initial,
                jdbc.queryForObject(
                        "select stage_id from job_applications where id = 1", Long.class));
        assertEquals(
                initial,
                jdbc.queryForObject(
                        "select stage_id from job_applications where id = 2", Long.class));
        assertEquals(
                initial,
                jdbc.queryForObject(
                        "select new_stage_id from application_history where application_id = 1",
                        Long.class));
        assertEquals(
                initial,
                jdbc.queryForObject(
                        "select previous_stage_id from application_history where application_id = 3",
                        Long.class));
        assertEquals(
                3L,
                jdbc.queryForObject(
                        "select stage_id from job_applications where id = 3", Long.class));
        assertEquals(
                3L,
                jdbc.queryForObject(
                        "select new_stage_id from application_history where application_id = 3",
                        Long.class));
        assertFalse(
                jdbc.queryForObject(
                        "select is_active from application_stages where id = 3", Boolean.class));
        assertEquals(
                0,
                jdbc.queryForObject(
                        "select count(*) from information_schema.columns where table_name = 'application_stages' and column_name = 'user_id'",
                        Integer.class));
    }

    @Test
    void renamesInitialStageInExistingCatalogWithoutChangingApplicationAndHistoryReferences() {
        String url =
                "jdbc:h2:mem:rename_"
                        + UUID.randomUUID()
                        + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE";
        Flyway.configure().dataSource(url, "sa", "").target("6").load().migrate();
        var jdbc = new JdbcTemplate(new DriverManagerDataSource(url, "sa", ""));
        Long initial =
                jdbc.queryForObject(
                        "select id from application_stages where system_key = 'WAITING_RESPONSE'",
                        Long.class);
        jdbc.update(
                "insert into users (name, email, password, role, created_at) values ('One', 'one@test.com', 'hash', 'USER', CURRENT_TIMESTAMP)");
        jdbc.update(
                "insert into companies (name, normalized_name, approval_status, created_by, created_at, updated_at) values ('Company', 'company', 'APPROVED', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
        jdbc.update(
                "insert into job_applications (user_id, company_id, stage_id, job_title, applied_at, created_at, updated_at) values (1, 1, ?, 'Existing', CURRENT_DATE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                initial);
        jdbc.update(
                "insert into application_history (application_id, previous_stage_id, new_stage_id, changed_by, changed_at) values (1, ?, ?, 1, CURRENT_TIMESTAMP)",
                initial,
                initial);

        var flyway = Flyway.configure().dataSource(url, "sa", "").load();
        flyway.migrate();
        flyway.migrate();

        assertEquals(
                6, jdbc.queryForObject("select count(*) from application_stages", Integer.class));
        assertEquals(
                "Candidatura Enviada",
                jdbc.queryForObject(
                        "select name from application_stages where id = ?", String.class, initial));
        assertEquals(
                0,
                jdbc.queryForObject(
                        "select count(*) from application_stages where name = 'Aguardando Resposta'",
                        Integer.class));
        assertEquals(
                initial,
                jdbc.queryForObject(
                        "select stage_id from job_applications where id = 1", Long.class));
        assertEquals(
                initial,
                jdbc.queryForObject(
                        "select previous_stage_id from application_history where application_id = 1",
                        Long.class));
        assertEquals(
                initial,
                jdbc.queryForObject(
                        "select new_stage_id from application_history where application_id = 1",
                        Long.class));
        assertEquals(
                "Candidatura Enviada",
                jdbc.queryForObject(
                        "select s.name from application_history h join application_stages s on s.id = h.new_stage_id where h.application_id = 1",
                        String.class));
        assertEquals(
                0,
                jdbc.queryForObject(
                        "select position from application_stages where id = ?",
                        Integer.class,
                        initial));
        assertTrue(
                jdbc.queryForObject(
                        "select is_active from application_stages where id = ?",
                        Boolean.class,
                        initial));
        assertFalse(
                jdbc.queryForObject(
                        "select is_final from application_stages where id = ?",
                        Boolean.class,
                        initial));
    }
}
