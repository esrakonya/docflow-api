package io.docflow.api.core.admin.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "admin_users")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AdminUser {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "username", nullable = false, unique = true)
    private String userName;

    @Column(name = "password_hash", nullable = false)
    private String password;

    private String role;
    private OffsetDateTime createdAt;

    /** Copied into every JWT issued to this admin; a token with an older number is rejected. */
    @Column(name = "token_version", nullable = false)
    @Builder.Default
    private int tokenVersion = 0;

    /** A new password always revokes the tokens issued with the old one. */
    public void changePassword(String newPasswordHash) {
        this.password = newPasswordHash;
        this.tokenVersion++;
    }
}
