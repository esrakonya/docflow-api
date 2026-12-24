package io.docflow.api.core.admin.service;

import io.docflow.api.core.admin.entity.AdminUser;
import io.docflow.api.core.admin.repository.AdminUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Owns the "does an admin user exist, and if not, create one" decision.
 * <p>+ * Deliberately framework-thin: no {@code @Value}, no {@link org.springframework.boot.CommandLineRunner}.
 * Callers (e.g. a startup runner) pass in the desired username/password; this class only knows
 * how to look up, hash and persist. That split is what makes it testable with plain Mockito,
 * without a Spring context.
 */
@Service
@RequiredArgsConstructor
public class AdminSeedService {

    public static final String ADMIN_ROLE = "ROLE_ADMIN";

    private final AdminUserRepository adminUserRepository;
    private final PasswordEncoder passwordEncoder;

    public enum SeedResult {
        CREATED,
        ALREADY_EXISTS,
        PASSWORD_CHANGED
    }

    /**
     * Ensures an admin user with {@code username} exists and has {@code rawPassword}.
     * The configured password is the source of truth: if it no longer matches the stored
     * hash, the password is updated and every token issued with the old one is revoked.
     *
     * @return CREATED if a new admin was persisted, PASSWORD_CHANGED if an existing admin's
     * password was updated, ALREADY_EXISTS if nothing had to change
     */
    public SeedResult seeAdmin(String username, String rawPassword) {
        Optional<AdminUser> existing = adminUserRepository.findByUserName(username);

        if (existing.isEmpty()) {
            AdminUser admin = AdminUser.builder()
                    .userName(username)
                    .password(passwordEncoder.encode(rawPassword))
                    .role(ADMIN_ROLE)
                    .createdAt(OffsetDateTime.now())
                    .build();
            adminUserRepository.save(admin);
            return SeedResult.CREATED;
        }

        AdminUser admin = existing.get();
        if (passwordEncoder.matches(rawPassword, admin.getPassword())) {
            return SeedResult.ALREADY_EXISTS;
        }

        admin.changePassword(passwordEncoder.encode(rawPassword));
        adminUserRepository.save(admin);
        return SeedResult.PASSWORD_CHANGED;
    }

    /**
     * Deletes every admin except {@code username}. ADMIN_USERNAME names the only admin, so
     * an account left from an earlier value must not keep working with its old password.
     * Its tokens and sessions stop working too, because they are checked against the
     * admin's record on every request.
     *
     * @return the usernames that were removed
     */
    public List<String> removeOtherAdmins(String username) {
        List<AdminUser> others = adminUserRepository.findByUserNameNot(username);
        if (others.isEmpty()) {
            return List.of();
        }
        adminUserRepository.deleteAll(others);
        return others.stream().map(AdminUser::getUserName).toList();
    }
}
