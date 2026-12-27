package cn.jualn.miniapp.module.activity.model.management;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Counts relate to formal assignments and effective recognition, never draft placements. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record VolunteerProgress(int registeredCount, int attendedCount, int attendanceCount, long totalMinutes,
                                int pendingCount, int assignedCount, int absentCount, boolean completed,
                                String completionReason, Boolean recruitmentPaused, Boolean hasDraftChanges,
                                Boolean published, Boolean multiSession) {}
