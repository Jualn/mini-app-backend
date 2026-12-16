package cn.jualn.miniapp.module.post.service.growth;

import cn.jualn.miniapp.module.media.api.growth.GrowthMedia.Scope;
import cn.jualn.miniapp.module.media.api.GrowthMediaAuthorization;
import cn.jualn.miniapp.module.post.api.GrowthQualification;
import cn.jualn.miniapp.module.post.mapper.PostMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service @RequiredArgsConstructor
public class PostGrowthMediaAuthorization implements GrowthMediaAuthorization {
    private final GrowthQualification qualification;
    private final GrowthRecordAccess access;
    private final PostMapper posts;
    private final cn.jualn.miniapp.module.user.service.account.UserAccountService accounts;
    public boolean candidate(Scope scope) {
        try {
        accounts.assertCommunityContentAllowed(scope.user());
        if(!scope.person().equals(qualification.requirePublisher(scope.user(),scope.organization(),scope.type())))return false;
        if(scope.post()!=null){var post=posts.selectById(scope.post());access.original(post,scope.user(),true);return !Boolean.TRUE.equals(post.getAdminHidden());}
        return true;
        } catch(cn.jualn.miniapp.common.exception.ContractProblemException failure){if(failure.getStatus().is4xxClientError())return false;throw failure;}
    }
}
