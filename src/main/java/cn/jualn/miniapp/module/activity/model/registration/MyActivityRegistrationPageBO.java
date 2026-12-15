package cn.jualn.miniapp.module.activity.model.registration;

import cn.jualn.miniapp.module.activity.model.query.RegisteredActivityBO;
import java.util.List;
public record MyActivityRegistrationPageBO(List<Item> items, String nextCursor) {
    public record Item(RegisteredActivityBO activity, ActivityRegistrationBO registration) { }
}
