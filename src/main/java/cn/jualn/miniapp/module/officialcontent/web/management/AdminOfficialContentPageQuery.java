package cn.jualn.miniapp.module.officialcontent.web.management;

import cn.jualn.miniapp.module.officialcontent.model.OfficialContentStatus;
import cn.jualn.miniapp.module.officialcontent.web.OfficialContentPageQuery;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class AdminOfficialContentPageQuery extends OfficialContentPageQuery {
    private OfficialContentStatus publishStatus;
}
