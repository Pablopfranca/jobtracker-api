package com.jobtracker;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipInputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
class ApplicationResumeTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;

    private String register() throws Exception {
        return json(
                        post("/api/auth/register"),
                        null,
                        Map.of(
                                "name",
                                "Resume owner",
                                "email",
                                UUID.randomUUID() + "@example.com",
                                "password",
                                "Password123!"),
                        201)
                .get("token")
                .asText();
    }

    private Map<String, Object> application(String token) throws Exception {
        long companyId =
                json(post("/api/companies"), token, Map.of("name", "Resume company"), 201)
                        .get("id")
                        .asLong();
        return Map.of("companyId", companyId, "jobTitle", "Developer", "appliedAt", "2026-12-09");
    }

    private JsonNode json(
            MockHttpServletRequestBuilder request, String token, Object body, int expected)
            throws Exception {
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (body != null)
            request.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsBytes(body));
        return mapper.readTree(
                mvc.perform(request)
                        .andExpect(status().is(expected))
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray());
    }

    private byte[] pdf() throws Exception {
        try (var document = new PDDocument();
                var output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.save(output);
            return output.toByteArray();
        }
    }

    private MockMultipartFile file(String name, byte[] bytes) {
        return new MockMultipartFile("resume", name, "application/pdf", bytes);
    }

    @Test
    void createsApplicationAndResumeAtomicallyAndAllowsOnlyOwnerToReadOrReplace() throws Exception {
        String owner = register();
        String outsider = register();
        var application = application(owner);
        byte[] bytes = pdf();
        var jsonPart =
                new MockMultipartFile(
                        "application",
                        "application.json",
                        "application/json",
                        mapper.writeValueAsBytes(application));
        String created =
                mvc.perform(
                                multipart("/api/applications")
                                        .file(jsonPart)
                                        .file(file("curriculo.pdf", bytes))
                                        .header("Authorization", "Bearer " + owner))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long id = mapper.readTree(created).get("id").asLong();
        String path = "/api/applications/" + id + "/resume";
        assertEquals(
                "curriculo.pdf",
                json(get(path + "/metadata"), owner, null, 200).get("fileName").asText());
        mvc.perform(get(path).header("Authorization", "Bearer " + owner))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(content().bytes(bytes))
                .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(get(path).header("Authorization", "Bearer " + outsider))
                .andExpect(status().isForbidden());
        mvc.perform(get(path + "/metadata").header("Authorization", "Bearer " + outsider))
                .andExpect(status().isForbidden());
        mvc.perform(
                        multipart(HttpMethod.PUT, path)
                                .file(file("novo.pdf", bytes))
                                .header("Authorization", "Bearer " + outsider))
                .andExpect(status().isForbidden());
        mvc.perform(
                        multipart(HttpMethod.PUT, path)
                                .file(file("novo.pdf", bytes))
                                .header("Authorization", "Bearer " + owner))
                .andExpect(status().isOk());
        assertEquals(
                "novo.pdf",
                json(get(path + "/metadata"), owner, null, 200).get("fileName").asText());
        assertEquals(
                1,
                jdbc.queryForObject(
                        "select count(*) from application_resume_files where application_id = ?",
                        Integer.class,
                        id));

        byte[] archive =
                mvc.perform(
                                post("/api/auth/me/export")
                                        .header("Authorization", "Bearer " + owner)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"password\":\"Password123!\"}"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray();
        boolean found = false;
        try (var zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (entry.getName().equals("curriculos/" + id + "-novo.pdf")) {
                    assertArrayEquals(bytes, zip.readAllBytes());
                    found = true;
                }
            }
        }
        assertTrue(found);
    }

    @Test
    void rejectsInvalidEmptyAndOversizedFilesWithoutCreatingApplicationOrReplacingResume()
            throws Exception {
        String owner = register();
        var application = application(owner);
        var jsonPart =
                new MockMultipartFile(
                        "application",
                        "application.json",
                        "application/json",
                        mapper.writeValueAsBytes(application));
        mvc.perform(
                        multipart("/api/applications")
                                .file(jsonPart)
                                .file(file("fake.pdf", "not a PDF".getBytes()))
                                .header("Authorization", "Bearer " + owner))
                .andExpect(status().isBadRequest());
        assertEquals(0, json(get("/api/applications"), owner, null, 200).size());
        long id = json(post("/api/applications"), owner, application, 201).get("id").asLong();
        String path = "/api/applications/" + id + "/resume";
        mvc.perform(get(path + "/metadata").header("Authorization", "Bearer " + owner))
                .andExpect(status().isNoContent());
        mvc.perform(get(path).header("Authorization", "Bearer " + owner))
                .andExpect(status().isNotFound());
        byte[] bytes = pdf();
        mvc.perform(
                        multipart(HttpMethod.PUT, path)
                                .file(file("original.pdf", bytes))
                                .header("Authorization", "Bearer " + owner))
                .andExpect(status().isOk());
        for (var invalid :
                new MockMultipartFile[] {
                    file("fake.pdf", "fake".getBytes()),
                    file("empty.pdf", new byte[0]),
                    file("large.pdf", new byte[5 * 1024 * 1024 + 1]),
                    file("document.docx", bytes)
                }) {
            mvc.perform(
                            multipart(HttpMethod.PUT, path)
                                    .file(invalid)
                                    .header("Authorization", "Bearer " + owner))
                    .andExpect(status().isBadRequest());
        }
        assertEquals(
                "original.pdf",
                json(get(path + "/metadata"), owner, null, 200).get("fileName").asText());
        mvc.perform(get(path).header("Authorization", "Bearer " + owner))
                .andExpect(content().bytes(bytes));
    }

    @Test
    void hidesResumeAfterSoftDeletionAndRemovesItWithApplication() throws Exception {
        String owner = register();
        long id =
                json(post("/api/applications"), owner, application(owner), 201).get("id").asLong();
        String path = "/api/applications/" + id;
        mvc.perform(
                        multipart(HttpMethod.PUT, path + "/resume")
                                .file(file("curriculo.pdf", pdf()))
                                .header("Authorization", "Bearer " + owner))
                .andExpect(status().isOk());
        mvc.perform(delete(path).header("Authorization", "Bearer " + owner))
                .andExpect(status().isNoContent());
        mvc.perform(get(path + "/resume").header("Authorization", "Bearer " + owner))
                .andExpect(status().isNotFound());
        mvc.perform(get(path + "/resume/metadata").header("Authorization", "Bearer " + owner))
                .andExpect(status().isNotFound());
        mvc.perform(
                        multipart(HttpMethod.PUT, path + "/resume")
                                .file(file("novo.pdf", pdf()))
                                .header("Authorization", "Bearer " + owner))
                .andExpect(status().isNotFound());
        jdbc.update("delete from application_history where application_id = ?", id);
        jdbc.update("delete from job_applications where id = ?", id);
        assertEquals(
                0,
                jdbc.queryForObject(
                        "select count(*) from application_resume_files where application_id = ?",
                        Integer.class,
                        id));
    }
}
