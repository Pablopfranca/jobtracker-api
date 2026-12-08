package com.jobtracker.service;

import com.jobtracker.entity.AccountErasure;
import com.jobtracker.entity.Company;
import com.jobtracker.entity.JobApplication;
import com.jobtracker.entity.User;
import com.jobtracker.enums.CompanyApprovalStatus;
import com.jobtracker.repository.AccountErasureRepository;
import com.jobtracker.repository.ApplicationRepository;
import com.jobtracker.repository.CompanyRepository;
import com.jobtracker.repository.EmailChangeTokenRepository;
import com.jobtracker.repository.HistoryRepository;
import com.jobtracker.repository.NoteRepository;
import com.jobtracker.repository.PasswordResetTokenRepository;
import com.jobtracker.repository.UserRepository;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Aplica a política de retenção: elimina contas, registros excluídos e tokens vencidos. */
@Service
public class RetentionService {
    private static final Logger logger = LoggerFactory.getLogger(RetentionService.class);
    private final UserRepository users;
    private final ApplicationRepository apps;
    private final CompanyRepository companies;
    private final NoteRepository notes;
    private final HistoryRepository histories;
    private final PasswordResetTokenRepository resetTokens;
    private final EmailChangeTokenRepository emailTokens;
    private final AccountErasureRepository erasures;

    public RetentionService(
            UserRepository users,
            ApplicationRepository apps,
            CompanyRepository companies,
            NoteRepository notes,
            HistoryRepository histories,
            PasswordResetTokenRepository resetTokens,
            EmailChangeTokenRepository emailTokens,
            AccountErasureRepository erasures) {
        this.users = users;
        this.apps = apps;
        this.companies = companies;
        this.notes = notes;
        this.histories = histories;
        this.resetTokens = resetTokens;
        this.emailTokens = emailTokens;
        this.erasures = erasures;
    }

    @Scheduled(cron = "${app.retention.cron:0 0 3 * * *}")
    @Transactional
    public void runScheduled() {
        runAt(LocalDateTime.now());
    }

    @Transactional
    public void runAt(LocalDateTime now) {
        // Uma restauração de backup pode trazer de volta contas já excluídas: reaplica a exclusão.
        int reapplied = 0;
        for (AccountErasure erasure : erasures.findAll()) {
            var restored = users.findById(erasure.getUserId());
            if (restored.isPresent()) {
                eraseAccount(restored.get(), now);
                reapplied++;
            }
        }

        int accounts = 0;
        for (User user :
                users.findByDeletionRequestedAtBefore(
                        now.minusDays(RetentionPolicy.ACCOUNT_GRACE_DAYS))) {
            eraseAccount(user, now);
            accounts++;
        }

        int applications = 0;
        for (JobApplication application :
                apps.findByDeletedAtBefore(now.minusDays(RetentionPolicy.SOFT_DELETE_DAYS))) {
            deleteApplication(application);
            applications++;
        }
        apps.flush();

        int removedCompanies = 0;
        for (Company company :
                companies.findByDeletedAtBefore(now.minusDays(RetentionPolicy.SOFT_DELETE_DAYS))) {
            // Empresa ainda referenciada por alguma candidatura só é eliminada quando ela sair.
            if (company.getApprovalStatus() != CompanyApprovalStatus.APPROVED
                    && !apps.existsByCompanyId(company.getId())) {
                companies.delete(company);
                removedCompanies++;
            }
        }

        var tokenCutoff = now.minusDays(RetentionPolicy.EXPIRED_TOKEN_DAYS);
        resetTokens.deleteByExpiresAtBefore(tokenCutoff);
        emailTokens.deleteByExpiresAtBefore(tokenCutoff);
        erasures.deleteByErasedAtBefore(now.minusDays(RetentionPolicy.ERASURE_RECORD_DAYS));

        logger.info(
                "Retenção aplicada: {} conta(s) reaplicada(s), {} conta(s), {} candidatura(s) e {} empresa(s) eliminadas.",
                reapplied,
                accounts,
                applications,
                removedCompanies);
    }

    private void eraseAccount(User user, LocalDateTime now) {
        Long userId = user.getId();
        for (JobApplication application : apps.findByUserId(userId)) {
            deleteApplication(application);
        }
        apps.flush();

        for (Company company : companies.findByCreatedById(userId)) {
            // Empresa aprovada, ou ainda usada por outra conta, continua existindo sem criador.
            if (company.getApprovalStatus() == CompanyApprovalStatus.APPROVED
                    || apps.existsByCompanyId(company.getId())) {
                company.detachCreator();
            } else {
                companies.delete(company);
            }
        }
        companies.flush();

        for (Company company : companies.findByReviewedById(userId)) {
            company.detachReviewer();
        }
        companies.flush();

        resetTokens.deleteAll(resetTokens.findByUserId(userId));
        emailTokens.deleteAll(emailTokens.findByUserId(userId));
        erasures.save(new AccountErasure(userId, now));
        users.delete(user);
    }

    private void deleteApplication(JobApplication application) {
        notes.deleteAll(notes.findByApplicationId(application.getId()));
        histories.deleteAll(histories.findByApplicationId(application.getId()));
        apps.delete(application);
    }
}
