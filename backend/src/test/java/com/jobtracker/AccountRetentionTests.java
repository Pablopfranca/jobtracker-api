package com.jobtracker;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobtracker.service.RetentionService;
import com.jobtracker.service.TestEmailSender;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
class AccountRetentionTests {
    private static final String PASSWORD = "Password123!";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired RetentionService retention;
    @SpyBean TestEmailSender emailSender;

    @Test
    void exportContainsOnlyTheHolderDataAndRequiresPassword() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        String token = register(email);
        String other = register(UUID.randomUUID() + "@example.com");
        long companyId = createCompany(token, "Empresa " + UUID.randomUUID());
        long applicationId = createApplication(token, companyId, "Cargo Exportado");
        request(
                post("/api/applications/" + applicationId + "/notes"),
                token,
                Map.of("content", "Observação exportada"),
                201);
        createApplication(
                other, createCompany(other, "Empresa Alheia " + UUID.randomUUID()), "Cargo Alheio");

        request(post("/api/auth/me/export"), token, Map.of("password", "Senha errada"), 400);
        request(post("/api/auth/me/export"), token, Map.of("password", " "), 400);
        perform(post("/api/auth/me/export"), null, Map.of("password", PASSWORD))
                .andExpect(status().isUnauthorized());

        ResultActions exported =
                perform(post("/api/auth/me/export"), token, Map.of("password", PASSWORD))
                        .andExpect(status().isOk())
                        .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/zip"))
                        .andExpect(
                                header().string(
                                                HttpHeaders.CACHE_CONTROL,
                                                containsString("no-store")))
                        .andExpect(
                                header().string(
                                                HttpHeaders.CONTENT_DISPOSITION,
                                                containsString("attachment")));
        Map<String, String> files =
                unzip(exported.andReturn().getResponse().getContentAsByteArray());

