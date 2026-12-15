package cn.jualn.miniapp.module.content.service;

import cn.jualn.miniapp.module.content.bo.AdminContentActionBO;
import cn.jualn.miniapp.module.content.bo.AdminContentDetailBO;
import cn.jualn.miniapp.module.content.enums.AdminContentType;

public interface AdminContentService {
    void lockReportTarget(AdminContentType type,long id);
    AdminContentDetailBO getContentDetailForReport(AdminContentType type,Long contentId);
    void authorizeDisposal(AdminContentType type,Long contentId,long actor);

    void executeAction(AdminContentActionBO command);
    void executeReportTakeDown(AdminContentActionBO command);
}
