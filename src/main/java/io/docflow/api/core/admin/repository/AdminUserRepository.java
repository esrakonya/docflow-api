package io.docflow.api.core.admin.repository;

import io.docflow.api.core.admin.entity.AdminUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AdminUserRepository extends JpaRepository<AdminUser, UUID> {
    Optional<AdminUser> findByUserName(String userName);

    List<AdminUser> findByUserNameNot(String userName);
}
