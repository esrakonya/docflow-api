package io.docflow.api.infrastructure.security;

import io.docflow.api.core.admin.entity.AdminUser;
import io.docflow.api.core.admin.repository.AdminUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * The one rule for admin JWTs and admin panel sessions: a credential still counts only
 * while its admin exists and its token version is the admin's current one.
 */
@Component
@RequiredArgsConstructor
public class CurrentAdminLookup {

    private final AdminUserRepository adminUserRepository;

    /**
     * @param tokenVersion the version stored in the token or session; null for ones
     *                     issued before versions existed, which are never accepted
     * @return the admin, or empty if the credential has been revoked
     */
    public Optional<AdminUser> findCurrent(String username, Integer tokenVersion) {
        if (tokenVersion == null) {
            return Optional.empty();
        }
        return adminUserRepository.findByUserName(username)
                .filter(admin -> admin.getTokenVersion() == tokenVersion);
    }
}
