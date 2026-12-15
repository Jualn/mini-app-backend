package cn.jualn.miniapp.module.media.service.upload;

import cn.jualn.miniapp.module.media.service.learning.LearningMaterialService;
import cn.jualn.miniapp.module.media.service.points.PointMaterialService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class MediaUploadCleanupTask {

    private final MediaUploadRecordService uploadRecordService;
    private final PointMaterialService pointMaterials;
    private final LearningMaterialService learningMaterials;

    @Scheduled(cron = "0 */10 * * * ?", zone = "Asia/Shanghai")
    public void cleanupExpiredUploads() {
        int cleaned = uploadRecordService.cleanupExpiredBatch();
        cleaned += pointMaterials.cleanupExpiredBatch();
        cleaned += learningMaterials.cleanupExpiredBatch();
        if (cleaned > 0) {
            log.info("[MediaUploadCleanupTask] 清理完成，count={}", cleaned);
        }
    }
}
