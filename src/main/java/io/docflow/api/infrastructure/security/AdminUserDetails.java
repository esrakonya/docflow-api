package io.docflow.api.infrastructure.security;

import io.docflow.api.core.admin.entity.AdminUser;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

import java.io.Serial;
import java.util.List;

/**
 * The principal of an admin panel session. It remembers the admin's token version at
 * login, so the session can be ended when the password changes, like an admin JWT.
 */
@Getter
@EqualsAndHashCode(callSuper = true)
public class AdminUserDetails extends User {

    @Serial
    private static final long serialVersionUID = 1L;

    private final int tokenVersion;

    public AdminUserDetails(String username, String passwordHash, String role, int tokenVersion) {
        super(username, passwordHash, List.of(new SimpleGrantedAuthority(role)));
        this.tokenVersion = tokenVersion;
    }

    public static AdminUserDetails from(AdminUser admin) {
        return new AdminUserDetails(admin.getUserName(), admin.getPassword(), admin.getRole(), admin.getTokenVersion());
    }
}
