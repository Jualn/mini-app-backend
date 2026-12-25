package cn.jualn.miniapp.module.notify.web.personal;

import cn.jualn.miniapp.module.notify.service.capability.ChannelCapabilities;
import cn.jualn.miniapp.module.notify.service.inbox.PersonalInbox;
import cn.jualn.miniapp.module.notify.service.preference.NotificationPreferenceSettings;
import cn.jualn.miniapp.module.notify.web.inbox.NotificationListRequest;

import cn.jualn.miniapp.config.TimeConfig;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import org.springframework.stereotype.Component;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;

/** HTTP compatibility representation and presence/unknown-field validation. No persistence or policy reads. */
@Component
public class NotificationPersonalConverter {
    public PersonalInbox.Query query(NotificationListRequest value) {
        return new PersonalInbox.Query(value.getCursor(),value.getPageSize(),value.getCategory(),value.getIsRead());
    }
    public NotificationPreferenceSettings.Patch patch(UpdateNotificationPreferencesRequest value) {
        if(value==null)throw invalid("/","REQUIRED","请求体不能为空");
        unknown(value.unknownProperties(),"");
        if (value.getChanges() == null && value.getNotificationsEnabled() == null && value.getWechatMiniProgramEnabled() == null)
            throw invalid("/changes","REQUIRED","请提交要修改的通知设置");
        var changes=new ArrayList<NotificationPreferenceSettings.Change>();
        for(int i=0;value.getChanges()!=null && i<value.getChanges().size();i++) {
            var change=value.getChanges().get(i);
            if(change==null)throw invalid("/changes/"+i,"REQUIRED","category 与 channel 不能为空");
            unknown(change.unknownProperties(),"/changes/"+i);
            if(!change.enabledPresent())throw invalid("/changes/"+i+"/enabled","REQUIRED","缺少 enabled");
            changes.add(new NotificationPreferenceSettings.Change(change.getCategory(),change.getChannel(),change.getEnabled()));
        }
        return new NotificationPreferenceSettings.Patch(java.util.List.copyOf(changes),
                value.getNotificationsEnabled(), value.getWechatMiniProgramEnabled());
    }
    public NotificationPreferencesResponse preferences(NotificationPreferenceSettings value) {
        return new NotificationPreferencesResponse(value.defaultVersion(),value.items().stream()
                .map(v->new NotificationPreferencesResponse.Item(v.category(),v.channel(),v.enabled(),v.source())).toList(),
                value.notificationsEnabled(), value.wechatMiniProgramEnabled());
    }
    public ChannelCapabilitiesResponse capabilities(ChannelCapabilities value) {
        return new ChannelCapabilitiesResponse(value.evaluatedAt().toString(),value.items().stream()
                .map(v->new ChannelCapabilitiesResponse.Item(v.category(),v.notificationType(),v.channel(),v.available(),v.permission(),v.unavailableReasons())).toList());
    }
    public PersonalInboxResponse page(PersonalInbox.Page value) {
        return new PersonalInboxResponse(value.items().stream().map(this::item).toList(),value.nextCursor());
    }
    private PersonalInboxResponse.Item item(PersonalInbox.Item value) {
        var type=NotifyType.fromCode(value.type());
        var target=value.target()==null?null:new PersonalInboxResponse.Target(
                "EXAM".equals(value.target().type())?"PUBLIC_EVENT":value.target().type(),value.target().resourceId().toString());
        return new PersonalInboxResponse.Item(value.notificationId().toString(),
                type==null?"UNKNOWN_"+value.type():type.legacyRepresentation().name(),value.category(),value.title(),value.content(),target,value.isRead(),
                value.createdAt().atZone(TimeConfig.BUSINESS_ZONE).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
    }
    private void unknown(java.util.Map<String,Object> fields,String prefix) {
        if(!fields.isEmpty())throw invalid(prefix+"/"+fields.keySet().iterator().next(),"UNKNOWN_PROPERTY","不支持的字段");
    }
    private ContractProblemException invalid(String pointer,String code,String detail) {
        return ContractProblemException.validation(new ContractProblemException.Violation("body",pointer,code,detail));
    }
}
