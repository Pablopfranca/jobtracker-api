package com.jobtracker.service;

/** Prazos da política de retenção descrita em backend/README.md (seção "Dados pessoais"). */
public final class RetentionPolicy {
    /** Carência entre o pedido de exclusão de conta e a eliminação definitiva. */
    public static final int ACCOUNT_GRACE_DAYS = 30;

    /**
     * Prazo para eliminar candidaturas e empresas pendentes ou rejeitadas já excluídas logicamente.
     */
    public static final int SOFT_DELETE_DAYS = 365;

    /** Prazo para apagar tokens de recuperação e de troca de e-mail depois de expirados. */
    public static final int EXPIRED_TOKEN_DAYS = 7;

    /** Prazo de guarda do registro mínimo de eliminação, igual à rotação dos backups. */
    public static final int ERASURE_RECORD_DAYS = 90;

    private RetentionPolicy() {}
}
