package cn.jualn.miniapp.module.timeline.web;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TimelineControllerTest {
    private final TimelineController controller = new TimelineController();
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void updateTimeline_shouldRequireOwningAggregate() throws Exception {
        var request = TimelineUpdateRequest.builder().id(1L).label("x").build();
        var failure = assertThrows(ContractProblemException.class, () -> controller.updateTimeline(1L, request));
        assertEquals("/problems/conflict", failure.getType());
        assertEquals("请通过活动或公共事项编辑接口修改时间线", failure.getMessage());
        mvc.perform(put("/timeline/1").contentType("application/json").content("{\"id\":1,\"label\":\"x\"}"))
                .andExpect(status().isConflict());
        mvc.perform(put("/timeline/1").contentType("application/json").content("{\"label\":\"x\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void deleteTimeline_shouldRequireOwningAggregate() throws Exception {
        var failure = assertThrows(ContractProblemException.class, () -> controller.deleteTimeline(1L));
        assertEquals("/problems/conflict", failure.getType());
        assertEquals("请通过活动或公共事项编辑接口删除时间线", failure.getMessage());
        mvc.perform(delete("/timeline/1")).andExpect(status().isConflict());
    }
}
