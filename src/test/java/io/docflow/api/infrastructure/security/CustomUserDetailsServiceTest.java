package io.docflow.api.infrastructure.security;

import io.docflow.api.core.admin.repository.AdminUserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class CustomUserDetailsServiceTest {

    @Mock private AdminUserRepository adminUserRepository;
    @InjectMocks private CustomUserDetailsService service;

    @Test
    void unknownUsernameIsNotWrittenToLogsOrErrorMessage(CapturedOutput output) {
        String typedByMistake = "MySecretPassword!";
        when(adminUserRepository.findByUserName(typedByMistake)).thenReturn(Optional.empty());

        UsernameNotFoundException ex = assertThrows(UsernameNotFoundException.class,
                () -> service.loadUserByUsername(typedByMistake));

        assertThat(ex.getMessage()).doesNotContain(typedByMistake);
        assertThat(output).doesNotContain(typedByMistake);
        assertThat(output).containsPattern("WARN.*Admin login failed: unknown username");
    }
}