        assertTrue(
                files.keySet()
                        .containsAll(
                                List.of(
                                        "dados.json",
                                        "candidaturas.csv",
                                        "historico.csv",
                                        "observacoes.csv",
                                        "empresas.csv",
                                        "LEIA-ME.txt")));
        assertTrue(files.get("dados.json").contains("Cargo Exportado"));
        assertTrue(files.get("dados.json").contains(email));
        assertTrue(files.get("candidaturas.csv").contains("Cargo Exportado"));
        assertTrue(files.get("observacoes.csv").contains("Observação exportada"));
        assertTrue(files.values().stream().noneMatch(text -> text.contains("Cargo Alheio")));
        assertTrue(files.values().stream().noneMatch(text -> text.contains("Empresa Alheia")));
        assertFalse(files.get("dados.json").contains("$2a$"));
    }

    @Test
    void accountDeletionRequiresPasswordAndWordThenBlocksAccessUntilCancelled() throws Exception {
        emailSender.clear();
        String email = UUID.randomUUID() + "@example.com";
        String token = register(email);

        request(
                delete("/api/auth/me"),
                token,
                Map.of("password", PASSWORD, "confirmation", "excluir"),
                400);
        request(
                delete("/api/auth/me"),
                token,
                Map.of("password", "Senha errada", "confirmation", "EXCLUIR"),
                400);
        request(delete("/api/auth/me"), token, Map.of("password", PASSWORD), 400);
        assertEquals(0, emailSender.getSentEmails().size());

        JsonNode accepted =
                request(
                        delete("/api/auth/me"),
                        token,
                        Map.of("password", PASSWORD, "confirmation", "EXCLUIR"),
                        202);
        assertTrue(accepted.get("message").asText().contains("30 dias"));
        assertTrue(lastEmailText().contains("/cancelar-exclusao?token="));
        String cancelToken = lastToken();

        request(get("/api/auth/me"), token, null, 401);
        request(post("/api/auth/login"), null, Map.of("email", email, "password", PASSWORD), 409);
        request(post("/api/auth/password-reset/request"), null, Map.of("email", email), 200);
        assertEquals(1, emailSender.getSentEmails().size());

        request(post("/api/auth/me/deletion/cancel"), null, Map.of("token", "token-invalido"), 400);
        request(post("/api/auth/me/deletion/cancel"), null, Map.of("token", cancelToken), 200);
        request(post("/api/auth/login"), null, Map.of("email", email, "password", PASSWORD), 200);
        request(post("/api/auth/me/deletion/cancel"), null, Map.of("token", cancelToken), 400);
    }

    @Test
    void cancelIsRejectedAfterTheGracePeriod() throws Exception {
        emailSender.clear();
        String email = UUID.randomUUID() + "@example.com";
        String token = register(email);
        request(
                delete("/api/auth/me"),
                token,
                Map.of("password", PASSWORD, "confirmation", "EXCLUIR"),
                202);
        String cancelToken = lastToken();

        jdbc.update(
                "update users set deletion_requested_at = ? where email = ?",
                LocalDateTime.now().minusDays(31),
                email);

        request(post("/api/auth/me/deletion/cancel"), null, Map.of("token", cancelToken), 400);
    }

    @Test
    void lastActiveSuperAdminCannotRequestAccountDeletion() throws Exception {
        String adminToken =
                request(
                                post("/api/auth/login"),
                                null,
                                Map.of("email", "admin@jobtracker.local", "password", "Admin123!"),
                                200)
                        .get("token")
                        .asText();

        request(
                delete("/api/auth/me"),
                adminToken,
                Map.of("password", "Admin123!", "confirmation", "EXCLUIR"),
                409);
        request(
                post("/api/auth/login"),
                null,
                Map.of("email", "admin@jobtracker.local", "password", "Admin123!"),
                200);
    }

    @Test
    void retentionErasesExpiredAccountAndKeepsApprovedCompanyWithoutCreator() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        String token = register(email);
        String other = register(UUID.randomUUID() + "@example.com");
        long userId = userId(email);
        long approvedCompanyId = createCompany(token, "Empresa Aprovada " + UUID.randomUUID());
        jdbc.update(
                "update companies set approval_status = 'APPROVED' where id = ?",
                approvedCompanyId);
        long pendingCompanyId = createCompany(token, "Empresa Pendente " + UUID.randomUUID());
        long ownApplicationId = createApplication(token, approvedCompanyId, "Cargo Removido");
        long otherApplicationId = createApplication(other, approvedCompanyId, "Cargo Preservado");

        request(
                delete("/api/auth/me"),
                token,
                Map.of("password", PASSWORD, "confirmation", "EXCLUIR"),
                202);
        jdbc.update(
                "update users set deletion_requested_at = ? where id = ?",
                LocalDateTime.now().minusDays(31),
                userId);
        retention.runAt(LocalDateTime.now());

        assertEquals(0, count("select count(*) from users where id = ?", userId));
        assertEquals(
                0, count("select count(*) from job_applications where id = ?", ownApplicationId));
        assertEquals(0, count("select count(*) from companies where id = ?", pendingCompanyId));
        assertEquals(1, count("select count(*) from companies where id = ?", approvedCompanyId));
        assertNull(
                jdbc.queryForObject(
                        "select created_by from companies where id = ?",
                        Long.class,
                        approvedCompanyId));
        assertEquals(
                1, count("select count(*) from job_applications where id = ?", otherApplicationId));
        assertEquals(1, count("select count(*) from account_erasures where user_id = ?", userId));

        jdbc.update(
                "update account_erasures set erased_at = ? where user_id = ?",
                LocalDateTime.now().minusDays(91),
                userId);
        retention.runAt(LocalDateTime.now());
        assertEquals(0, count("select count(*) from account_erasures where user_id = ?", userId));
    }

    @Test
    void erasureIsReappliedWhenABackupRestoresTheAccount() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        String token = register(email);
        long userId = userId(email);
        request(
                delete("/api/auth/me"),
                token,
                Map.of("password", PASSWORD, "confirmation", "EXCLUIR"),
                202);
        jdbc.update(
                "update users set deletion_requested_at = ? where id = ?",
                LocalDateTime.now().minusDays(31),
                userId);
        retention.runAt(LocalDateTime.now());
        assertEquals(0, count("select count(*) from users where id = ?", userId));

        jdbc.update(
                "insert into users (id, name, email, password, role, created_at) values (?, ?, ?, ?, ?, ?)",
                userId,
                "Restaurado",
                email,
                "hash-restaurado",
                "USER",
                LocalDateTime.now());
        assertEquals(1, count("select count(*) from users where id = ?", userId));

        retention.runAt(LocalDateTime.now());
        assertEquals(0, count("select count(*) from users where id = ?", userId));
        assertEquals(1, count("select count(*) from account_erasures where user_id = ?", userId));
    }

    @Test
    void softDeletedRecordsArePurgedOnlyAfterTheRetentionWindow() throws Exception {
        String token = register(UUID.randomUUID() + "@example.com");
        long companyId = createCompany(token, "Empresa " + UUID.randomUUID());
        long oldApplicationId = createApplication(token, companyId, "Cargo Antigo");
        long recentApplicationId = createApplication(token, companyId, "Cargo Recente");
        request(
                post("/api/applications/" + oldApplicationId + "/notes"),
                token,
                Map.of("content", "Nota antiga"),
                201);
        request(delete("/api/applications/" + oldApplicationId), token, null, 204);
        request(delete("/api/applications/" + recentApplicationId), token, null, 204);
        jdbc.update(
                "update job_applications set deleted_at = ? where id = ?",
                LocalDateTime.now().minusDays(366),
                oldApplicationId);

        long pendingCompanyId = createCompany(token, "Empresa Excluida " + UUID.randomUUID());
        request(delete("/api/companies/" + pendingCompanyId), token, null, 204);
        jdbc.update(
                "update companies set deleted_at = ? where id = ?",
                LocalDateTime.now().minusDays(366),
                pendingCompanyId);

        retention.runAt(LocalDateTime.now());

        assertEquals(
                0, count("select count(*) from job_applications where id = ?", oldApplicationId));
        assertEquals(
                0,
                count(
                        "select count(*) from application_notes where application_id = ?",
                        oldApplicationId));
        assertEquals(
                0,
                count(
                        "select count(*) from application_history where application_id = ?",
                        oldApplicationId));
        assertEquals(
                1,
                count("select count(*) from job_applications where id = ?", recentApplicationId));
        assertEquals(0, count("select count(*) from companies where id = ?", pendingCompanyId));
        assertEquals(1, count("select count(*) from companies where id = ?", companyId));
    }

    @Test
    void expiredRecoveryTokensArePurgedAfterSevenDays() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        register(email);
        long userId = userId(email);
        request(post("/api/auth/password-reset/request"), null, Map.of("email", email), 200);
        assertEquals(
                1, count("select count(*) from password_reset_tokens where user_id = ?", userId));

        jdbc.update(
                "update password_reset_tokens set expires_at = ? where user_id = ?",
                LocalDateTime.now().minusDays(8),
                userId);
        retention.runAt(LocalDateTime.now());

        assertEquals(
                0, count("select count(*) from password_reset_tokens where user_id = ?", userId));
    }

    private String register(String email) throws Exception {
        return request(
                        post("/api/auth/register"),
                        null,
                        Map.of("name", "Test User", "email", email, "password", PASSWORD),
                        201)
                .get("token")
                .asText();
    }

    private long createCompany(String token, String name) throws Exception {
        return request(post("/api/companies"), token, Map.of("name", name), 201).get("id").asLong();
    }

    private long createApplication(String token, long companyId, String jobTitle) throws Exception {
        long stageId = request(get("/api/stages"), token, null, 200).get(0).get("id").asLong();
        Map<String, Object> payload =
                Map.of(
                        "companyId",
                        companyId,
                        "stageId",
                        stageId,
                        "jobTitle",
                        jobTitle,
                        "appliedAt",
                        "2026-11-05");
        return request(post("/api/applications"), token, payload, 201).get("id").asLong();
    }

    private long userId(String email) {
        return jdbc.queryForObject("select id from users where email = ?", Long.class, email);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private String lastEmailText() {
        var sent = emailSender.getSentEmails();
        return sent.get(sent.size() - 1).text();
    }

    private String lastToken() {
        return lastEmailText().replaceFirst("^.*token=", "");
    }

    private Map<String, String> unzip(byte[] archive) throws Exception {
        var files = new HashMap<String, String>();
        try (var zip =
                new ZipInputStream(new ByteArrayInputStream(archive), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                files.put(entry.getName(), new String(zip.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return files;
    }

    private ResultActions perform(MockHttpServletRequestBuilder builder, String token, Object body)
            throws Exception {
        builder.with(randomAddress());
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (body != null)
            builder.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsBytes(body));
        return mvc.perform(builder);
    }

    private JsonNode request(
            MockHttpServletRequestBuilder builder, String token, Object body, int status)
            throws Exception {
        return mapper.readTree(
                perform(builder, token, body)
                        .andExpect(status().is(status))
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    private RequestPostProcessor randomAddress() {
        String address =
                "10.1."
                        + ThreadLocalRandom.current().nextInt(255)
                        + "."
                        + ThreadLocalRandom.current().nextInt(255);
        return request -> {
            request.setRemoteAddr(address);
            return request;
        };
    }
}
