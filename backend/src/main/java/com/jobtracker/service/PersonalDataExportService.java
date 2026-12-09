package com.jobtracker.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobtracker.entity.ApplicationHistory;
import com.jobtracker.entity.ApplicationNote;
import com.jobtracker.entity.Company;
import com.jobtracker.entity.JobApplication;
import com.jobtracker.entity.User;
import com.jobtracker.exception.TooManyRequestsException;
import com.jobtracker.repository.ApplicationRepository;
import com.jobtracker.repository.CompanyRepository;
import com.jobtracker.repository.HistoryRepository;
import com.jobtracker.repository.NoteRepository;
import com.jobtracker.repository.UserRepository;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Exporta somente os dados do próprio titular. Não há caminho para exportar dados de outro usuário,
 * nem mesmo para SUPER_ADMIN.
 */
@Service
public class PersonalDataExportService {
    private static final int EXPORT_LIMIT = 5;
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final List<String> APPLICATION_COLUMNS =
            List.of(
                    "id",
                    "empresa",
                    "empresaId",
                    "etapa",
                    "cargo",
                    "salario",
                    "pretensaoSalarial",
                    "url",
                    "descricao",
                    "dataCandidatura",
                    "criadaEm",
                    "atualizadaEm",
                    "excluidaEm");
    private static final List<String> HISTORY_COLUMNS =
            List.of(
                    "candidaturaId",
                    "etapaAnterior",
                    "etapaNova",
                    "alteradoPor",
                    "observacoes",
                    "alteradoEm");
    private static final List<String> NOTE_COLUMNS =
            List.of("candidaturaId", "conteudo", "autor", "criadaEm");
    private static final List<String> COMPANY_COLUMNS =
            List.of(
                    "id",
                    "nome",
                    "cnpj",
                    "site",
                    "descricao",
                    "situacao",
                    "motivoRevisao",
                    "revisadaEm",
                    "criadaEm",
                    "excluidaEm");
    private static final String README_TEXT =
            """
            Exportação de dados pessoais do JobTracker

            dados.json: todos os dados da conta, em JSON (UTF-8).
            candidaturas.csv, historico.csv, observacoes.csv e empresas.csv: as mesmas
            informações em tabelas. Separador: ponto e vírgula. Codificação: UTF-8 com BOM.

            Inclui candidaturas e empresas excluídas que ainda não foram eliminadas
            definitivamente. Nesses registros, a data de exclusão está preenchida.
            Não inclui senha, tokens de acesso nem dados de outros usuários.
            """;

    private final UserRepository users;
    private final ApplicationRepository apps;
    private final NoteRepository notes;
    private final HistoryRepository histories;
    private final CompanyRepository companies;
    private final PasswordEncoder passwordEncoder;
    private final SlidingWindowRateLimiter rateLimiter;
    private final ObjectMapper mapper;
    private final com.jobtracker.repository.ApplicationResumeFileRepository resumeFiles;

    public PersonalDataExportService(
            UserRepository users,
            ApplicationRepository apps,
            NoteRepository notes,
            HistoryRepository histories,
            CompanyRepository companies,
            PasswordEncoder passwordEncoder,
            SlidingWindowRateLimiter rateLimiter,
            ObjectMapper mapper,
            com.jobtracker.repository.ApplicationResumeFileRepository resumeFiles) {
        this.users = users;
        this.apps = apps;
        this.notes = notes;
        this.histories = histories;
        this.companies = companies;
        this.passwordEncoder = passwordEncoder;
        this.rateLimiter = rateLimiter;
        this.mapper = mapper;
        this.resumeFiles = resumeFiles;
    }

