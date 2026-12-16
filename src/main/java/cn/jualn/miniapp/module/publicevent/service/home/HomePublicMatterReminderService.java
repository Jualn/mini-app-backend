package cn.jualn.miniapp.module.publicevent.service.home;

import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.publicevent.mapper.HomePublicMatterReminderRow;
import cn.jualn.miniapp.module.publicevent.mapper.PublicEventMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 首页倒计时是当前时间线的只读投影，不产生推送计划。 */
@Service
@RequiredArgsConstructor
public class HomePublicMatterReminderService {
    static final int MAX_ITEMS = 5;

    private final PublicEventMapper examInfoMapper;
    private final Clock applicationClock;

    @Transactional(readOnly = true)
    public HomePublicMatterReminders listForUser(long userId) {
        Instant evaluatedInstant = applicationClock.instant().truncatedTo(ChronoUnit.MICROS);
        OffsetDateTime evaluatedAt = OffsetDateTime.ofInstant(evaluatedInstant, TimeConfig.BUSINESS_ZONE);
        LocalDateTime databaseEvaluatedAt = evaluatedAt.toLocalDateTime();

        List<HomePublicMatterReminderRow> rows = examInfoMapper.selectHomePublicMatterReminders(
                userId, databaseEvaluatedAt, MAX_ITEMS);
        HomePublicMatterReminders.Source source = rows.isEmpty()
                ? HomePublicMatterReminders.Source.DEFAULT
                : HomePublicMatterReminders.Source.valueOf(rows.get(0).getSource());

        List<HomePublicMatterReminders.Item> items = rows.stream()
                .map(row -> new HomePublicMatterReminders.Item(
                        row.getPublicMatterId(),
                        row.getName(),
                        row.getNodeName(),
                        row.getReminderAt().atZone(TimeConfig.BUSINESS_ZONE).toOffsetDateTime()))
                .toList();
        return new HomePublicMatterReminders(evaluatedAt, source, items);
    }
}
