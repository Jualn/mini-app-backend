package cn.jualn.miniapp.module.activity.model.registration;

import cn.jualn.miniapp.module.activity.model.query.RegisteredActivity;
import java.util.List;
public record MyActivityRegistrationPage(List<Item> items, String nextCursor) {
    public record Item(RegisteredActivity activity, ActivityRegistrationDetails registration) { }
}
