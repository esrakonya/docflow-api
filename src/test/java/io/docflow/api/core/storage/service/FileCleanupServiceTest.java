package io.docflow.api.core.storage.service;

import io.docflow.api.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

// The retention period comes from configuration; 0 means files are kept forever.
@ExtendWith(MockitoExtension.class)
class FileCleanupServiceTest {

    @Mock
    private StorageService storageService;

    private FileCleanupService serviceWithRetention(int days) {
        AppProperties appProperties = new AppProperties();
        appProperties.getStorage().setRetentionDays(days);
        return new FileCleanupService(storageService, appProperties);
    }

    @Test
    void usesConfiguredRetentionDays() {

        FileCleanupService service = serviceWithRetention(7);
        service.runScheduledCleanup();

        verify(storageService).cleanup(7);
    }

    @Test
    void zeroRetentionKeepsFiles() {

        FileCleanupService service = serviceWithRetention(0);
        service.runScheduledCleanup();

        verifyNoInteractions(storageService);
    }
}
