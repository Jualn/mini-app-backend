package cn.jualn.miniapp.module.timeline.service;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.subject.service.SubjectExistenceService;
import cn.jualn.miniapp.module.timeline.model.TimelineFact;
import cn.jualn.miniapp.module.timeline.model.TimelineNodeDraft;
import cn.jualn.miniapp.module.timeline.entity.Timeline;
import cn.jualn.miniapp.module.timeline.mapper.TimelineMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TimelineServiceTest {

    @Mock
    private TimelineMapper timelineMapper;
    @Mock
    private TimelineNodeMapping timelineConverter;
    @Mock
    private SubjectExistenceService targetValidator;

    @Test
    void replaceTimelines_shouldInsertNewNodesWithoutDeletingOtherTargets() {
        TimelineService service = new TimelineService(timelineMapper, timelineConverter, targetValidator);
        ReplaceTimelineCommand replacement = ReplaceTimelineCommand.builder()
                .targetType(TargetType.ACTIVITY)
                .targetId(11L)
                .timelines(List.of(TimelineNodeDraft.builder().label("L1").sortOrder(1).build()))
                .build();
        when(timelineConverter.toTimelineList(replacement)).thenReturn(List.of(Timeline.builder().label("L1").sortOrder(1).build()));

        when(timelineMapper.insert(any(Timeline.class))).thenReturn(1);
        service.replaceTimelines(replacement);

        verify(targetValidator).assertExists(TargetType.ACTIVITY, 11L);
        verify(timelineMapper, org.mockito.Mockito.never()).delete(any());
        verify(timelineMapper).insert(any(Timeline.class));
    }

    @Test
    void listTimelinesByTarget_shouldMapResults() {
        TimelineService service = new TimelineService(timelineMapper, timelineConverter, targetValidator);
        when(timelineMapper.selectList(any())).thenReturn(List.of(Timeline.builder().id(1L).build()));
        when(timelineConverter.toFacts(any())).thenReturn(List.of(TimelineFact.builder().label("L1").build()));

        List<TimelineFact> result = service.listTimelinesByTarget(TargetType.EXAM, 5L);

        assertEquals(1, result.size());
        verify(targetValidator).assertExists(TargetType.EXAM, 5L);
    }
}
