package cn.jualn.miniapp.module.publicevent.web.home;

import cn.jualn.miniapp.module.publicevent.service.home.HomePublicMatterReminders;
import org.springframework.stereotype.Component;

@Component
public class HomePublicMatterReminderConverter {

    public HomePublicMatterRemindersResponse response(HomePublicMatterReminders source) {
        return new HomePublicMatterRemindersResponse(
                source.evaluatedAt(),
                source.source().name(),
                source.items().stream()
                        .map(item -> new HomePublicMatterRemindersResponse.Item(
                                item.publicMatterId().toString(), item.name(), item.nodeName(), item.reminderAt()))
                        .toList());
    }
}
