package com.jobtracker;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobtracker.service.TestEmailSender;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
class ApiRegressionTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @SpyBean TestEmailSender emailSender;

    @Test
    void sharesStagesAndRestrictsModerationToAdmin() throws Exception {
        String token = register(UUID.randomUUID() + "@example.com");
        String other = register(UUID.randomUUID() + "@example.com");
        JsonNode stages = request(get("/api/stages"), token, null, 200);
        assertEquals(6, stages.size());
        assertEquals(stages, request(get("/api/stages"), other, null, 200));
        String[] names = {
            "Candidatura Enviada",
            "Entrevista com RH",
            "Entrevista Técnica",
            "Teste Técnico",
            "Envio de documentação para contratação",
            "Encerrada"
        };
        for (int index = 0; index < names.length; index++) {
            assertEquals(names[index], stages.get(index).get("name").asText());
            assertEquals(index, stages.get(index).get("position").asInt());
            assertEquals(index == 5, stages.get(index).get("isFinal").asBoolean());
        }
        long stageId = stages.get(3).get("id").asLong();
        String adminPath = "/api/admin/stages/" + stageId;
        var edited =
                Map.of(
                        "name",
                        "Teste Técnico atualizado",
                        "position",
                        3,
                        "color",
                        "#123456",
                        "isFinal",
                        false);
        request(get("/api/admin/stages"), token, null, 403);
        request(put(adminPath), token, edited, 403);
        mvc.perform(patch(adminPath + "/deactivate").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mvc.perform(patch(adminPath + "/activate").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        request(
                patch("/api/admin/stages/reorder"),
                token,
                Map.of("stageIds", java.util.List.of(stageId)),
                403);
        request(post("/api/stages"), token, edited, 403);
        request(put("/api/stages/" + stageId), token, edited, 403);
        mvc.perform(delete("/api/stages/" + stageId).header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        request(
                patch("/api/stages/reorder"),
                token,
                Map.of("stageIds", java.util.List.of(stageId)),
                403);
        String admin =
                request(
                                post("/api/auth/login"),
                                null,
                                Map.of("email", "admin@jobtracker.local", "password", "Admin123!"),
                                200)
                        .get("token")
                        .asText();
        JsonNode company =
                request(post("/api/companies"), token, Map.of("name", "Shared stages test"), 201);
        var payload =
                new java.util.HashMap<String, Object>(
                        Map.of(
                                "companyId",
                                company.get("id").asLong(),
                                "jobTitle",
                                "Developer",
                                "appliedAt",
                                "2026-12-02"));
        JsonNode application = request(post("/api/applications"), token, payload, 201);
        assertEquals("Candidatura Enviada", application.get("stageName").asText());
        payload.put("stageId", stages.get(5).get("id").asLong());
        assertEquals(
                "Candidatura Enviada",
                request(post("/api/applications"), token, payload, 201).get("stageName").asText());
        String appPath = "/api/applications/" + application.get("id").asLong();
        payload.put("stageId", stageId);
        request(put(appPath), token, payload, 200);
        payload.remove("stageId");
        assertEquals(stageId, request(put(appPath), token, payload, 200).get("stageId").asLong());
        payload.put("stageId", stageId);
        try {
            request(put(adminPath), admin, edited, 200);
            assertEquals(
                    "Teste Técnico atualizado",
                    request(get("/api/stages/" + stageId), other, null, 200).get("name").asText());
            mvc.perform(patch(adminPath + "/deactivate").header("Authorization", "Bearer " + admin))
                    .andExpect(status().isNoContent());
            assertEquals(5, request(get("/api/stages"), other, null, 200).size());
            assertEquals(6, request(get("/api/admin/stages"), admin, null, 200).size());
            assertEquals(
                    "Teste Técnico atualizado",
                    request(get(appPath), token, null, 200).get("stageName").asText());
            request(put(appPath), token, payload, 200);
            request(
                    patch(
                            "/api/applications/"
                                    + request(post("/api/applications"), token, payload, 201)
                                            .get("id")
                                    + "/stage"),
                    token,
                    Map.of("stageId", stageId),
                    400);
            mvc.perform(
                            patch("/api/admin/stages/" + stages.get(0).get("id") + "/deactivate")
                                    .header("Authorization", "Bearer " + admin))
                    .andExpect(status().isConflict());
        } finally {
            mvc.perform(patch(adminPath + "/activate").header("Authorization", "Bearer " + admin))
                    .andExpect(status().isNoContent());
            request(
                    put(adminPath),
                    admin,
                    Map.of(
                            "name",
                            "Teste Técnico",
                            "position",
                            3,
                            "color",
                            "#d97706",
                            "isFinal",
                            false),
                    200);
        }
    }

    @Test
    void adminKeepsInitialAndFinalRulesAndReordersSharedCatalog() throws Exception {
        String admin =
                request(
                                post("/api/auth/login"),
                                null,
                                Map.of("email", "admin@jobtracker.local", "password", "Admin123!"),
                                200)
                        .get("token")
                        .asText();
        JsonNode catalog = request(get("/api/admin/stages"), admin, null, 200);
        long initial = catalog.get(0).get("id").asLong();
        long closed = catalog.get(5).get("id").asLong();
        long technical = catalog.get(3).get("id").asLong();
        request(
                put("/api/admin/stages/" + initial),
                admin,
                Map.of(
                        "name",
                        "Candidatura Enviada",
                        "position",
                        0,
                        "color",
                        "#64748b",
                        "isFinal",
                        true),
                400);
        request(
                put("/api/admin/stages/" + initial),
                admin,
                Map.of(
                        "name",
                        "Candidatura Enviada",
                        "position",
                        1,
                        "color",
                        "#64748b",
                        "isFinal",
                        false),
                400);
        request(
                put("/api/admin/stages/" + closed),
                admin,
                Map.of("name", "Encerrada", "position", 5, "color", "#16a34a", "isFinal", false),
                400);
        request(
                put("/api/admin/stages/" + technical),
                admin,
                Map.of("name", "Encerrada", "position", 3, "color", "#d97706", "isFinal", false),
                409);
        var ids = new java.util.ArrayList<Long>();
        catalog.forEach(stage -> ids.add(stage.get("id").asLong()));
        var invalid = new java.util.ArrayList<>(ids);
        java.util.Collections.swap(invalid, 0, 1);
        request(patch("/api/admin/stages/reorder"), admin, Map.of("stageIds", invalid), 400);
        try {
            request(
                    put("/api/admin/stages/" + technical),
                    admin,
                    Map.of(
                            "name",
                            "Teste Técnico",
                            "position",
                            2,
                            "color",
                            "#d97706",
                            "isFinal",
                            false),
                    200);
            JsonNode reordered = request(get("/api/stages"), admin, null, 200);
            assertEquals(technical, reordered.get(2).get("id").asLong());
            for (int index = 0; index < reordered.size(); index++) {
                assertEquals(index, reordered.get(index).get("position").asInt());
            }
        } finally {
            mvc.perform(
                            patch("/api/admin/stages/reorder")
                                    .header("Authorization", "Bearer " + admin)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(mapper.writeValueAsBytes(Map.of("stageIds", ids))))
                    .andExpect(status().isNoContent());
        }
    }

    @Test
    void passwordResetRequestsStayGenericAndPerAccountLimitDoesNotEnumerateUsers()
            throws Exception {
        emailSender.clear();
        String registeredEmail = UUID.randomUUID() + "@example.com";
        register(registeredEmail);

        for (int index = 0; index < 5; index++) {
            requestPasswordResetFrom(registeredEmail, "198.51.100." + (index + 1))
                    .andExpect(status().isOk());
        }
        String registeredResponse =
                requestPasswordResetFrom(registeredEmail, "198.51.100.20")
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String unknownResponse =
                requestPasswordResetFrom(UUID.randomUUID() + "@example.com", "198.51.100.21")
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        assertEquals(registeredResponse, unknownResponse);
        assertEquals(5, emailSender.getSentEmails().size());
    }

    @Test
    void rateLimitsInvalidAccountConfirmationAttemptsBySource() throws Exception {
        String remoteAddress = "203.0.113." + (1 + new java.util.Random().nextInt(254));
        for (int attempt = 0; attempt < 15; attempt++) {
            mvc.perform(
                            post("/api/auth/password-reset/confirm")
                                    .with(remoteAddress(remoteAddress))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(
                                            mapper.writeValueAsBytes(
                                                    Map.of(
                                                            "token",
                                                            "invalid-token",
                                                            "newPassword",
                                                            "Password123!"))))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(
                        post("/api/auth/password-reset/confirm")
                                .with(remoteAddress(remoteAddress))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsBytes(
                                                Map.of(
                                                        "token",
                                                        "invalid-token",
                                                        "newPassword",
                                                        "Password123!"))))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void failedRecoveryEmailKeepsGenericResponseAndInvalidatesUnsentToken() throws Exception {
        emailSender.clear();
        String email = UUID.randomUUID() + "@example.com";
        register(email);
        doThrow(new MailSendException("SMTP unavailable"))
                .when(emailSender)
                .send(eq(email), anyString(), anyString());

        String response =
                requestPasswordResetFrom(email, "192.0.2.55")
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String unknownResponse =
                requestPasswordResetFrom(UUID.randomUUID() + "@example.com", "192.0.2.56")
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        assertEquals(response, unknownResponse);
        assertEquals(
                1,
                jdbc.queryForObject(
                        "select count(*) from password_reset_tokens t join users u "
                                + "on t.user_id = u.id where u.email = ? and t.used_at is not null",
                        Integer.class,
                        email));
        verify(emailSender, times(3)).send(eq(email), anyString(), anyString());
        reset(emailSender);
    }

    @Test
    void maintainsNamePasswordResetAndVerifiedEmailChange() throws Exception {
        emailSender.clear();
        String email = UUID.randomUUID() + "@example.com";
        String token = register(email);

        JsonNode named =
                request(put("/api/auth/me/name"), token, Map.of("name", "Nome Atualizado"), 200);
        assertEquals("Nome Atualizado", named.get("name").asText());

        request(post("/api/auth/password-reset/request"), null, Map.of("email", email), 200);
        String resetToken =
                emailSender
                        .getSentEmails()
                        .get(emailSender.getSentEmails().size() - 1)
                        .text()
                        .replaceFirst("^.*token=", "");
        request(
                post("/api/auth/password-reset/confirm"),
                null,
                Map.of("token", resetToken, "newPassword", "NovaSenha123!"),
                200);
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
        request(
                post("/api/auth/login"),
                null,
                Map.of("email", email, "password", "NovaSenha123!"),
                200);
        request(
                post("/api/auth/password-reset/confirm"),
                null,
                Map.of("token", resetToken, "newPassword", "OutraSenha123!"),
                400);

        String newEmail = UUID.randomUUID() + "@example.com";
        String activeToken =
                request(
                                post("/api/auth/login"),
                                null,
                                Map.of("email", email, "password", "NovaSenha123!"),
                                200)
                        .get("token")
                        .asText();
        request(post("/api/auth/me/email/request"), activeToken, Map.of("email", newEmail), 200);
        assertEquals(
                email, request(get("/api/auth/me"), activeToken, null, 200).get("email").asText());
        String emailToken =
                emailSender
                        .getSentEmails()
                        .get(emailSender.getSentEmails().size() - 1)
                        .text()
                        .replaceFirst("^.*token=", "");
        JsonNode changed =
                request(post("/api/auth/me/email/confirm"), null, Map.of("token", emailToken), 200);
        assertEquals(newEmail, changed.get("email").asText());
        request(
                post("/api/auth/login"),
                null,
                Map.of("email", newEmail, "password", "NovaSenha123!"),
                200);
        request(post("/api/auth/me/email/confirm"), null, Map.of("token", emailToken), 400);
    }

    @Test
    void accountMaintenanceEmailsLinkToLocalhostFrontend() throws Exception {
        emailSender.clear();
        String email = UUID.randomUUID() + "@example.com";
        String token = register(email);

        request(post("/api/auth/password-reset/request"), null, Map.of("email", email), 200);
        assertTrue(
                emailSender
                        .getSentEmails()
                        .get(0)
                        .text()
                        .startsWith(
                                "Redefina sua senha pelo link: "
                                        + "http://localhost:4200/redefinir-senha?token="));

        String newEmail = UUID.randomUUID() + "@example.com";
        request(post("/api/auth/me/email/request"), token, Map.of("email", newEmail), 200);
        assertTrue(
                emailSender
                        .getSentEmails()
                        .get(1)
                        .text()
                        .startsWith(
                                "Confirme o novo e-mail pelo link: "
                                        + "http://localhost:4200/confirmar-email?token="));
    }

    @Test
    void returnsClearUnauthorizedResponsesForInvalidCredentialsAndTokens() throws Exception {
        mvc.perform(
                        post("/api/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsBytes(
                                                Map.of(
                                                        "email",
                                                        "admin@jobtracker.local",
                                                        "password",
                                                        "WrongPassword123!"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("error").value("E-mail ou senha inválidos."));

        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void savesProfileImageForTheAuthenticatedUserAndPreservesItAcrossLogins() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        String token = register(email);
        String outsider = register(UUID.randomUUID() + "@example.com");
        String path = "/api/auth/me/profile-image";
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        mvc.perform(
                        put(path)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"image\":\"test\"}"))
                .andExpect(status().isUnauthorized());

        String image = pngImage(32, 32);
        JsonNode updated = request(put(path), token, Map.of("image", image), 200);
        assertEquals(image, updated.get("profileImage").asText());
        assertEquals(email, updated.get("email").asText());
        assertEquals(
                image, request(get("/api/auth/me"), token, null, 200).get("profileImage").asText());
        assertTrue(request(get("/api/auth/me"), outsider, null, 200).get("profileImage").isNull());

        JsonNode login =
                request(
                        post("/api/auth/login"),
                        null,
                        Map.of("email", email, "password", "Password123!"),
                        200);
        assertEquals(image, login.get("profileImage").asText());
        request(put(path), token, Map.of("image", "data:image/svg+xml;base64,PHN2Zz4="), 400);
        request(put(path), token, Map.of("image", "data:image/png;base64,invalid"), 400);
        request(put(path), token, Map.of("image", "data:image/png;base64,dGV4dA=="), 400);
        request(put(path), token, Map.of("image", image.replace("image/png", "image/jpeg")), 400);
        request(put(path), token, Map.of("image", pngImage(1025, 1)), 400);
        request(put(path), token, Map.of("image", "A".repeat(700001)), 400);
        assertEquals(
                image, request(get("/api/auth/me"), token, null, 200).get("profileImage").asText());
    }

    private String pngImage(int width, int height) throws Exception {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", output);
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(output.toByteArray());
    }

    @Test
    void editsViewsAndSoftDeletesRecordsWhilePreservingHistoryAndOwnership() throws Exception {
        String token = register(UUID.randomUUID() + "@example.com");
        String outsider = register(UUID.randomUUID() + "@example.com");
        JsonNode company =
                request(post("/api/companies"), token, Map.of("name", "Original company"), 201);
        long companyId = company.get("id").asLong();
        String companyPath = "/api/companies/" + companyId;
        request(put(companyPath), outsider, Map.of("name", "Unauthorized"), 403);
        JsonNode editedCompany =
                request(
                        put(companyPath),
                        token,
                        Map.of(
                                "name",
                                "Updated company",
                                "cnpj",
                                "12345678000199",
                                "description",
                                "Company description"),
                        200);
        assertEquals("Updated company", editedCompany.get("name").asText());
        assertEquals(
                "Company description",
                request(get(companyPath), token, null, 200).get("description").asText());

        JsonNode stage = request(get("/api/stages"), token, null, 200).get(1);
        long stageId = stage.get("id").asLong();
        String stagePath = "/api/stages/" + stageId;
        request(get(stagePath), outsider, null, 200);

        var payload =
                new java.util.HashMap<String, Object>(
                        Map.of(
                                "companyId",
                                companyId,
                                "stageId",
                                stageId,
                                "jobTitle",
                                "Developer",
                                "salary",
                                12500,
                                "jobUrl",
                                "https://example.com/job",
                                "description",
                                "Details",
                                "appliedAt",
                                "2026-11-13"));
        JsonNode app = request(post("/api/applications"), token, payload, 201);
        long appId = app.get("id").asLong();
        String appPath = "/api/applications/" + appId;
        request(post(appPath + "/notes"), token, Map.of("content", "Keep this note"), 201);
        payload.put("jobTitle", "Senior Developer");
        payload.put("salary", 15000);
        request(put(appPath), outsider, payload, 403);
        request(put(appPath), token, payload, 200);
        assertEquals(
                "Senior Developer",
                request(get(appPath), token, null, 200).get("jobTitle").asText());

        mvc.perform(delete(companyPath).header("Authorization", "Bearer " + outsider))
                .andExpect(status().isForbidden());
        mvc.perform(delete(stagePath).header("Authorization", "Bearer " + outsider))
                .andExpect(status().isForbidden());
        mvc.perform(delete(appPath).header("Authorization", "Bearer " + outsider))
                .andExpect(status().isForbidden());
        mvc.perform(delete(companyPath).header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
        mvc.perform(delete(stagePath).header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        request(get(companyPath), token, null, 404);
        request(get(stagePath), token, null, 200);
        request(put(companyPath), token, Map.of("name", "Deleted"), 404);
        request(
                put(stagePath),
                token,
                Map.of("name", "Deleted", "position", 0, "color", "blue"),
                403);
        for (JsonNode visible : request(get("/api/companies"), token, null, 200)) {
            assertNotEquals(companyId, visible.get("id").asLong());
        }
        assertEquals(6, request(get("/api/stages"), token, null, 200).size());
        request(post("/api/applications"), token, payload, 404);
        // Existing applications can still be viewed and edited with their historical links.
        assertEquals(
                "Updated company",
                request(get(appPath), token, null, 200).get("companyName").asText());
        assertEquals(15000, request(put(appPath), token, payload, 200).get("salary").asInt());

        mvc.perform(delete(appPath).header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
        request(get(appPath), token, null, 404);
        request(put(appPath), token, payload, 404);
        request(get(appPath + "/history"), token, null, 404);
        request(get(appPath + "/notes"), token, null, 404);
        request(post(appPath + "/notes"), token, Map.of("content", "Hidden"), 404);
        assertEquals(0, request(get("/api/applications"), token, null, 200).size());
        JsonNode summary = request(get("/api/dashboard/summary"), token, null, 200);
        assertEquals(0, summary.get("totalApplications").asInt());
        assertEquals(0, summary.get("finalApplications").asInt());
        assertEquals(
                1,
                jdbc.queryForObject(
                        "select count(*) from job_applications where id = ? and deleted_at is not null",
                        Integer.class,
                        appId));
        assertEquals(
                1,
                jdbc.queryForObject(
                        "select count(*) from companies where id = ? and deleted_at is not null",
                        Integer.class,
                        companyId));
        assertEquals(
                1,
                jdbc.queryForObject(
                        "select count(*) from application_notes where application_id = ?",
                        Integer.class,
                        appId));
        assertEquals(
                2,
                jdbc.queryForObject(
                        "select count(*) from application_history where application_id = ?",
                        Integer.class,
                        appId));
    }

    @Test
    void preservesRoutesPayloadsJwtAndOwnership() throws Exception {
        mvc.perform(get("/api/applications")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/applications").header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized());

        String email = UUID.randomUUID() + "@example.com";
        String token = register(email);
        JsonNode login =
                request(
                        post("/api/auth/login"),
                        null,
                        Map.of("email", email, "password", "Password123!"),
                        200);
        mvc.perform(
                        get("/api/auth/me")
                                .header("Authorization", "Bearer " + login.get("token").asText()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("email").value(email))
                .andExpect(jsonPath("role").value("USER"));
        request(
                post("/api/stages"),
                token,
                Map.of("name", "", "position", -1, "color", "blue"),
                403);
        JsonNode stage = request(get("/api/stages"), token, null, 200).get(0);
        JsonNode next = request(get("/api/stages"), token, null, 200).get(5);
        JsonNode company =
                request(
                        post("/api/companies"),
                        token,
                        Map.of("name", "Company " + UUID.randomUUID()),
                        201);
        String outsider = register(UUID.randomUUID() + "@example.com");
        request(get("/api/companies/" + company.get("id")), outsider, null, 404);

        JsonNode app =
                request(
                        post("/api/applications"),
                        token,
                        Map.of(
                                "companyId",
                                company.get("id").asLong(),
                                "stageId",
                                stage.get("id").asLong(),
                                "jobTitle",
                                "Developer",
                                "appliedAt",
                                "2026-11-05"),
                        201);
        String path = "/api/applications/" + app.get("id");
        request(get(path), outsider, null, 403);
        request(get("/api/stages"), token, null, 200);
        request(get("/api/companies"), token, null, 200);
        request(get("/api/applications"), token, null, 200);
        request(patch(path + "/stage"), token, Map.of("stageId", next.get("id").asLong()), 200);
        mvc.perform(get(path).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("finalStage").value(true))
                .andExpect(jsonPath("jobTitle").value("Developer"));
        request(post(path + "/notes"), token, Map.of("content", "Interview complete"), 201);
        mvc.perform(get(path + "/notes").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].content").value("Interview complete"));
        mvc.perform(get(path + "/history").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/dashboard/summary").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("totalApplications").value(1))
                .andExpect(jsonPath("activeApplications").value(0))
                .andExpect(jsonPath("finalApplications").value(1));
        mvc.perform(
                        get("/api/dashboard/status-distribution")
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$[?(@.stageName == 'Encerrada')].count")
                                .value(org.hamcrest.Matchers.contains(1)));
    }

    @Test
    void preservesAdminAuthorizationAndCompanyReview() throws Exception {
        String token = register(UUID.randomUUID() + "@example.com");
        JsonNode company =
                request(
                        post("/api/companies"),
                        token,
                        Map.of("name", "Review " + UUID.randomUUID()),
                        201);
        request(get("/api/admin/companies/pending"), token, null, 403);
        String approval = "/api/admin/companies/" + company.get("id") + "/approve";
        request(patch(approval), token, null, 403);
        JsonNode login =
                request(
                        post("/api/auth/login"),
                        null,
                        Map.of("email", "admin@jobtracker.local", "password", "Admin123!"),
                        200);
        String admin = login.get("token").asText();
        request(get("/api/admin/companies/pending"), admin, null, 200);
        mvc.perform(patch(approval).header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("approvalStatus").value("APPROVED"));
        mvc.perform(
                        put("/api/companies/" + company.get("id"))
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsBytes(Map.of("name", "Changed"))))
                .andExpect(status().isConflict());
        mvc.perform(patch(approval).header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict())
                .andExpect(
                        jsonPath("error")
                                .value("Somente empresas pendentes podem ser analisadas."));

        JsonNode rejectedCompany =
                request(
                        post("/api/companies"),
                        token,
                        Map.of("name", "Review rejected " + UUID.randomUUID()),
                        201);
        String rejection = "/api/admin/companies/" + rejectedCompany.get("id") + "/reject";
        request(patch(rejection), token, Map.of("reason", "Unauthorized"), 403);
        JsonNode rejected =
                request(patch(rejection), admin, Map.of("reason", "Cadastro duplicado."), 200);
        assertEquals("REJECTED", rejected.get("approvalStatus").asText());
        assertEquals("Cadastro duplicado.", rejected.get("reviewNotes").asText());
        mvc.perform(
                        patch(rejection)
                                .header("Authorization", "Bearer " + admin)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsBytes(
                                                Map.of("reason", "Outra análise"))))
                .andExpect(status().isConflict())
                .andExpect(
                        jsonPath("error")
                                .value("Somente empresas pendentes podem ser analisadas."));
        mvc.perform(
                        patch("/api/admin/companies/" + rejectedCompany.get("id") + "/reject")
                                .header("Authorization", "Bearer " + admin)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsBytes(Map.of("reason", " "))))
                .andExpect(status().isBadRequest());
        request(
                get("/api/companies/" + company.get("id")),
                register(UUID.randomUUID() + "@example.com"),
                null,
                200);
    }

    @Test
    void changesPasswordKeepsCurrentSessionAndInvalidatesOldTokensAndResetLinks() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        String token = register(email);
        String otherEmail = UUID.randomUUID() + "@example.com";
        String other = register(otherEmail);
        String path = "/api/auth/me/password";
        var change = Map.of("currentPassword", "Password123!", "newPassword", "NovaSenha123!");
        mvc.perform(
                        put(path)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsBytes(change)))
                .andExpect(status().isUnauthorized());
        request(
                put(path),
                token,
                Map.of("currentPassword", "wrong", "newPassword", "NovaSenha123!"),
                400);
        request(
                put(path),
                token,
                Map.of("currentPassword", "Password123!", "newPassword", "short"),
                400);
        request(
                put(path),
                token,
                Map.of("currentPassword", "Password123!", "newPassword", "Password123!"),
                400);
        request(
                put(path),
                token,
                Map.of("currentPassword", "Password123!", "newPassword", "x".repeat(256)),
                400);
        request(post("/api/auth/password-reset/request"), null, Map.of("email", email), 200);
        JsonNode changed = request(put(path), token, change, 200);
        assertEquals("Senha alterada com sucesso.", changed.get("message").asText());
        String renewedToken = changed.get("token").asText();
        assertNotEquals(token, renewedToken);
        request(get("/api/auth/me"), renewedToken, null, 200);
        request(get("/api/applications"), renewedToken, null, 200);
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
        request(get("/api/auth/me"), other, null, 200);
        request(
                post("/api/auth/login"),
                null,
                Map.of("email", email, "password", "Password123!"),
                401);
        String fresh =
                request(
                                post("/api/auth/login"),
                                null,
                                Map.of("email", email, "password", "NovaSenha123!"),
                                200)
                        .get("token")
                        .asText();
        request(get("/api/auth/me"), fresh, null, 200);
        assertEquals(
                0,
                jdbc.queryForObject(
                        "select count(*) from password_reset_tokens t join users u on u.id = t.user_id where u.email = ? and t.used_at is null",
                        Integer.class,
                        email));
    }

    @Test
    void dashboardDistributionKeepsDeactivatedStageAndIgnoresDeletedRecords() throws Exception {
        String token = register(UUID.randomUUID() + "@example.com");
        String admin =
                request(
                                post("/api/auth/login"),
                                null,
                                Map.of("email", "admin@jobtracker.local", "password", "Admin123!"),
                                200)
                        .get("token")
                        .asText();
        long companyId =
                request(
                                post("/api/companies"),
                                token,
                                Map.of("name", "Metricas " + UUID.randomUUID()),
                                201)
                        .get("id")
                        .asLong();
        long deactivatedStage =
                request(get("/api/stages"), token, null, 200).get(3).get("id").asLong();
        String stagePath = "/api/admin/stages/" + deactivatedStage;
        long inDeactivatedStage =
                request(
                                post("/api/applications"),
                                token,
                                Map.of(
                                        "companyId",
                                        companyId,
                                        "jobTitle",
                                        "Vaga em etapa desativada",
                                        "appliedAt",
                                        "2026-12-02"),
                                201)
                        .get("id")
                        .asLong();
        request(
                patch("/api/applications/" + inDeactivatedStage + "/stage"),
                token,
                Map.of("stageId", deactivatedStage),
                200);
        request(
                post("/api/applications"),
                token,
                Map.of(
                        "companyId",
                        companyId,
                        "jobTitle",
                        "Vaga na etapa inicial",
                        "appliedAt",
                        "2026-12-02"),
                201);
        long deleted =
                request(
                                post("/api/applications"),
                                token,
                                Map.of(
                                        "companyId",
                                        companyId,
                                        "jobTitle",
                                        "Vaga excluída",
                                        "appliedAt",
                                        "2026-12-02"),
                                201)
                        .get("id")
                        .asLong();
        mvc.perform(patch(stagePath + "/deactivate").header("Authorization", "Bearer " + admin))
                .andExpect(status().isNoContent());
        try {
            mvc.perform(
                            delete("/api/applications/" + deleted)
                                    .header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());
            JsonNode summary = request(get("/api/dashboard/summary"), token, null, 200);
            assertEquals(2, summary.get("totalApplications").asInt());
            assertEquals(2, summary.get("activeApplications").asInt());
            assertEquals(0, summary.get("finalApplications").asInt());
            int distributed = 0;
            int historical = 0;
            for (JsonNode stage :
                    request(get("/api/dashboard/status-distribution"), token, null, 200)) {
                distributed += stage.get("count").asInt();
                if (stage.get("historical").asBoolean()) {
                    historical += stage.get("count").asInt();
                    assertEquals("Etapa desativada", stage.get("stageName").asText());
                    assertFalse(stage.has("stageId"));
                }
            }
            assertEquals(2, distributed);
            assertEquals(1, historical);
        } finally {
            mvc.perform(patch(stagePath + "/activate").header("Authorization", "Bearer " + admin))
                    .andExpect(status().isNoContent());
        }
    }

    @Test
    void savesStageNotesWithApplicationUpdates() throws Exception {
        String token = register(UUID.randomUUID() + "@example.com");
        long companyId =
                request(post("/api/companies"), token, Map.of("name", "Stage notes company"), 201)
                        .get("id")
                        .asLong();
        JsonNode stages = request(get("/api/stages"), token, null, 200);
        var payload = new java.util.HashMap<String, Object>();
        payload.put("companyId", companyId);
        payload.put("stageId", stages.get(0).get("id").asLong());
        payload.put("jobTitle", "Developer");
        payload.put("appliedAt", "2026-12-02");
        String path =
                "/api/applications/"
                        + request(post("/api/applications"), token, payload, 201).get("id");

        payload.put("stageId", stages.get(1).get("id").asLong());
        payload.put("stageNotes", "x".repeat(1001));
        request(put(path), token, payload, 400);
        assertEquals(1, request(get(path + "/history"), token, null, 200).size());

        payload.put("stageNotes", "  Entrevista agendada.\nConversar sobre o projeto.  ");
        request(put(path), token, payload, 200);
        JsonNode history = request(get(path + "/history"), token, null, 200);
        assertEquals(2, history.size());
        assertEquals(
                "Entrevista agendada.\nConversar sobre o projeto.",
                history.get(0).get("notes").asText());
        assertEquals(
                stages.get(0).get("name").asText(),
                history.get(0).get("previousStageName").asText());
        assertEquals(
                stages.get(1).get("name").asText(), history.get(0).get("newStageName").asText());

        payload.put("stageNotes", "Sem mudança de etapa");
        request(put(path), token, payload, 200);
        assertEquals(2, request(get(path + "/history"), token, null, 200).size());

        payload.put("stageId", stages.get(2).get("id").asLong());
        payload.put("stageNotes", "  ");
        request(put(path), token, payload, 200);
        assertEquals(
                "Etapa alterada durante a atualização.",
                request(get(path + "/history"), token, null, 200).get(0).get("notes").asText());
    }

    @Test
    void persistsExpectedSalaryIndependentlyAndPreservesItWhenChangingStage() throws Exception {
        String token = register(UUID.randomUUID() + "@example.com");
        long companyId =
                request(post("/api/companies"), token, Map.of("name", "Salary company"), 201)
                        .get("id")
                        .asLong();
        var payload = new java.util.HashMap<String, Object>();
        payload.put("companyId", companyId);
        payload.put("jobTitle", "Developer");
        payload.put("appliedAt", "2026-12-09");
        payload.put("salary", 5000.25);
        payload.put("expectedSalary", -1);
        request(post("/api/applications"), token, payload, 400);
        payload.put("expectedSalary", 6500.50);
        JsonNode created = request(post("/api/applications"), token, payload, 201);
        String path = "/api/applications/" + created.get("id");
        assertEquals(
                6500.50, request(get(path), token, null, 200).get("expectedSalary").asDouble());
        assertEquals(5000.25, created.get("salary").asDouble());
        payload.put("expectedSalary", -0.01);
        request(put(path), token, payload, 400);
        payload.put("expectedSalary", 7000.75);
        request(put(path), token, payload, 200);
        JsonNode stages = request(get("/api/stages"), token, null, 200);
        JsonNode changed =
                request(
                        patch(path + "/stage"),
                        token,
                        Map.of("stageId", stages.get(1).get("id").asLong()),
                        200);
        assertEquals(7000.75, changed.get("expectedSalary").asDouble());
        assertEquals(5000.25, changed.get("salary").asDouble());
        payload.put("expectedSalary", 0);
        assertEquals(0, request(put(path), token, payload, 200).get("expectedSalary").asInt());
        payload.put("expectedSalary", null);
        assertTrue(request(put(path), token, payload, 200).get("expectedSalary").isNull());
        payload.remove("expectedSalary");
        assertTrue(
                request(post("/api/applications"), token, payload, 201)
                        .get("expectedSalary")
                        .isNull());
    }

    private String register(String email) throws Exception {
        return request(
                        post("/api/auth/register"),
                        null,
                        Map.of("name", "Test User", "email", email, "password", "Password123!"),
                        201)
                .get("token")
                .asText();
    }

    @Test
    void protectsNoteCrudAndHistoryByApplicationOwnerAndNoteParent() throws Exception {
        String token = register(UUID.randomUUID() + "@example.com");
        String outsider = register(UUID.randomUUID() + "@example.com");
        long companyId =
                request(post("/api/companies"), token, Map.of("name", "Notes company"), 201)
                        .get("id")
                        .asLong();
        long stageId = request(get("/api/stages"), token, null, 200).get(0).get("id").asLong();
        var payload =
                Map.of(
                        "companyId",
                        companyId,
                        "stageId",
                        stageId,
                        "jobTitle",
                        "Developer",
                        "appliedAt",
                        "2026-11-05");
        String path =
                "/api/applications/"
                        + request(post("/api/applications"), token, payload, 201).get("id");
        String otherPath =
                "/api/applications/"
                        + request(post("/api/applications"), token, payload, 201).get("id");
        assertEquals(0, request(get(path + "/notes"), token, null, 200).size());
        JsonNode history = request(get(path + "/history"), token, null, 200).get(0);
        assertTrue(history.get("previousStageName").isNull());
        assertEquals("Candidatura Enviada", history.get("newStageName").asText());
        assertEquals("Test User", history.get("changedBy").asText());
        assertNotNull(history.get("changedAt"));
        request(post(path + "/notes"), token, Map.of("content", "  "), 400);
        JsonNode note = request(post(path + "/notes"), token, Map.of("content", "First note"), 201);
        String notePath = path + "/notes/" + note.get("id");
        request(get(path), outsider, null, 403);
        request(get(path + "/history"), outsider, null, 403);
        request(get(path + "/notes"), outsider, null, 403);
        request(post(path + "/notes"), outsider, Map.of("content", "Forbidden"), 403);
        request(put(notePath), outsider, Map.of("content", "Forbidden"), 403);
        request(delete(notePath), outsider, null, 403);
        request(
                put(otherPath + "/notes/" + note.get("id")),
                token,
                Map.of("content", "Wrong parent"),
                404);
        request(delete(otherPath + "/notes/" + note.get("id")), token, null, 404);
        request(put(notePath), token, Map.of("content", "\n  "), 400);
        request(put(notePath), token, Map.of(), 400);
        mvc.perform(
                        put(notePath)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"content\":\"Anonymous\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete(notePath)).andExpect(status().isUnauthorized());
        JsonNode persistedNote = request(get(path + "/notes"), token, null, 200).get(0);
        JsonNode edited = request(put(notePath), token, Map.of("content", "Updated note"), 200);
        assertEquals("Updated note", edited.get("content").asText());
        assertEquals(note.get("author"), edited.get("author"));
        assertEquals(persistedNote.get("createdAt"), edited.get("createdAt"));
        assertEquals(
                "Updated note",
                request(get(path + "/notes"), token, null, 200).get(0).get("content").asText());
        request(delete(notePath), token, null, 204);
        assertEquals(0, request(get(path + "/notes"), token, null, 200).size());
        request(put(notePath), token, Map.of("content", "Gone"), 404);
        request(delete(notePath), token, null, 404);
        long remainingNote =
                request(post(path + "/notes"), token, Map.of("content", "Preserved"), 201)
                        .get("id")
                        .asLong();
        request(delete(path), token, null, 204);
        request(put(path + "/notes/" + remainingNote), token, Map.of("content", "Hidden"), 404);
        request(delete(path + "/notes/" + remainingNote), token, null, 404);
    }

    private ResultActions requestPasswordResetFrom(String email, String address) throws Exception {
        return mvc.perform(
                post("/api/auth/password-reset/request")
                        .with(remoteAddress(address))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("email", email))));
    }

    private RequestPostProcessor remoteAddress(String address) {
        return request -> {
            request.setRemoteAddr(address);
            return request;
        };
    }

    private JsonNode request(
            MockHttpServletRequestBuilder request, String token, Object body, int status)
            throws Exception {
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (body != null)
            request.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsBytes(body));
        return mapper.readTree(
                mvc.perform(request)
                        .andExpect(status().is(status))
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }
}
