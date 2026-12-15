package cn.jualn.miniapp.module.activity.service.query;

import org.springframework.http.HttpStatus;
import cn.jualn.miniapp.module.activity.model.query.ActivityStatisticsBO;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ActivityStatisticsQueries {
    private final CurrentAuthorization authorization;
    private final ActivityMapper mapper;
    public ActivityStatisticsBO read(long id, long operator) {
        authorization.requireActivityRegistrationRead(operator);
        cn.jualn.miniapp.module.activity.model.query.ActivityStatisticsBO result;
        try { result = mapper.statistics(id); }
        catch (org.springframework.dao.DataAccessResourceFailureException
                | org.springframework.dao.TransientDataAccessException
                | org.springframework.dao.RecoverableDataAccessException unavailable) {
            throw new cn.jualn.miniapp.common.exception.ContractProblemException(
                    org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"/problems/service-unavailable","Activity statistics are temporarily unavailable");
        }
        if (result == null) throw ContractProblemException.notFound("资源不存在");
        return result;
    }
}
