package com.jobtracker.service;

import com.jobtracker.dto.ApplicationHistoryResponse;
import com.jobtracker.dto.ApplicationNoteRequest;
import com.jobtracker.dto.ApplicationNoteResponse;
import com.jobtracker.dto.ApplicationRequest;
import com.jobtracker.dto.ApplicationResponse;
import com.jobtracker.dto.ApplicationResumeFileResponse;
import com.jobtracker.dto.ApplicationStageChange;
import com.jobtracker.entity.ApplicationHistory;
import com.jobtracker.entity.ApplicationNote;
import com.jobtracker.entity.ApplicationResumeFile;
import com.jobtracker.entity.ApplicationStage;
import com.jobtracker.entity.Company;
import com.jobtracker.entity.JobApplication;
import com.jobtracker.entity.User;
import com.jobtracker.enums.CompanyApprovalStatus;
import com.jobtracker.repository.ApplicationRepository;
import com.jobtracker.repository.ApplicationResumeFileRepository;
import com.jobtracker.repository.CompanyRepository;
import com.jobtracker.repository.HistoryRepository;
import com.jobtracker.repository.NoteRepository;
import com.jobtracker.repository.StageRepository;
import com.jobtracker.repository.UserRepository;
import java.io.IOException;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ApplicationService {
    private final ApplicationRepository apps;
    private final CompanyRepository companies;
    private final StageRepository stages;
    private final HistoryRepository histories;
    private final NoteRepository notes;
    private final UserRepository users;
    private final ApplicationResumeFileRepository resumeFiles;

    public ApplicationService(
            ApplicationRepository a,
            CompanyRepository c,
            StageRepository s,
            HistoryRepository h,
            NoteRepository n,
            UserRepository u,
            ApplicationResumeFileRepository resumeFiles) {
        apps = a;
        companies = c;
        stages = s;
        histories = h;
        notes = n;
        users = u;
        this.resumeFiles = resumeFiles;
    }

    @Transactional
    public ApplicationResponse createWithResume(
            ApplicationRequest request, MultipartFile file, String email) {
        var application = create(request, email);
        saveResume(application.id(), file, email);
        return application;
    }

    @Transactional
    public ApplicationResumeFileResponse saveResume(Long id, MultipartFile file, String email) {
        owned(id, email);
        if (file == null || file.isEmpty() || file.getSize() > 5 * 1024 * 1024)
            throw new IllegalArgumentException("Selecione um currículo em PDF de até 5 MB.");
        String name =
                Optional.ofNullable(file.getOriginalFilename())
                        .orElse("curriculo.pdf")
                        .replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "").trim();
        if (name.length() > 180 || !name.toLowerCase(Locale.ROOT).endsWith(".pdf"))
            throw new IllegalArgumentException(
                    "O currículo deve ser um arquivo PDF com nome de até 180 caracteres.");
        try {
            byte[] content = file.getBytes();
            try (var pdf = Loader.loadPDF(content)) {
                if (pdf.isEncrypted() || pdf.getNumberOfPages() == 0)
                    throw new IllegalArgumentException(
                            "Envie um PDF com páginas e sem proteção por senha.");
            }
            return resumeInfo(resumeFiles.save(new ApplicationResumeFile(id, name, content)));
        } catch (IOException exception) {
            throw new IllegalArgumentException(
                    "Não foi possível ler o arquivo. Envie um PDF válido e sem senha.");
        }
    }

    @Transactional(readOnly = true)
    public ApplicationResumeFileResponse resumeMetadata(Long id, String email) {
        owned(id, email);
        return resumeFiles.findById(id).map(this::resumeInfo).orElse(null);
    }

    @Transactional(readOnly = true)
    public ApplicationResumeFile resumeFile(Long id, String email) {
        owned(id, email);
        return resumeFiles
                .findById(id)
                .orElseThrow(() -> new NoSuchElementException("Currículo não encontrado."));
    }

    private ApplicationResumeFileResponse resumeInfo(ApplicationResumeFile file) {
        return new ApplicationResumeFileResponse(
                file.getFileName(), file.getContent().length, file.getUploadedAt());
    }

    private User user(String email) {
        return users.findByEmailIgnoreCase(email).orElseThrow();
    }

    private JobApplication owned(Long id, String email) {
        var a =
                apps.findById(id)
                        .filter(record -> !record.isDeleted())
                        .orElseThrow(
                                () -> new NoSuchElementException("Candidatura não encontrada."));
        if (!a.getUser().getEmail().equalsIgnoreCase(email))
            throw new org.springframework.security.access.AccessDeniedException(
                    "Candidatura pertence a outro usuário.");
        return a;
    }

    private Company company(Long id, User u) {
        var c =
                companies
                        .findById(id)
                        .filter(record -> !record.isDeleted())
                        .orElseThrow(() -> new NoSuchElementException("Empresa não encontrada."));
        if (c.getApprovalStatus() != CompanyApprovalStatus.APPROVED
                && (c.getCreatedBy() == null || !c.getCreatedBy().getId().equals(u.getId())))
            throw new IllegalArgumentException(
                    "Empresa ainda não está disponível para este usuário.");
        return c;
    }

    private ApplicationStage stage(Long id) {
        var s =
                stages.findById(id)
                        .orElseThrow(() -> new NoSuchElementException("Etapa não encontrada."));
        if (s.getSystemKey() == null || !s.isActive())
            throw new IllegalArgumentException("Etapa inválida ou indisponível.");
        return s;
    }

    private ApplicationResponse dto(JobApplication a) {
        return new ApplicationResponse(
                a.getId(),
                a.getCompany().getId(),
                a.getCompany().getName(),
                a.getStage().getId(),
                a.getStage().getName(),
                a.getStage().getColor(),
                a.getStage().isFinal(),
                a.getJobTitle(),
                a.getSalary(),
                a.getExpectedSalary(),
                a.getJobUrl(),
                a.getDescription(),
                a.getAppliedAt());
    }

    @Transactional
    public ApplicationResponse create(ApplicationRequest r, String email) {
        User u = user(email);
        var c = company(r.companyId(), u);
        var s =
                stages.findBySystemKey("WAITING_RESPONSE")
                        .filter(ApplicationStage::isActive)
                        .orElseThrow(
                                () ->
                                        new IllegalStateException(
                                                "A etapa inicial está indisponível."));
        var a =
                apps.save(
                        new JobApplication(
                                u,
                                c,
                                s,
                                r.jobTitle(),
                                r.salary(),
                                r.expectedSalary(),
                                r.jobUrl(),
                                r.description(),
                                r.appliedAt()));
        histories.save(new ApplicationHistory(a, null, s, u, "Candidatura registrada."));
        return dto(a);
    }

    @Transactional(readOnly = true)
    public List<ApplicationResponse> list(String email) {
        return apps.findByUserIdAndDeletedAtIsNullOrderByAppliedAtDesc(user(email).getId()).stream()
                .map(this::dto)
                .toList();
    }

    @Transactional(readOnly = true)
    public ApplicationResponse get(Long id, String email) {
        return dto(owned(id, email));
    }

    @Transactional
    public ApplicationResponse update(Long id, ApplicationRequest r, String email) {
        User u = user(email);
        var a = owned(id, email);
        var old = a.getStage();
        var next =
                r.stageId() == null || a.getStage().getId().equals(r.stageId())
                        ? a.getStage()
                        : stage(r.stageId());
        var c =
                a.getCompany().getId().equals(r.companyId())
                        ? a.getCompany()
                        : company(r.companyId(), u);
        a.update(
                c,
                next,
                r.jobTitle(),
                r.salary(),
                r.expectedSalary(),
                r.jobUrl(),
                r.description(),
                r.appliedAt());
        if (!old.getId().equals(next.getId()))
            histories.save(
                    new ApplicationHistory(
                            a,
                            old,
                            next,
                            u,
                            r.stageNotes() == null || r.stageNotes().isBlank()
                                    ? "Etapa alterada durante a atualização."
                                    : r.stageNotes().trim()));
        return dto(a);
    }

    @Transactional
    public ApplicationResponse changeStage(Long id, ApplicationStageChange r, String email) {
        User u = user(email);
        var a = owned(id, email);
        var next = stage(r.stageId());
        var old = a.getStage();
        if (old.getId().equals(next.getId()))
            throw new IllegalStateException("A candidatura já está nesta etapa.");
        a.update(
                a.getCompany(),
                next,
                a.getJobTitle(),
                a.getSalary(),
                a.getExpectedSalary(),
                a.getJobUrl(),
                a.getDescription(),
                a.getAppliedAt());
        histories.save(new ApplicationHistory(a, old, next, u, r.notes()));
        return dto(a);
    }

    @Transactional
    public void delete(Long id, String email) {
        owned(id, email).softDelete();
    }

    @Transactional(readOnly = true)
    public List<ApplicationHistoryResponse> history(Long id, String email) {
        owned(id, email);
        return histories.findByApplicationIdOrderByChangedAtDesc(id).stream()
                .map(
                        h ->
                                new ApplicationHistoryResponse(
                                        h.getId(),
                                        h.getPreviousStage() == null
                                                ? null
                                                : h.getPreviousStage().getId(),
                                        h.getPreviousStage() == null
                                                ? null
                                                : h.getPreviousStage().getName(),
                                        h.getNewStage().getId(),
                                        h.getNewStage().getName(),
                                        h.getChangedBy().getName(),
                                        h.getNotes(),
                                        h.getChangedAt()))
                .toList();
    }

    @Transactional
    public ApplicationNoteResponse addNote(Long id, ApplicationNoteRequest r, String email) {
        var a = owned(id, email);
        var u = user(email);
        var n = notes.save(new ApplicationNote(a, u, r.content()));
        return new ApplicationNoteResponse(
                n.getId(), n.getContent(), u.getName(), n.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public List<ApplicationNoteResponse> listNotes(Long id, String email) {
        owned(id, email);
        return notes.findByApplicationIdOrderByCreatedAtDesc(id).stream()
                .map(
                        n ->
                                new ApplicationNoteResponse(
                                        n.getId(),
                                        n.getContent(),
                                        n.getUser().getName(),
                                        n.getCreatedAt()))
                .toList();
    }

    private ApplicationNote ownedNote(Long id, Long noteId, String email) {
        owned(id, email);
        return notes.findByIdAndApplicationId(noteId, id)
                .orElseThrow(() -> new NoSuchElementException("Observação não encontrada."));
    }

    @Transactional
    public ApplicationNoteResponse updateNote(
            Long id, Long noteId, ApplicationNoteRequest r, String email) {
        var n = ownedNote(id, noteId, email);
        n.updateContent(r.content());
        return new ApplicationNoteResponse(
                n.getId(), n.getContent(), n.getUser().getName(), n.getCreatedAt());
    }

    @Transactional
    public void deleteNote(Long id, Long noteId, String email) {
        notes.delete(ownedNote(id, noteId, email));
    }
}
