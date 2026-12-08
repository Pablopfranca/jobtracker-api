package com.jobtracker.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** Registro mínimo de uma eliminação: sem dados pessoais, só identificador e data. */
@Entity
@Table(name = "account_erasures")
public class AccountErasure {
    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "erased_at", nullable = false)
    private LocalDateTime erasedAt;

    protected AccountErasure() {}

    public AccountErasure(Long userId, LocalDateTime erasedAt) {
        this.userId = userId;
        this.erasedAt = erasedAt;
    }

    public Long getUserId() {
        return userId;
    }

    public LocalDateTime getErasedAt() {
        return erasedAt;
    }
}
