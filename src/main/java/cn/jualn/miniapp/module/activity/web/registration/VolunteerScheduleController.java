package cn.jualn.miniapp.module.activity.web.registration;

import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.activity.service.participation.VolunteerSchedules;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@Validated
@RequiredArgsConstructor
public class VolunteerScheduleController {
    private static final String PATH = "/v1/admin/activities/{activityId}/volunteer-schedule";
    private final VolunteerSchedules schedules;

    @GetMapping(PATH)
    public ResponseEntity<VolunteerSchedules.Board> read(@PathVariable @Positive long activityId) {
        return response(schedules.read(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(),activityId));
    }

    @PutMapping(PATH)
    public ResponseEntity<VolunteerSchedules.Board> replace(@PathVariable @Positive long activityId,
            @RequestHeader(name=HttpHeaders.IF_MATCH,required=false) String ifMatch,@RequestBody JsonNode body) {
        return response(schedules.replace(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(),activityId,ifMatch,body));
    }

    private ResponseEntity<VolunteerSchedules.Board> response(VolunteerSchedules.Resource result) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(result.etag()).body(result.board());
    }
}
