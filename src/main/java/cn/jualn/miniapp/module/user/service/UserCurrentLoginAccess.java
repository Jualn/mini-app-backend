package cn.jualn.miniapp.module.user.service;

import cn.jualn.miniapp.config.TimeConfig;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.user.mapper.UserProfileMapper;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Current User login semantics for local business transactions. The caller obtains its authority
 * gate and ordered User/RBAC owner locks first. No cache, new transaction, or expiry normalization. */
@Service
@RequiredArgsConstructor
public class UserCurrentLoginAccess {
    private final UserProfileMapper users;

    @Transactional(propagation=Propagation.MANDATORY,noRollbackFor=ContractProblemException.class)
    public void require(long user) {
        var row=users.selectCurrentLoginForShare(user);
        if(row==null) throw ContractProblemException.notFound("用户不存在");
        if(row.getStatus()==null || !Set.of(1,2,3).contains(row.getStatus()))
            throw ContractProblemException.serviceUnavailable("Current account status cannot be verified");
        // User restriction timestamps use Beijing business time; this database clock explicitly returns UTC.
        var utc=users.selectCurrentUtcTime();
        if(utc==null) throw ContractProblemException.serviceUnavailable("Current account time cannot be verified");
        var now=utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(TimeConfig.BUSINESS_ZONE).toLocalDateTime();
        if(row.getStatus()==3 && (row.getBanExpireAt()==null || row.getBanExpireAt().isAfter(now)))
            throw ContractProblemException.forbidden("账号已被封禁");
    }
}
