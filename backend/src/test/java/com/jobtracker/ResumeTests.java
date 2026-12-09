package com.jobtracker;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobtracker.dto.ResumeContent;
import com.jobtracker.dto.ResumeEducationRequest;
import com.jobtracker.dto.ResumeExperienceRequest;
import com.jobtracker.dto.ResumeLanguageRequest;
import com.jobtracker.dto.ResumeProjectRequest;
import com.jobtracker.dto.ResumeSkillRequest;
import com.jobtracker.entity.User;
import com.jobtracker.enums.UserRole;
import com.jobtracker.repository.UserRepository;
import com.jobtracker.service.ResumeRenderer;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class ResumeTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserRepository users;
    @Autowired ResumeRenderer renderer;
    @Autowired com.jobtracker.service.ResumeService resumeService;
    @Autowired com.jobtracker.service.ResumeTemplates templates;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Test
    @WithMockUser(username = "languages-projects@example.com")
    void storesLanguagesAndProjectsPerUserAndVersionWithClickableExportLinks() throws Exception {
        var user =
                users.save(
                        new User(
                                "Pessoa",
                                "languages-projects@example.com",
                                "unused",
                                UserRole.USER));
        var languages =
                List.of(
                        new ResumeLanguageRequest("Português", "Nativo"),
                        new ResumeLanguageRequest("Inglês", "Intermediário"));
        String link = "https://example.com/portfólio?ação=1&tipo=projeto";
        var projects =
                List.of(
                        new ResumeProjectRequest(
                                "Aplicação de gestão",
                                "Projeto",
                                "Organização São José",
                                "Análise e implementação.\nParticipação informada pelo usuário.",
                                link,
                                java.time.LocalDate.of(2024, 6, 15)),
                        new ResumeProjectRequest(
                                "Certificação informada", "Certificação", null, null, null, null));
        var content = content().withItems(List.of(), List.of(), List.of(), languages, projects);
        var response =
                mvc.perform(
                                post("/api/resumes")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(mapper.writeValueAsBytes(content)))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.content.languages[0].name").value("Português"))
                        .andExpect(jsonPath("$.content.projects[0].url").value(link))
                        .andExpect(jsonPath("$.content.projects[1].date").isEmpty())
                        .andReturn();
        long id =
                mapper.readTree(response.getResponse().getContentAsByteArray()).get("id").asLong();
        for (String table : List.of("resume_languages", "resume_projects")) {
            assertEquals(
                    2,
                    jdbc.queryForObject(
                            "select count(*) from "
                                    + table
                                    + " where user_id = ? and resume_version_id = ?",
                            Integer.class,
                            user.getId(),
                            id));
        }
        assertEquals(
                List.of("Português", "Inglês"),
                jdbc.queryForList(
                        "select name from resume_languages where resume_version_id = ? order by position",
                        String.class,
                        id));
        var snapshot =
                mapper.readTree(
                        jdbc.queryForObject(
                                "select content from resume_versions where id = ?",
                                String.class,
                                id));
        assertEquals(0, snapshot.get("languages").size());
        assertEquals(0, snapshot.get("projects").size());
        String path = "/api/resumes/" + id;
        byte[] original =
                mvc.perform(get(path + "/preview"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray();
        mvc.perform(get(path + "/export/pdf")).andExpect(status().isOk());
        mvc.perform(post(path + "/approve")).andExpect(status().isOk());
        byte[] docx =
                mvc.perform(get(path + "/export/docx"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray();
        String target = java.net.URI.create(link).toASCIIString();
        try (var pdf = Loader.loadPDF(original);
                var word = new XWPFDocument(new ByteArrayInputStream(docx));
                var extractor = new XWPFWordExtractor(word)) {
            String text = new PDFTextStripper().getText(pdf);
            assertTrue(text.contains("Português — Nativo"));
            assertTrue(text.contains("Inglês — Intermediário"));
            assertTrue(text.contains("Projeto: Aplicação de gestão"));
            assertTrue(text.contains("Conclusão: 15/06/2024"));
            assertTrue(text.contains("Certificação: Certificação informada"));
            assertFalse(text.contains("Fluente"));
            assertEquals(text.replaceAll("\\s+", ""), extractor.getText().replaceAll("\\s+", ""));
            boolean found = false;
            for (var page : pdf.getPages()) {
                for (var annotation : page.getAnnotations()) {
                    if (annotation instanceof PDAnnotationLink a
                            && a.getAction() instanceof PDActionURI action
                            && target.equals(action.getURI())) found = true;
                }
            }
            assertTrue(found);
            assertTrue(
                    Arrays.stream(word.getHyperlinks()).anyMatch(h -> target.equals(h.getURL())));
        }
        var revised =
                content.withItems(
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(languages.get(1)),
                        List.of(projects.get(1)));
        mvc.perform(
                        post("/api/resumes")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsBytes(revised)))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/resumes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].content.languages.length()").value(1))
                .andExpect(jsonPath("$[0].content.projects.length()").value(1))
                .andExpect(jsonPath("$[1].content.languages.length()").value(2))
                .andExpect(jsonPath("$[1].content.projects.length()").value(2));
        assertArrayEquals(
                original,
                mvc.perform(get(path + "/export/pdf"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray());
        users.save(
                new User("Outro", "languages-projects-other@example.com", "unused", UserRole.USER));
        var other =
                org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.user(
                        "languages-projects-other@example.com");
        mvc.perform(get("/api/resumes").with(other))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(path + "/preview").with(other)).andExpect(status().isNotFound());
        mvc.perform(post(path + "/approve").with(other)).andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "languages-projects-validation@example.com")
    void rejectsIncompleteLanguagesAndProjectsAndUnsafeLinksWithoutSavingAnyRows()
            throws Exception {
        var user =
                users.save(
                        new User(
                                "Pessoa",
                                "languages-projects-validation@example.com",
                                "unused",
                                UserRole.USER));
        for (var language :
                List.of(
                        new ResumeLanguageRequest(" ", "Nativo"),
                        new ResumeLanguageRequest("Inglês", ""),
                        new ResumeLanguageRequest("Inglês", "Inválido"))) {
            mvc.perform(
                            post("/api/resumes")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(
                                            mapper.writeValueAsBytes(
                                                    content()
                                                            .withItems(
                                                                    List.of(),
                                                                    List.of(),
                                                                    List.of(),
                                                                    List.of(language),
                                                                    List.of()))))
                    .andExpect(status().isBadRequest());
        }
        for (var project :
                List.of(
                        new ResumeProjectRequest("", "Projeto", "", "", "", null),
                        new ResumeProjectRequest("Projeto informado", "Inválido", "", "", "", null),
                        new ResumeProjectRequest(
                                "Projeto informado",
                                "Projeto",
                                "",
                                "",
                                "javascript:alert(1)",
                                null),
                        new ResumeProjectRequest(
                                "Projeto informado", "Projeto", "", "", "https://", null))) {
            mvc.perform(
                            post("/api/resumes")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(
                                            mapper.writeValueAsBytes(
                                                    content()
                                                            .withItems(
                                                                    List.of(),
                                                                    List.of(),
                                                                    List.of(),
                                                                    List.of(
                                                                            new ResumeLanguageRequest(
                                                                                    "Português",
                                                                                    "Nativo")),
                                                                    List.of(project)))))
                    .andExpect(status().isBadRequest());
        }
        for (String field : List.of("languages", "projects")) {
            var body = mapper.valueToTree(content());
            ((com.fasterxml.jackson.databind.node.ObjectNode) body).putArray(field).addNull();
            mvc.perform(
                            post("/api/resumes")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(mapper.writeValueAsBytes(body)))
                    .andExpect(status().isBadRequest());
        }
        for (String table : List.of("resume_versions", "resume_languages", "resume_projects")) {
            assertEquals(
                    0,
                    jdbc.queryForObject(
                            "select count(*) from " + table + " where user_id = ?",
                            Integer.class,
                            user.getId()));
        }
    }

    @Test
    @WithMockUser(username = "education-skills@example.com")
    void storesEducationAndSkillsInTheirTablesAndExportsTheReviewedVersion() throws Exception {
        var user =
                users.save(
                        new User(
                                "Pessoa", "education-skills@example.com", "unused", UserRole.USER));
        var start = java.time.LocalDate.of(2020, 2, 1);
        var educations =
                List.of(
                        new ResumeEducationRequest(
                                "Universidade São José",
                                "Ciência da Computação",
                                "Graduação",
                                "Concluído",
                                start,
                                start.plusYears(4)),
                        new ResumeEducationRequest(
                                "Instituto de Formação",
                                "Gestão de projetos",
                                "Especialização",
                                "Em andamento",
                                start.plusYears(5),
                                null));
        var skills =
                List.of(
                        new ResumeSkillRequest("Comunicação", "Comportamental", "Avançado"),
                        new ResumeSkillRequest("Organização", null, null));
        var content =
                new ResumeContent(
                        "João",
                        "joao@example.com",
                        "",
                        "",
                        List.of("https://example.com"),
                        List.of(new ResumeContent.Section("Formação", "", true)),
                        List.of(),
                        educations,
                        skills);
        var response =
                mvc.perform(
                                post("/api/resumes")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(mapper.writeValueAsBytes(content)))
                        .andExpect(status().isCreated())
                        .andExpect(
                                jsonPath("$.content.educations[0].institution")
                                        .value("Universidade São José"))
                        .andExpect(jsonPath("$.content.educations[1].status").value("Em andamento"))
                        .andExpect(jsonPath("$.content.skills[0].name").value("Comunicação"))
                        .andExpect(jsonPath("$.content.skills[1].level").value(""))
                        .andReturn();
        long id =
                mapper.readTree(response.getResponse().getContentAsByteArray()).get("id").asLong();
        String path = "/api/resumes/" + id;
        for (String table : List.of("resume_educations", "resume_skills")) {
            assertEquals(
                    2,
                    jdbc.queryForObject(
                            "select count(*) from "
                                    + table
                                    + " where user_id = ? and resume_version_id = ?",
                            Integer.class,
                            user.getId(),
                            id));
        }
        var snapshot =
                mapper.readTree(
                        jdbc.queryForObject(
                                "select content from resume_versions where id = ?",
                                String.class,
                                id));
        assertEquals(0, snapshot.get("educations").size());
        assertEquals(0, snapshot.get("skills").size());
        byte[] original =
                mvc.perform(get(path + "/preview"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray();
        mvc.perform(get(path + "/export/docx")).andExpect(status().isOk());
        mvc.perform(post(path + "/approve")).andExpect(status().isOk());
        byte[] docx =
                mvc.perform(get(path + "/export/docx"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray();
        try (var pdf = Loader.loadPDF(original);
                var word = new XWPFDocument(new ByteArrayInputStream(docx));
                var extractor = new XWPFWordExtractor(word)) {
            String text = new PDFTextStripper().getText(pdf);
            assertTrue(text.contains("Ciência da Computação — Universidade São José"));
            assertTrue(text.contains("01/02/2020 a 01/02/2024"));
            assertTrue(text.contains("Gestão de projetos"));
            assertTrue(text.contains("Em andamento"));
            assertTrue(text.contains("Comunicação — Comportamental, Avançado"));
            assertTrue(text.contains("Organização"));
            assertFalse(text.contains("Especialista"));
            assertEquals(text.replaceAll("\\s+", ""), extractor.getText().replaceAll("\\s+", ""));
            assertEquals(
                    List.of("Formação"),
                    word.getParagraphs().stream()
                            .filter(p -> p.isPageBreak())
                            .map(p -> p.getText())
                            .toList());
        }
        var revised =
                content.withItems(List.of(), List.of(educations.get(1)), List.of(skills.get(1)));
        mvc.perform(
                        post("/api/resumes")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsBytes(revised)))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/resumes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].content.educations.length()").value(1))
                .andExpect(jsonPath("$[0].content.skills.length()").value(1))
                .andExpect(jsonPath("$[1].content.educations.length()").value(2))
                .andExpect(jsonPath("$[1].content.skills.length()").value(2));
        assertArrayEquals(
                original,
                mvc.perform(get(path + "/export/pdf"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray());
        users.save(
                new User("Outro", "education-skills-other@example.com", "unused", UserRole.USER));
        var other =
                org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.user(
                        "education-skills-other@example.com");
        mvc.perform(get("/api/resumes").with(other))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(path + "/preview").with(other)).andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "education-skills-validation@example.com")
    void rejectsInvalidEducationOrSkillsWithoutPartiallySavingAnyItems() throws Exception {
        var user =
                users.save(
                        new User(
                                "Pessoa",
                                "education-skills-validation@example.com",
                                "unused",
                                UserRole.USER));
        var start = java.time.LocalDate.of(2020, 1, 1);
        var validSkill = new ResumeSkillRequest("Comunicação", "", "");
        var validEducation =
                new ResumeEducationRequest(
                        "Instituição",
                        "Curso",
                        "Graduação",
                        "Concluído",
                        start,
                        start.plusYears(1));
        for (var education :
                List.of(
                        new ResumeEducationRequest(
                                "", "Curso", "Graduação", "Concluído", start, start.plusYears(1)),
                        new ResumeEducationRequest(
                                "Instituição",
                                "",
                                "Graduação",
                                "Concluído",
                                start,
                                start.plusYears(1)),
                        new ResumeEducationRequest(
                                "Instituição",
                                "Curso",
                                "Inválido",
                                "Concluído",
                                start,
                                start.plusYears(1)),
                        new ResumeEducationRequest(
                                "Instituição",
                                "Curso",
                                "Graduação",
                                "Inválido",
                                start,
                                start.plusYears(1)),
                        new ResumeEducationRequest(
                                "Instituição",
                                "Curso",
                                "Graduação",
                                "Concluído",
                                start,
                                start.minusDays(1)),
                        new ResumeEducationRequest(
                                "Instituição",
                                "Curso",
                                "Graduação",
                                "Em andamento",
                                start,
                                start.plusYears(1)),
                        new ResumeEducationRequest(
                                "Instituição", "Curso", "Graduação", "Concluído", start, null))) {
            mvc.perform(
                            post("/api/resumes")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(
                                            mapper.writeValueAsBytes(
                                                    content()
                                                            .withItems(
                                                                    List.of(),
                                                                    List.of(education),
                                                                    List.of(validSkill)))))
                    .andExpect(status().isBadRequest());
        }
        for (var skill :
                List.of(
                        new ResumeSkillRequest(" ", "", ""),
                        new ResumeSkillRequest("Comunicação", "Inválido", ""),
                        new ResumeSkillRequest("Comunicação", "", "Inválido"))) {
            mvc.perform(
                            post("/api/resumes")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(
                                            mapper.writeValueAsBytes(
                                                    content()
                                                            .withItems(
                                                                    List.of(),
                                                                    List.of(validEducation),
                                                                    List.of(skill)))))
                    .andExpect(status().isBadRequest());
        }
        for (String field : List.of("educations", "skills")) {
            var body = mapper.valueToTree(content());
            ((com.fasterxml.jackson.databind.node.ObjectNode) body).putArray(field).addNull();
            mvc.perform(
                            post("/api/resumes")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(mapper.writeValueAsBytes(body)))
                    .andExpect(status().isBadRequest());
        }
        for (String table : List.of("resume_versions", "resume_educations", "resume_skills")) {
            assertEquals(
                    0,
                    jdbc.queryForObject(
                            "select count(*) from " + table + " where user_id = ?",
                            Integer.class,
                            user.getId()));
        }
    }

    @Test
    @WithMockUser(username = "structured-resume@example.com")
    void storesEachExperienceByUserAndVersionWithoutChangingEarlierFiles() throws Exception {
        var user =
                users.save(
                        new User(
                                "Pessoa",
                                "structured-resume@example.com",
                                "unused",
                                UserRole.USER));
        var firstExperience =
                new ResumeExperienceRequest(
                        "Empresa São José",
                        "Analista",
                        java.time.LocalDate.of(2020, 1, 1),
                        java.time.LocalDate.of(2022, 3, 1),
                        false,
                        "Elaboração de relatórios.");
        var currentExperience =
                new ResumeExperienceRequest(
                        "Outra empresa",
                        "Coordenador",
                        java.time.LocalDate.of(2022, 4, 1),
                        null,
                        true,
                        "Organização da equipe.");
        var content =
                new ResumeContent(
                        "João",
                        "joao@example.com",
                        "",
                        "",
                        List.of(),
                        List.of(),
                        List.of(firstExperience, currentExperience));
        var response =
                mvc.perform(
                                post("/api/resumes")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(mapper.writeValueAsBytes(content)))
                        .andExpect(status().isCreated())
                        .andExpect(
                                jsonPath("$.content.experiences[0].company")
                                        .value("Empresa São José"))
                        .andExpect(jsonPath("$.content.experiences[1].current").value(true))
                        .andReturn();
        long id =
                mapper.readTree(response.getResponse().getContentAsByteArray()).get("id").asLong();
        assertEquals(
                2,
                jdbc.queryForObject(
                        "select count(*) from resume_experiences where user_id = ? and resume_version_id = ?",
                        Integer.class,
                        user.getId(),
                        id));
        assertEquals(
                List.of("Empresa São José", "Outra empresa"),
                jdbc.queryForList(
                        "select company from resume_experiences where resume_version_id = ? order by position",
                        String.class,
                        id));
        assertEquals(
                0,
                mapper.readTree(
                                jdbc.queryForObject(
                                        "select content from resume_versions where id = ?",
                                        String.class,
                                        id))
                        .get("experiences")
                        .size());
        byte[] original =
                mvc.perform(get("/api/resumes/" + id + "/preview"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray();
        try (var pdf = Loader.loadPDF(original)) {
            String text = new PDFTextStripper().getText(pdf);
            assertTrue(text.contains("Analista — Empresa São José"));
            assertTrue(text.contains("01/01/2020 a 01/03/2022"));
            assertTrue(text.contains("01/04/2022 a Atual"));
        }
        mvc.perform(post("/api/resumes/" + id + "/approve")).andExpect(status().isOk());
        var updated =
                mvc.perform(
                                post("/api/resumes")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                mapper.writeValueAsBytes(
                                                        content.withExperiences(
                                                                List.of(currentExperience)))))
                        .andExpect(status().isCreated())
                        .andReturn();
        long updatedId =
                mapper.readTree(updated.getResponse().getContentAsByteArray()).get("id").asLong();
        assertEquals(
                1,
                jdbc.queryForObject(
                        "select count(*) from resume_experiences where resume_version_id = ?",
                        Integer.class,
                        updatedId));
        assertEquals(
                2,
                jdbc.queryForObject(
                        "select count(*) from resume_experiences where resume_version_id = ?",
                        Integer.class,
                        id));
        assertArrayEquals(
                original,
                mvc.perform(get("/api/resumes/" + id + "/export/pdf"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray());
        mvc.perform(get("/api/resumes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].content.experiences.length()").value(1))
                .andExpect(jsonPath("$[1].content.experiences.length()").value(2));
    }

    @Test
    @WithMockUser(username = "experience-validation@example.com")
    void rejectsIncompleteExperienceAndInvalidDatesWithoutSavingAPartialVersion() throws Exception {
        var user =
                users.save(
                        new User(
                                "Pessoa",
                                "experience-validation@example.com",
                                "unused",
                                UserRole.USER));
        var start = java.time.LocalDate.of(2022, 1, 1);
        for (var experience :
                List.of(
                        new ResumeExperienceRequest("", "Analista", start, null, true, ""),
                        new ResumeExperienceRequest("Empresa", "", start, null, true, ""),
                        new ResumeExperienceRequest("Empresa", "Analista", null, null, true, ""),
                        new ResumeExperienceRequest(
                                "Empresa", "Analista", start, start.minusDays(1), false, ""),
                        new ResumeExperienceRequest("Empresa", "Analista", start, null, false, ""),
                        new ResumeExperienceRequest(
                                "Empresa", "Analista", start, start.plusDays(1), true, ""))) {
            mvc.perform(
                            post("/api/resumes")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(
                                            mapper.writeValueAsBytes(
                                                    content()
                                                            .withExperiences(List.of(experience)))))
                    .andExpect(status().isBadRequest());
        }
        var nullExperience = mapper.valueToTree(content());
        ((com.fasterxml.jackson.databind.node.ObjectNode) nullExperience)
                .putArray("experiences")
                .addNull();
        mvc.perform(
                        post("/api/resumes")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsBytes(nullExperience)))
                .andExpect(status().isBadRequest());
        assertEquals(
                0,
                jdbc.queryForObject(
                        "select count(*) from resume_versions where user_id = ?",
                        Integer.class,
                        user.getId()));
        assertEquals(
                0,
                jdbc.queryForObject(
                        "select count(*) from resume_experiences where user_id = ?",
                        Integer.class,
                        user.getId()));
    }

    private ResumeContent content() {
        return new ResumeContent(
                "João Gonçalves",
                "joao@example.com",
                "+55 11 99999-9999",
                "São Paulo, SP",
                List.of("https://example.com/portfólio?á=1&b=2"),
                List.of(
                        new ResumeContent.Section(
                                "Resumo",
                                "Organização e comunicação.\nInformações revisadas pelo usuário.",
                                false),
                        new ResumeContent.Section(
                                "Experiência profissional",
                                "Analista — Empresa informada\nJaneiro de 2020 a março de 2024\nAnálise de informações e elaboração de relatórios.",
                                true),
                        new ResumeContent.Section("Habilidades", "", false)));
    }

    @Test
    void preservesTextAccentsLinksAndPageBoundariesInBothFiles() throws Exception {
        var files = renderer.render(content());
        try (var pdf = Loader.loadPDF(files.pdf());
                var word = new XWPFDocument(new ByteArrayInputStream(files.docx()));
                var extractor = new XWPFWordExtractor(word)) {
            assertEquals(2, pdf.getNumberOfPages());
            String text = new PDFTextStripper().getText(pdf);
            assertTrue(text.contains("João Gonçalves"));
            assertTrue(text.contains("São Paulo"));
            assertTrue(
                    text.replace("\r\n", "\n")
                            .contains("Organização e comunicação.\nInformações revisadas"));
            assertFalse(text.contains("Habilidades"));
            assertFalse(text.contains("Java"));
            assertTrue(extractor.getText().contains("elaboração de relatórios."));
            assertEquals(text.replaceAll("\\s+", ""), extractor.getText().replaceAll("\\s+", ""));
            assertTrue(
                    pdf.getPage(0).getAnnotations().stream()
                            .filter(a -> a instanceof PDAnnotationLink)
                            .map(a -> ((PDActionURI) ((PDAnnotationLink) a).getAction()).getURI())
                            .anyMatch(
                                    java.net
                                                    .URI
                                                    .create(content().links().getFirst())
                                                    .toASCIIString()
                                            ::equals));
            assertTrue(
                    Arrays.stream(word.getHyperlinks())
                            .anyMatch(
                                    h ->
                                            h.getURL()
                                                    .equals(
                                                            java.net
                                                                    .URI
                                                                    .create(
                                                                            content()
                                                                                    .links()
                                                                                    .getFirst())
                                                                    .toASCIIString())));
            assertEquals(
                    List.of("Experiência profissional"),
                    word.getParagraphs().stream()
                            .filter(p -> p.isPageBreak())
                            .map(p -> p.getText())
                            .toList());
            var stripper = new PDFTextStripper();
            stripper.setStartPage(2);
            assertTrue(stripper.getText(pdf).startsWith("Experiência profissional"));
            Path output = Path.of("target", "resume-review");
            java.nio.file.Files.createDirectories(output);
            java.nio.file.Files.write(output.resolve("curriculo.pdf"), files.pdf());
            java.nio.file.Files.write(output.resolve("curriculo.docx"), files.docx());
            for (int i = 0; i < pdf.getNumberOfPages(); i++) {
                ImageIO.write(
                        new PDFRenderer(pdf).renderImageWithDPI(i, 110),
                        "png",
                        output.resolve("page-" + (i + 1) + ".png").toFile());
            }
        }
    }

    @Test
    void paginatesLongContentAndRejectsUnsafeLinksAndUnsupportedCharacters() throws Exception {
        var base = content();
        var longContent =
                new ResumeContent(
                        base.name(),
                        base.email(),
                        "",
                        "",
                        List.of(),
                        List.of(
                                new ResumeContent.Section(
                                        "Formação",
                                        "Formação e atuação profissional. ".repeat(120),
                                        false)));
        var files = renderer.render(longContent);
        try (var pdf = Loader.loadPDF(files.pdf());
                var word = new XWPFDocument(new ByteArrayInputStream(files.docx()))) {
            assertTrue(pdf.getNumberOfPages() > 1);
            assertEquals(
                    pdf.getNumberOfPages() - 1,
                    word.getParagraphs().stream().filter(p -> p.isPageBreak()).count());
            for (var page : pdf.getPages())
                assertEquals(841.8898f, page.getMediaBox().getHeight(), 0.01f);
        }
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        renderer.render(
                                new ResumeContent(
                                        base.name(),
                                        base.email(),
                                        "",
                                        "",
                                        List.of("javascript:alert(1)"),
                                        List.of())));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        renderer.render(
                                new ResumeContent(
                                        "João\u0001", base.email(), "", "", List.of(), List.of())));
    }

    @Test
    @WithMockUser(username = "resume-owner@example.com")
    void savesApprovedFilesBoundToAnImmutableOwnedVersion() throws Exception {
        users.save(new User("Titular", "resume-owner@example.com", "unused", UserRole.USER));
        var first =
                mvc.perform(
                                post("/api/resumes")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(mapper.writeValueAsBytes(content())))
                        .andExpect(status().isCreated())
                        .andReturn();
        long id = mapper.readTree(first.getResponse().getContentAsByteArray()).get("id").asLong();
        String path = "/api/resumes/" + id;
        byte[] preview =
                mvc.perform(get(path + "/preview"))
                        .andExpect(status().isOk())
                        .andExpect(header().string("X-Resume-Version", "" + id))
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray();
        mvc.perform(get(path + "/export/pdf")).andExpect(status().isOk());
        mvc.perform(get(path + "/export/docx")).andExpect(status().isOk());
        mvc.perform(post(path + "/approve"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvedAt").isNotEmpty());
        assertArrayEquals(
                preview,
                mvc.perform(get(path + "/export/pdf"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray());
        mvc.perform(get(path + "/export/docx"))
                .andExpect(status().isOk())
                .andExpect(
                        header().string(
                                        "Content-Disposition",
                                        "attachment; filename=curriculo-v" + id + ".docx"));
        var changed =
                new ResumeContent("Nome revisado", content().email(), "", "", List.of(), List.of());
        var next =
                mvc.perform(
                                post("/api/resumes")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(mapper.writeValueAsBytes(changed)))
                        .andExpect(status().isCreated())
                        .andReturn();
        long nextId =
                mapper.readTree(next.getResponse().getContentAsByteArray()).get("id").asLong();
        assertNotEquals(id, nextId);
        mvc.perform(get("/api/resumes/" + nextId + "/export/pdf")).andExpect(status().isOk());
        assertArrayEquals(
                preview,
                mvc.perform(get(path + "/export/pdf"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray());
        mvc.perform(get(path + "/export/html")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/resumes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        users.save(new User("Outro", "resume-other@example.com", "unused", UserRole.USER));
        for (String suffix : List.of("/preview", "/export/pdf", "/export/docx"))
            mvc.perform(
                            get(path + suffix)
                                    .with(
                                            org.springframework.security.test.web.servlet.request
                                                    .SecurityMockMvcRequestPostProcessors.user(
                                                    "resume-other@example.com")))
                    .andExpect(status().isNotFound());
        mvc.perform(
                        post(path + "/approve")
                                .with(
                                        org.springframework.security.test.web.servlet.request
                                                .SecurityMockMvcRequestPostProcessors.user(
                                                "resume-other@example.com")))
                .andExpect(status().isNotFound());
    }

    @Test
    void anonymousUsersCannotAccessResumes() throws Exception {
        mvc.perform(get("/api/resumes")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/resumes/templates")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/resumes/1/approve")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "version-names@example.com")
    void namesVersionsAndApprovesEveryVersionOnSave() throws Exception {
        var user =
                users.save(
                        new User("Pessoa", "version-names@example.com", "unused", UserRole.USER));
        var body = mapper.writeValueAsBytes(content());
        mvc.perform(
                        post("/api/resumes")
                                .param("name", "x".repeat(101))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isBadRequest());
        var created =
                mvc.perform(
                                post("/api/resumes")
                                        .param("name", "  Vagas Java  ")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(body))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.name").value("Vagas Java"))
                        .andExpect(jsonPath("$.approvedAt").isNotEmpty())
                        .andReturn();
        long id = mapper.readTree(created.getResponse().getContentAsByteArray()).get("id").asLong();
        mvc.perform(get("/api/resumes/" + id + "/export/pdf")).andExpect(status().isOk());
        mvc.perform(get("/api/resumes/" + id + "/export/docx")).andExpect(status().isOk());
        mvc.perform(
                        post("/api/resumes")
                                .param("name", "   ")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").isEmpty())
                .andExpect(jsonPath("$.approvedAt").isNotEmpty());
        assertEquals(
                2,
                jdbc.queryForObject(
                        "select count(*) from resume_versions where user_id = ?",
                        Integer.class,
                        user.getId()));
        assertEquals(
                0,
                jdbc.queryForObject(
                        "select count(*) from resume_versions where user_id = ? and approved_at is null",
                        Integer.class,
                        user.getId()));
        mvc.perform(get("/api/resumes")).andExpect(jsonPath("$[1].name").value("Vagas Java"));
    }

    @Test
    void allowsConsecutiveSavesWithoutManualApproval() {
        String email = "consecutive-versions@example.com";
        users.save(new User("Pessoa", email, "unused", UserRole.USER));
        var first = resumeService.create(content(), email, "First");
        var second = resumeService.create(content(), email, "Second");
        assertNotEquals(first.id(), second.id());
        assertNotNull(first.approvedAt());
        assertNotNull(second.approvedAt());
        assertEquals(2, resumeService.list(email).size());
    }

    @Test
    @WithMockUser(username = "edit-resume@example.com")
    void editsTheSelectedVersionAndReplacesItsItemsAndFilesWithoutCreatingAnother()
            throws Exception {
        var user =
                users.save(new User("Pessoa", "edit-resume@example.com", "unused", UserRole.USER));
        var start = java.time.LocalDate.of(2024, 1, 1);
        var populated =
                content()
                        .withItems(
                                List.of(
                                        new ResumeExperienceRequest(
                                                "Empresa",
                                                "Analista",
                                                start,
                                                null,
                                                true,
                                                "Atividades.")),
                                List.of(
                                        new ResumeEducationRequest(
                                                "Instituição",
                                                "Curso",
                                                "Graduação",
                                                "Em andamento",
                                                start,
                                                null)),
                                List.of(new ResumeSkillRequest("Java", "Técnica", "Avançado")),
                                List.of(new ResumeLanguageRequest("Português", "Nativo")),
                                List.of(
                                        new ResumeProjectRequest(
                                                "Projeto",
                                                "Projeto",
                                                "",
                                                "Descrição.",
                                                "https://example.com",
                                                null)));
        var first = resumeService.create(populated, "edit-resume@example.com", "Original");
        var createdAt =
                jdbc.queryForObject(
                        "select created_at from resume_versions where id = ?",
                        java.time.LocalDateTime.class,
                        first.id());
        var other = resumeService.create(content(), "edit-resume@example.com", "Outra versão");
        byte[] original = resumeService.file(first.id(), "pdf", false, "edit-resume@example.com");
        // Reuse every position to exercise replacement without unique-key conflicts.
        mvc.perform(
                        put("/api/resumes/" + first.id())
                                .param("name", "Atualizada")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsBytes(populated)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(first.id()))
                .andExpect(jsonPath("$.name").value("Atualizada"))
                .andExpect(jsonPath("$.approvedAt").isNotEmpty());
        for (String table :
                List.of(
                        "resume_experiences",
                        "resume_educations",
                        "resume_skills",
                        "resume_languages",
                        "resume_projects")) {
            assertEquals(
                    1,
                    jdbc.queryForObject(
                            "select count(*) from " + table + " where resume_version_id = ?",
                            Integer.class,
                            first.id()));
        }
        var changed =
                new ResumeContent(
                        "Nome atualizado", content().email(), "", "Recife", List.of(), List.of());
        mvc.perform(
                        put("/api/resumes/" + first.id())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsBytes(changed)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.name").value("Nome atualizado"))
                .andExpect(jsonPath("$.content.experiences.length()").value(0));
        for (String table :
                List.of(
                        "resume_experiences",
                        "resume_educations",
                        "resume_skills",
                        "resume_languages",
                        "resume_projects")) {
            assertEquals(
                    0,
                    jdbc.queryForObject(
                            "select count(*) from " + table + " where resume_version_id = ?",
                            Integer.class,
                            first.id()));
        }
        assertEquals(
                2,
                jdbc.queryForObject(
                        "select count(*) from resume_versions where user_id = ?",
                        Integer.class,
                        user.getId()));
        assertEquals(
                createdAt,
                jdbc.queryForObject(
                        "select created_at from resume_versions where id = ?",
                        java.time.LocalDateTime.class,
                        first.id()));
        byte[] updated = resumeService.file(first.id(), "pdf", false, "edit-resume@example.com");
        assertFalse(Arrays.equals(original, updated));
        try (var pdf = Loader.loadPDF(updated)) {
            assertTrue(new PDFTextStripper().getText(pdf).contains("Nome atualizado"));
            assertFalse(new PDFTextStripper().getText(pdf).contains("João Gonçalves"));
        }
        try (var word =
                        new XWPFDocument(
                                new ByteArrayInputStream(
                                        resumeService.file(
                                                first.id(),
                                                "docx",
                                                false,
                                                "edit-resume@example.com")));
                var extractor = new XWPFWordExtractor(word)) {
            assertTrue(extractor.getText().contains("Nome atualizado"));
        }
        var versions = resumeService.list("edit-resume@example.com");
        assertEquals(other.content(), versions.getFirst().content());
        users.save(
                new User("Outra pessoa", "edit-resume-other@example.com", "unused", UserRole.USER));
        mvc.perform(
                        put("/api/resumes/" + first.id())
                                .with(
                                        org.springframework.security.test.web.servlet.request
                                                .SecurityMockMvcRequestPostProcessors.user(
                                                "edit-resume-other@example.com"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsBytes(changed)))
                .andExpect(status().isNotFound());
        mvc.perform(
                        put("/api/resumes/" + first.id())
                                .param("name", "x".repeat(101))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsBytes(populated)))
                .andExpect(status().isBadRequest());
        assertEquals(changed, resumeService.list("edit-resume@example.com").getLast().content());
    }

    @Test
    void rendersEveryReferenceLayoutWithOnlyTheProvidedContent() throws Exception {
        assertEquals(4, templates.list().size());
        var output = Path.of("target", "resume-review", "templates");
        java.nio.file.Files.createDirectories(output);
        for (var template : templates.list()) {
            var files = renderer.render(content(), templates.layout(template.id()));
            try (var pdf = Loader.loadPDF(files.pdf());
                    var word = new XWPFDocument(new ByteArrayInputStream(files.docx()));
                    var extractor = new XWPFWordExtractor(word)) {
                String text = new PDFTextStripper().getText(pdf);
                assertTrue(text.contains(content().name()));
                assertFalse(text.contains("Wanderson"));
                assertEquals(
                        text.replaceAll("\\s+", ""), extractor.getText().replaceAll("\\s+", ""));
                assertEquals(
                        pdf.getNumberOfPages() - 1,
                        word.getParagraphs().stream().filter(p -> p.isPageBreak()).count());
                java.nio.file.Files.write(output.resolve(template.id() + ".pdf"), files.pdf());
                java.nio.file.Files.write(output.resolve(template.id() + ".docx"), files.docx());
                for (int page = 0; page < pdf.getNumberOfPages(); page++) {
                    ImageIO.write(
                            new PDFRenderer(pdf).renderImageWithDPI(page, 90),
                            "png",
                            output.resolve(template.id() + "-" + (page + 1) + ".png").toFile());
                }
            }
        }
        assertThrows(IllegalArgumentException.class, () -> templates.layout("../private"));
    }

    @Test
    @WithMockUser(username = "resume-templates@example.com")
    void previewsAndExportsTheSelectedTemplateWithOwnershipChecks() throws Exception {
        users.save(new User("Pessoa", "resume-templates@example.com", "unused", UserRole.USER));
        mvc.perform(get("/api/resumes/templates"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].id").value("azul"));
        var created =
                mvc.perform(
                                post("/api/resumes")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(mapper.writeValueAsBytes(content())))
                        .andExpect(status().isCreated())
                        .andReturn();
        long id = mapper.readTree(created.getResponse().getContentAsByteArray()).get("id").asLong();
        String path = "/api/resumes/" + id;
        mvc.perform(get(path + "/preview").param("template", "ats")).andExpect(status().isOk());
        mvc.perform(get(path + "/preview").param("template", "../private"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(path + "/export/pdf").param("template", "ats")).andExpect(status().isOk());
        mvc.perform(post(path + "/approve")).andExpect(status().isOk());
        for (var template : templates.list()) {
            byte[] preview =
                    mvc.perform(get(path + "/preview").param("template", template.id()))
                            .andExpect(status().isOk())
                            .andReturn()
                            .getResponse()
                            .getContentAsByteArray();
            byte[] exported =
                    mvc.perform(get(path + "/export/pdf").param("template", template.id()))
                            .andExpect(status().isOk())
                            .andReturn()
                            .getResponse()
                            .getContentAsByteArray();
            byte[] docx =
                    mvc.perform(get(path + "/export/docx").param("template", template.id()))
                            .andExpect(status().isOk())
                            .andReturn()
                            .getResponse()
                            .getContentAsByteArray();
            try (var first = Loader.loadPDF(preview);
                    var second = Loader.loadPDF(exported);
                    var word = new XWPFDocument(new ByteArrayInputStream(docx));
                    var extractor = new XWPFWordExtractor(word)) {
                assertEquals(
                        new PDFTextStripper().getText(first),
                        new PDFTextStripper().getText(second));
                assertEquals(
                        new PDFTextStripper().getText(first).replaceAll("\\s+", ""),
                        extractor.getText().replaceAll("\\s+", ""));
            }
            mvc.perform(
                            get(path + "/preview")
                                    .param("template", template.id())
                                    .with(
                                            org.springframework.security.test.web.servlet.request
                                                    .SecurityMockMvcRequestPostProcessors.user(
                                                    "resume-other@example.com")))
                    .andExpect(status().isNotFound());
        }
    }
}
