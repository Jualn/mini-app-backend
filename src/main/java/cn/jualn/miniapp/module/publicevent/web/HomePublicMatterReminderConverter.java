package cn.jualn.miniapp.module.publicevent.web;

import cn.jualn.miniapp.module.publicevent.bo.HomePublicMatterRemindersBO;
import org.springframework.stereotype.Component;

@Component
public class HomePublicMatterReminderConverter {

    public HomePublicMatterRemindersVO toVO(HomePublicMatterRemindersBO source) {
        return new HomePublicMatterRemindersVO(
                source.evaluatedAt(),
                source.source().name(),
                source.items().stream()
                        .map(item -> new HomePublicMatterRemindersVO.PublicMatterReminderVO(
                                item.publicMatterId().toString(), item.name(), item.nodeName(), item.reminderAt()))
                        .toList());
    }
}
