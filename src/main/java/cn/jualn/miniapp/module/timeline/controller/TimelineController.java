package cn.jualn.miniapp.module.timeline.controller;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.web.LegacySuccess;
import cn.jualn.miniapp.module.timeline.bo.TimelineFactBO;
import cn.jualn.miniapp.module.timeline.converter.TimelineConverter;
import cn.jualn.miniapp.module.timeline.dto.TimelineUpdateRequest;
import cn.jualn.miniapp.module.timeline.service.TimelineService;
import cn.jualn.miniapp.module.timeline.vo.TimelineVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 时间线控制器
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/timeline")
public class TimelineController {

    private final TimelineService timelineService;
    private final TimelineConverter timelineConverter;

    /**
     * 更新时间线节点
     */
    @PutMapping("/{id}")
    public LegacySuccess<Void> updateTimeline(
            @PathVariable Long id,
            @Valid @RequestBody TimelineUpdateRequest request) {
        if (id != null) {
            request.setId(id);
        }
        timelineService.updateTimeline(timelineConverter.toUpdateBO(request));
        return LegacySuccess.of(null);
    }

    /**
     * 删除时间线节点
     */
    @DeleteMapping("/{id}")
    public LegacySuccess<Void> deleteTimeline(@PathVariable Long id) {
        timelineService.deleteTimeline(id);
        return LegacySuccess.of(null);
    }

    /*
      获取活动/考试的所有时间线节点

      @param targetType 1-活动 2-考试信息
     * @param targetId   活动/考试ID
     */
//    @GetMapping("/target/{targetType}/{targetId}")
//    public LegacySuccess<List<TimelineVO>> listTimelinesByTarget(
//            @PathVariable TargetType targetType,
//            @PathVariable Long targetId) {
//        List<TimelineFactBO> result = timelineService.listTimelinesByTarget(targetType, targetId);
//
//        return LegacySuccess.of(timelineConverter.toVOList(result));
//    }
}
