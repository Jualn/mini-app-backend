package cn.jualn.miniapp.module.activity.web.registration;
import java.util.List;
public record AdminActivityRegistrationPageVO(List<AdminActivityRegistrationVO> items, boolean hasMore, String nextCursor) {}
