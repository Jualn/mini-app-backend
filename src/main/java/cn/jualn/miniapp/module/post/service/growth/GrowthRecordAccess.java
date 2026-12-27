package cn.jualn.miniapp.module.post.service.growth;

import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.authorization.model.DutyOperations;
import cn.jualn.miniapp.module.authorization.model.RbacModels;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.post.api.GrowthQualification;
import cn.jualn.miniapp.module.post.entity.Post;
import cn.jualn.miniapp.module.post.mapper.GrowthRecordMapper;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecord.Link;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/** Mandatory association lookup; a failed lookup is never an ordinary public Post. */
@Service @RequiredArgsConstructor
public class GrowthRecordAccess {
    private final GrowthRecordMapper links;
    private final cn.jualn.miniapp.module.post.mapper.PostMapper posts;
    private final GrowthQualification qualification;
    private final CurrentAuthorization authorization;
    private final cn.jualn.miniapp.module.user.service.account.UserAccountService accounts;
    @org.springframework.beans.factory.annotation.Autowired private cn.jualn.miniapp.module.authorization.service.access.BusinessAuthorizationLease lease;
    public Link link(long id) {try{return links.find(id);}catch(DataAccessException e){throw GrowthProblems.source(GrowthProblems.SourceFailure.LINK_LOOKUP, e);}}
    public boolean mayRead(long id,Long actor,boolean interaction){var post=posts.selectById(id);return post!=null && readable(post,actor,interaction);}
    public boolean safeVersion(long id){var post=posts.selectById(id);return post!=null && PostPublicAccess.visible(post,java.time.LocalDateTime.now(TimeConfig.BUSINESS_ZONE));}
    public boolean readable(Post post,Long actor,boolean interaction) {
        var link=link(post.getId());if(link==null)return false;
        if(actor==null || post.getDeletedAt()!=null)return false;
        accounts.assertLoginAllowed(actor);
        String person=qualification.currentPerson(actor);
        if(person==null)return false;
        if(!interaction && link.personId().equals(person))return true;
        return PostPublicAccess.visible(post,java.time.LocalDateTime.now(TimeConfig.BUSINESS_ZONE)) && qualification.member(actor,link.organizationId());
    }
    /** Recheck the current identity and memberships after loading the page under READ_COMMITTED. */
    Set<Long> readablePage(List<Link> page, Map<Long, Post> rows, long actor, String viewer) {
        accounts.assertLoginAllowed(actor);
        var membership = qualification.memberships(actor);
        if (viewer == null || !viewer.equals(membership.personId())) throw GrowthProblems.missing();
        Set<Long> interactive = new HashSet<>();
        var now = java.time.LocalDateTime.now(TimeConfig.BUSINESS_ZONE);
        for (var link : page) {
            var post = rows.get(link.postId());
            if (post == null || post.getDeletedAt() != null) throw GrowthProblems.missing();
            if (PostPublicAccess.visible(post, now)
                    && membership.branches().contains(link.organizationId())) {
                interactive.add(link.postId());
            } else if (!viewer.equals(link.personId())) {
                throw GrowthProblems.missing();
            }
        }
        return interactive;
    }

    public void original(Post post,long actor,boolean publishing) {
        accounts.assertLoginAllowed(actor);
        var link=post==null?null:link(post.getId());
        if(link==null || post.getDeletedAt()!=null || !Objects.equals(actor,post.getUserId()) || !link.personId().equals(qualification.currentPerson(actor)))throw GrowthProblems.missing();
        if(publishing && !link.personId().equals(qualification.requirePublisher(actor,link.organizationId(),link.recordType())))throw GrowthProblems.forbidden();
    }
    public boolean allowedAdmin(long post,long actor,String duty,String...permissions) {
        var link=link(post);if(link==null)return false;
        var d=authorization.current(actor);
        return allowed(d,link,duty,permissions);
    }
    public boolean allowed(RbacModels.Decision d,Link link,String duty,String...permissions) {
        return d.accountEligible() && d.source()==RbacModels.Source.ASSIGNMENT && (d.managementOwner("REPORT_HANDLE".equals(duty)?"REPORT":"POST", permissions) != null || d.grants().stream().anyMatch(g->
            DutyOperations.matches(duty,g.dutyCode()) && g.businessTarget()!=null && "ORGANIZATION".equals(g.businessTarget().type())
            && link.organizationId().equals(g.businessTarget().organizationId()) && ("REPORT_HANDLE".equals(duty)?"REPORT":"POST").equals(g.namespace())
            && Arrays.stream(permissions).allMatch(g.permissionCodes()::contains)));
    }
    public Link requireAdmin(long post,long actor,String duty,String...permissions) {
        var link=link(post);if(link==null)throw GrowthProblems.missing();
        java.util.function.Consumer<RbacModels.Decision> check=d->{if(!allowed(d,link,duty,permissions))throw GrowthProblems.missing();};
        if(lease==null)check.accept(authorization.current(actor));else lease.require(actor,check);
        return link;
    }
    public void guard(long actor){qualification.guard(actor);}
    public static boolean growthFilter(String type,String organization) {
        if(type!=null && !Set.of("NONE","ALL","GROWTH","POLITICAL_BIRTHDAY").contains(type))throw cn.jualn.miniapp.module.post.PostProblems.invalid("growthType","INVALID_VALUE","Unsupported growth filter");
        boolean growth=type!=null && !"NONE".equals(type);
        if(organization!=null && !growth)throw cn.jualn.miniapp.module.post.PostProblems.invalid("growthOrganizationId","INVALID_VALUE","An explicit growthType is required");
        return growth;
    }
    public List<String> organizations(long actor,String duty,String permission) {
        return organizations(authorization.current(actor), duty, permission);
    }
    public List<String> organizations(RbacModels.Decision d, String duty, String permission) {
        if (!d.accountEligible() || d.source() != RbacModels.Source.ASSIGNMENT) return List.of();
        if (d.managementOwner("REPORT_HANDLE".equals(duty)?"REPORT":"POST", permission) != null) return links.organizations(null).stream().sorted().toList();
        return d.grants().stream()
                .filter(g -> DutyOperations.matches(duty, g.dutyCode()) && g.businessTarget() != null
                        && "ORGANIZATION".equals(g.businessTarget().type()) && g.permissionCodes().contains(permission))
                .filter(g -> !"REPORT_HANDLE".equals(duty) || "REPORT".equals(g.namespace())
                        && "GLOBAL".equals(g.scopeType()) && g.businessTarget().organizationId() != null
                        && !g.businessTarget().organizationId().isBlank())
                .map(g -> g.businessTarget().organizationId()).distinct().sorted().toList();
    }
}
