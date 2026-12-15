package cn.jualn.miniapp.module.learningtask.service.publication;

import java.time.LocalDateTime;

public record AdjustDeadlineCommand(LocalDateTime firstDeadline, String reason) {
}
