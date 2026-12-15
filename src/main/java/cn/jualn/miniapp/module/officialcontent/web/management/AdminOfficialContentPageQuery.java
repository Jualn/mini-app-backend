package cn.jualn.miniapp.module.officialcontent.web.management;
import lombok.Getter;
import lombok.Setter;
import cn.jualn.miniapp.module.officialcontent.web.OfficialContentPageQuery;
import cn.jualn.miniapp.module.officialcontent.enums.OfficialContentStatus;
@Getter @Setter
public class AdminOfficialContentPageQuery extends OfficialContentPageQuery {
    private OfficialContentStatus publishStatus;
}
