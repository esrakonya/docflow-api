package io.docflow.api.core.storage.service;

import io.docflow.api.config.AppProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;


@Service
@RequiredArgsConstructor
@Slf4j
public class FileCleanupService {

    private final StorageService storageService;
    private final AppProperties appProperties;

    @Scheduled(cron = "0 0 3 * * ?")
    public void runScheduledCleanup() {
        int retentionDays = appProperties.getStorage().getRetentionDays();
        if (retentionDays == 0) {
            log.info("File retention is 0 days; scheduled cleanup is disabled.");
            return;
        }

        log.info("Starting scheduled storage cleanup task. Retention period: {} days", retentionDays);

        try {
            int deletedFilesCount = storageService.cleanup(retentionDays);
            log.info("Scheduled cleanup completed. Removed {} files/objects.", deletedFilesCount);
        } catch (Exception e) {
            log.error("Critical error during scheduled cleanup!", e);
        }
    }
}
