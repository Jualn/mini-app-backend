package cn.jualn.miniapp.module.timeline.web;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Legacy endpoints still validate their input, but only the owning aggregate may write timelines. */
@RestController
@RequestMapping("/timeline")
public class TimelineController {
    @PutMapping("/{id}")
    public void updateTimeline(@PathVariable Long id, @Valid @RequestBody TimelineUpdateRequest request) {
        throw ContractProblemException.conflict("conflict", "请通过活动或公共事项编辑接口修改时间线");
    }

    @DeleteMapping("/{id}")
    public void deleteTimeline(@PathVariable Long id) {
        throw ContractProblemException.conflict("conflict", "请通过活动或公共事项编辑接口删除时间线");
    }
}
