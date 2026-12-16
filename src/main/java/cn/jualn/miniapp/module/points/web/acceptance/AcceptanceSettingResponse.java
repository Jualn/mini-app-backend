package cn.jualn.miniapp.module.points.web.acceptance;

import cn.jualn.miniapp.module.points.service.acceptance.PointAcceptanceSettingsService;
import cn.jualn.miniapp.module.points.web.application.PointsCounterSerializer;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.wireTime;
import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record AcceptanceSettingResponse(String organizationId, String organizationName, String organizationStatus,
                                        String state, String version, Boolean enabled, String evidenceId, String reason,
                                        String recordedBy, String recordedAt) {
    public static AcceptanceSettingResponse from(PointAcceptanceSettingsService.Setting setting) {
        return new AcceptanceSettingResponse(setting.organizationId(), setting.organizationName(), setting.organizationStatus(),
                setting.state(), setting.version(), setting.enabled(), setting.evidenceId(), setting.reason(),
                setting.recordedBy(), setting.recordedAt());
    }

    public record Page(List<AcceptanceSettingResponse> items, int page, int pageSize,
                       @JsonSerialize(using = PointsCounterSerializer.class) long totalItems, String evaluatedAt) {
        public static Page from(PointAcceptanceSettingsService.Page result) {
            return new Page(result.items().stream().map(AcceptanceSettingResponse::from).toList(),
                    result.page(), result.pageSize(), result.totalItems(),
                    wireTime(result.evaluatedAt()));
        }
    }
}