    @Transactional(readOnly = true)
    public byte[] export(String password, String email) {
        User user = users.findByEmailIgnoreCase(email).orElseThrow();
        if (!rateLimiter.allow("export:" + user.getId(), EXPORT_LIMIT, 3600)) {
            throw new TooManyRequestsException("Muitas exportações. Tente novamente mais tarde.");
        }
        if (!passwordEncoder.matches(password, user.getPassword())) {
            throw new IllegalArgumentException("A senha atual está incorreta.");
        }

        List<Map<String, Object>> applications =
                apps.findByUserIdOrderByAppliedAtDesc(user.getId()).stream()
                        .map(this::applicationRow)
                        .toList();
        List<Map<String, Object>> history =
                histories.findByApplicationUserId(user.getId()).stream()
                        .map(this::historyRow)
                        .toList();
        List<Map<String, Object>> notesRows =
                notes.findByApplicationUserId(user.getId()).stream().map(this::noteRow).toList();
        List<Map<String, Object>> companyRows =
                companies.findByCreatedById(user.getId()).stream().map(this::companyRow).toList();

        Map<String, Object> json = new LinkedHashMap<>();
        json.put("geradoEm", LocalDateTime.now().format(DATE_TIME));
        json.put(
                "titular",
                row(
                        "id",
                        user.getId(),
                        "nome",
                        user.getName(),
                        "email",
                        user.getEmail(),
                        "perfil",
                        user.getRole().name(),
                        "criadaEm",
                        user.getCreatedAt(),
                        "imagemPerfil",
                        user.getProfileImage()));
        json.put("candidaturas", applications);
        json.put("historico", history);
        json.put("observacoes", notesRows);
        json.put("empresas", companyRows);

        try {
            var entries =
                    new LinkedHashMap<String, byte[]>(
                            Map.of(
                                    "dados.json",
                                    mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(json),
                                    "candidaturas.csv",
                                    csvTable(APPLICATION_COLUMNS, applications),
                                    "historico.csv",
                                    csvTable(HISTORY_COLUMNS, history),
                                    "observacoes.csv",
                                    csvTable(NOTE_COLUMNS, notesRows),
                                    "empresas.csv",
                                    csvTable(COMPANY_COLUMNS, companyRows),
                                    "LEIA-ME.txt",
                                    README_TEXT.getBytes(StandardCharsets.UTF_8)));
            for (var file :
                    resumeFiles.findByApplicationIdIn(
                            applications.stream()
                                    .map(application -> (Long) application.get("id"))
                                    .toList())) {
                entries.put(
                        "curriculos/" + file.getApplicationId() + "-" + file.getFileName(),
                        file.getContent());
            }
            return zip(entries);
        } catch (IOException exception) {
            throw new IllegalStateException("Não foi possível gerar a exportação.");
        }
    }

    private Map<String, Object> applicationRow(JobApplication application) {
        return row(
                "id",
                application.getId(),
                "empresa",
                application.getCompany().getName(),
                "empresaId",
                application.getCompany().getId(),
                "etapa",
                application.getStage().getName(),
                "cargo",
                application.getJobTitle(),
                "salario",
                application.getSalary(),
                "pretensaoSalarial",
                application.getExpectedSalary(),
                "url",
                application.getJobUrl(),
                "descricao",
                application.getDescription(),
                "dataCandidatura",
                application.getAppliedAt(),
                "criadaEm",
                application.getCreatedAt(),
                "atualizadaEm",
                application.getUpdatedAt(),
                "excluidaEm",
                application.getDeletedAt());
    }

    private Map<String, Object> historyRow(ApplicationHistory history) {
        return row(
                "candidaturaId",
                history.getApplication().getId(),
                "etapaAnterior",
                history.getPreviousStage() == null ? null : history.getPreviousStage().getName(),
                "etapaNova",
                history.getNewStage().getName(),
                "alteradoPor",
                history.getChangedBy().getName(),
                "observacoes",
                history.getNotes(),
                "alteradoEm",
                history.getChangedAt());
    }

    private Map<String, Object> noteRow(ApplicationNote note) {
        return row(
                "candidaturaId",
                note.getApplication().getId(),
                "conteudo",
                note.getContent(),
                "autor",
                note.getUser().getName(),
                "criadaEm",
                note.getCreatedAt());
    }

    private Map<String, Object> companyRow(Company company) {
        return row(
                "id",
                company.getId(),
                "nome",
                company.getName(),
                "cnpj",
                company.getCnpj(),
                "site",
                company.getWebsite(),
                "descricao",
                company.getDescription(),
                "situacao",
                company.getApprovalStatus().name(),
                "motivoRevisao",
                company.getReviewNotes(),
                "revisadaEm",
                company.getReviewedAt(),
                "criadaEm",
                company.getCreatedAt(),
                "excluidaEm",
                company.getDeletedAt());
    }

    private static Map<String, Object> row(Object... keyValues) {
        var map = new LinkedHashMap<String, Object>();
        for (int index = 0; index < keyValues.length; index += 2) {
            map.put((String) keyValues[index], keyValues[index + 1]);
        }
        return map;
    }

    private static byte[] csvTable(List<String> columns, List<Map<String, Object>> rows) {
        var out = new StringBuilder("\uFEFF");
        out.append(String.join(";", columns)).append("\r\n");
        for (var row : rows) {
            var cells = new ArrayList<String>();
            for (var column : columns) {
                cells.add(quote(csvValue(row.get(column))));
            }
            out.append(String.join(";", cells)).append("\r\n");
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String csvValue(Object value) {
        if (value == null) return "";
        if (value instanceof LocalDateTime dateTime) return dateTime.format(DATE_TIME);
        if (value instanceof LocalDate date) return date.format(DATE);
        if (value instanceof BigDecimal number) return number.toPlainString();
        return value.toString();
    }

    private static String quote(String value) {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private static byte[] zip(Map<String, byte[]> files) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            for (var file : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(file.getKey()));
                zip.write(file.getValue());
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
}
