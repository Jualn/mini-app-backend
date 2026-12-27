package cn.jualn.miniapp.module.post.service.growth;

import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;


import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.pagination.QueryBoundCursor;
import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.audit.api.AuditReservationService;
import cn.jualn.miniapp.module.audit.api.ReserveAuditCommand;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.service.safety.CommunitySafetyStates;
import cn.jualn.miniapp.module.media.api.growth.GrowthMedia.*;
import cn.jualn.miniapp.module.media.service.growth.GrowthMediaService;
import cn.jualn.miniapp.module.post.PostProblems;
import cn.jualn.miniapp.module.post.api.GrowthQualification;
import cn.jualn.miniapp.module.post.api.PostManagementRecord;
import cn.jualn.miniapp.module.post.api.PostSafetyChecks;
import cn.jualn.miniapp.module.post.entity.Post;
import cn.jualn.miniapp.module.post.mapper.GrowthRecordMapper;
import cn.jualn.miniapp.module.post.mapper.PostCommunityMapper;
import cn.jualn.miniapp.module.post.mapper.PostEditUpdate;
import cn.jualn.miniapp.module.post.mapper.PostMapper;
import cn.jualn.miniapp.module.post.model.VersionedPostValue;
import cn.jualn.miniapp.module.post.service.PostRepresentationTags;
import cn.jualn.miniapp.module.post.service.community.CommunitySubmissions;
import cn.jualn.miniapp.module.post.service.community.PostLifecycle;
import cn.jualn.miniapp.module.post.service.dictionary.PostOrganizationService;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecord.*;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecord.Record;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.*;

@Service @RequiredArgsConstructor
public class GrowthRecordService {
    private final GrowthRecordMapper links;
    private final PostCommunityMapper community;
    private final PostMapper posts;
    private final CommunitySubmissions receipts;
    private final GrowthRecordAccess access;
    private final GrowthQualification qualification;
    private final GrowthMediaService media;
    private final PostOrganizationService organization;
    private final PostRepresentationTags tags;
    private final PostSafetyChecks safety;
    private final CommunitySafetyStates safetyStates;
    private final AuditReservationService audit;
    private final UserAccountService accounts;
    private final PublicProfiles users;
    private final PlatformTransactionManager transactions;
    private final Clock clock;

    public GrowthQualification.Context context() {long actor=UserContext.requireUserId();accounts.assertLoginAllowed(actor);var value=qualification.context(actor);return accounts.canWriteCommunityContent(actor)?value:new GrowthQualification.Context(value.personId(),value.evaluatedAt(),List.of());}
    public Record get(long id) {
        return execute(status -> {
            long actor = UserContext.requireUserId();
            accounts.assertLoginAllowed(actor);
            var link = access.link(id);
            if (link == null) throw GrowthProblems.missing();
            return read(List.of(link), actor, qualification.currentPerson(actor), null).items().get(0);
        });
    }

    private Page read(List<Link> page, long actor, String viewer, String nextBinding) {
        if (page.isEmpty()) return new Page(List.of(), false, null);
        var ids = page.stream().map(Link::postId).toList();
        Map<Long, Post> rows = new HashMap<>();
        for (var post : posts.selectByIds(ids)) rows.put(post.getId(), post);
        var interactive = access.readablePage(page, rows, actor, viewer);
        var authors = users.requireBriefs(rows.values().stream().map(Post::getUserId).distinct().toList());
        var dict = organization.project(ids, rows.values().stream().map(Post::getCategoryId)
                .filter(Objects::nonNull).distinct().toList());
        var states = safetyStates.latestStates(1, ids);
        var active = qualification.activeBranches(page.stream().map(Link::organizationId).distinct().toList());
        Map<Long, Lifecycle> lives = new HashMap<>();
        Map<Long, String> safety = new HashMap<>();
        var now = PlatformTime.businessNow(clock);
        for (var link : page) {
            var post = rows.get(link.postId());
            var base = PostLifecycle.current(post, now);
            var evidence = states.get(post.getId());
            var state = evidence == null ? base.safety() : evidence.resolve(post.getAuditRevision(), base.safety());
            lives.put(post.getId(), lifecycle(base, state, active.contains(link.organizationId())));
            safety.put(post.getId(), state);
        }
        var files = media.currentByPost(safety);
        Map<Long, Integer> comments = new HashMap<>();
        Map<Long, GrowthRecordMapper.Reactions> reactions = new HashMap<>();
        if (!interactive.isEmpty()) {
            for (var row : posts.communityCommentCounts(interactive)) comments.put(row.postId(), row.count());
            for (var row : links.reactions(List.copyOf(interactive))) reactions.put(row.postId(), row);
        }
        boolean hasEditableCandidate = page.stream().anyMatch(link ->
                owns(rows.get(link.postId()), link, actor, viewer) && !Boolean.TRUE.equals(rows.get(link.postId()).getAdminHidden()));
        var grants = hasEditableCandidate ? qualification.context(actor).organizations() : List.<GrowthQualification.Organization>of();
        boolean writable = (!interactive.isEmpty() || !grants.isEmpty()) && accounts.canWriteCommunityContent(actor);
        var result = new ArrayList<Record>();
        for (var link : page) {
            long id = link.postId();
            var p = rows.get(id);
            var actions = actions(p, link, owns(p, link, actor, viewer), interactive.contains(id), writable, grants);
            var counts = reactions.get(id);
            result.add(new Record(link, authors.get(p.getUserId()), p.getTitle(), p.getContent(),
                    files.getOrDefault(id, List.of()), PlatformTime.toApi(p.getPublishedAt()),
                    p.getCategoryId() == null ? null : dict.categories().get(p.getCategoryId()),
                    dict.topics().getOrDefault(id, List.of()), lives.get(id), actions,
                    counts == null ? 0 : counts.likes(), comments.getOrDefault(id, 0),
                    interactive.contains(id) ? Objects.requireNonNullElse(p.getViewCount(), 0) : 0,
                    counts == null ? 0 : counts.shares()));
        }
        var last = rows.get(ids.get(ids.size() - 1));
        String next = nextBinding == null ? null : QueryBoundCursor.encode(last.getPublishedAt() + "|" + last.getId(), nextBinding);
        return new Page(List.copyOf(result), next != null, next);
    }

    private static boolean owns(Post post, Link link, long actor, String viewer) {
        return Objects.equals(post.getUserId(), actor) && link.personId().equals(viewer);
    }

    private static List<String> actions(Post post, Link link, boolean owner, boolean interactive, boolean writable,
                                        List<GrowthQualification.Organization> grants) {
        var actions = new ArrayList<String>();
        if (owner) {
            actions.add("DELETE");
            if (writable && !Boolean.TRUE.equals(post.getAdminHidden()) && grants.stream().anyMatch(org ->
                    org.organizationId().equals(link.organizationId()) && org.allowedRecordTypes().contains(link.recordType()))) {
                actions.add("EDIT");
            }
        }
        if (interactive) {
            if (writable) actions.add("COMMENT");
            actions.addAll(List.of("LIKE", "FAVORITE", "REPORT", "SHARE"));
        }
        return List.copyOf(actions);
    }

    public Lifecycle lifecycle(Post p) {
        return lifecycle(p, access.link(p.getId()));
    }

    private Lifecycle lifecycle(Post p, Link link) {
        var base = PostLifecycle.current(p, PlatformTime.businessNow(clock));
        String state = safetyStates.current(1, p.getId(), p.getAuditRevision(), base.safety());
        return lifecycle(base, state, qualification.organizationActive(link.organizationId()));
    }

    private Lifecycle lifecycle(cn.jualn.miniapp.module.post.api.CommunityLifecycle base, String state, boolean active) {
        String visible=switch(base.visibility()){case "PUBLIC"->"ORGANIZATION";case "TEMPORARY"->"TEMPORARY_ORGANIZATION";default->"PRIVATE";};
        if(!active)visible="PRIVATE";
        return new Lifecycle(base.acceptedAt(),base.submissionVersion(),"PRIVATE".equals(visible)?null:base.effectiveVersion(),visible,state,base.authorDeleted(),base.adminHidden(),"TEMPORARY_ORGANIZATION".equals(visible)?base.temporaryVisibleUntil():null);
    }
    public record Page(List<Record> items,boolean hasMore,String nextCursor) {}
    public Page page(boolean mine,String person,String org,String type,String cursor,int size) {
        if(size<1 || size>50 || type!=null && !Set.of("GROWTH","POLITICAL_BIRTHDAY").contains(type) || !mine && person==null && org==null)throw PostProblems.invalid("query","INVALID_VALUE","Specify organizationId or personId and valid filters");
        return execute(status->{
            long actor = UserContext.requireUserId();
            accounts.assertLoginAllowed(actor);
            var membership = qualification.memberships(actor);
            String viewer = membership.personId();
            String selected=mine?viewer:person;
            String binding=QueryBoundCursor.fingerprint(Arrays.asList("growth",actor,viewer,mine,person,org,type));String value=decodeCursor(cursor,binding);
            LocalDateTime time=null;Long id=null;
            if(value!=null)try {var parts=value.split("\\|",-1);if(parts.length!=2)throw new IllegalArgumentException();time=LocalDateTime.parse(parts[0]);id=Long.valueOf(parts[1]);if(id<1)throw new IllegalArgumentException();}catch(IllegalArgumentException e){throw cursorProblem("INVALID_CURSOR");}
            if(mine && viewer==null)return new Page(List.of(),false,null);
            var allowed = new ArrayList<String>();
            if (org != null) {
                if (!membership.branches().contains(org)) throw GrowthProblems.missing();
                allowed.add(org);
            } else {
                allowed.addAll(membership.branches());
            }
            var rows = links.page(new GrowthRecordMapper.Query(selected, org, type, viewer, allowed, time, id, size + 1));
            boolean more = rows.size() > size;
            return read(more ? rows.subList(0, size) : rows, actor, viewer, more ? binding : null);
        });
    }
    public Record create(Create input,String key) {
        Create c=input==null?null:new Create(input.organizationId(),input.recordType(),input.title(),input.content(),input.mediaIds(),input.categoryId(),input.topicIds()==null?List.of():input.topicIds());
        GrowthMediaService.key(key);validate(c);long actor=UserContext.requireUserId();String hash=receipts.fingerprint(c);String intent=QueryBoundCursor.fingerprint(key);
        var old=receipts.creationReceipt("GROWTH",intent);
        if(old!=null){if(!hash.equals(old.fingerprint()))throw conflict();return get(old.targetId());}
        accounts.assertCommunityContentAllowed(actor);String person=qualification.requirePublisher(actor,c.organizationId(),c.recordType());
        Scope scope=new Scope(actor,person,c.organizationId(),c.recordType(),null);var items=media.prepare(scope,c.mediaIds());content(c.content(),items.size());
        boolean manual=cn.jualn.miniapp.common.web.MobileWebRequest.active();
        if(!manual)safety.check(actor,0,Objects.toString(c.title(),"")+"\n"+c.content(),List.of());
        long id=execute(status->{
            qualification.guard(actor);publisher(scope);accounts.lockCommunityWriter(actor);
            long created=receipts.intent("GROWTH",intent,hash,()->{
                organization.validateReferences("NORMAL",c.categoryId(),c.topicIds()==null?List.of():c.topicIds());
                var now=PlatformTime.businessNow(clock);var p=Post.builder().userId(actor).postType("NORMAL").title(c.title()).content(c.content()).categoryId(c.categoryId()).revision(0L).auditRevision(0L).communityVersion(true).adminHidden(false).acceptedAt(now).temporaryVisibleUntil(manual?null:now.plusMinutes(10)).status(manual?1:2).auditStatus(0).publishedAt(now).build();
                posts.insert(p);links.insert(new Link(p.getId(),person,c.organizationId(),c.recordType()));organization.replaceTopics(p.getId(),c.topicIds()==null?List.of():c.topicIds());media.bind(scope,p.getId(),c.mediaIds());
                var result=audit.reserveAuditLogs(ReserveAuditCommand.builder().auditScene(AuditScene.POST).manualOnly(manual).targetId(p.getId()).textContent(Objects.toString(c.title(),"")+"\n"+c.content()).mediaItems(items.stream().map(m->ReserveAuditCommand.MediaItem.builder().mediaType(m.getType()).mediaUrl(m.getUrl()).build()).toList()).build());
                if(!result.hasAuditTask())posts.update(null,new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Post>().eq(Post::getId,p.getId()).set(Post::getAuditStatus,1));
                return p.getId();
            });
            beforeCommit(()->publisher(scope));return created;
        });return get(id);
    }
    public Upload upload(UploadCommand c) {
        if(c==null || !validType(c.recordType()) || c.organizationId()==null)throw PostProblems.invalid("body","INVALID_VALUE","Growth upload context required");
        long actor=UserContext.requireUserId();accounts.assertCommunityContentAllowed(actor);String person=qualification.requirePublisher(actor,c.organizationId(),c.recordType());
        var scope=new Scope(actor,person,c.organizationId(),c.recordType(),c.postId());return media.upload(scope,c.files(),()->authorizeScope(scope));
    }
    public File register(String upload,int index) {long actor=UserContext.requireUserId();var scope=media.scope(actor,upload,index);return media.register(scope,upload,index,()->authorizeScope(scope));}
    private void authorizeScope(Scope scope) {qualification.guard(scope.user());publisher(scope);if(scope.post()!=null){var post=posts.lockPost(scope.post());access.original(post,scope.user(),true);var link=access.link(scope.post());if(!link.organizationId().equals(scope.organization()) || !link.recordType().equals(scope.type()) || Boolean.TRUE.equals(post.getAdminHidden()))throw GrowthProblems.missing();}beforeCommit(()->publisher(scope));}
    private void publisher(Scope s) {accounts.assertCommunityContentAllowed(s.user());if(!s.person().equals(qualification.requirePublisher(s.user(),s.organization(),s.type())))throw GrowthProblems.forbidden();}
    public VersionedPostValue<Editable> editable(long id) {return execute(status->{long actor=UserContext.requireUserId();qualification.guard(actor);var p=posts.lockPost(id);access.original(p,actor,false);return version(p);});}
    public record Management(Link growthRecord,Lifecycle growthLifecycle,List<File> growthMedia,String editableEtag,List<PostManagementRecord> managementHistory) {}
    public Management management(long id,long actor,String duty,String permission) {
        var link = access.requireAdmin(id, actor, duty, permission);
        var post = posts.includingDeleted(id);
        if (post == null) throw GrowthProblems.missing();
        var life = lifecycle(post, link);
        var files = media.current(id, life.safety());
        var editable = version(post, link, files.stream().map(File::mediaId).toList());
        return new Management(link, life, files, editable.etag(), community.historyFor(id));
    }

    public VersionedPostValue<Editable> version(Post p) {
        return version(p, access.link(p.getId()), media.currentIds(p.getId()));
    }

    private VersionedPostValue<Editable> version(Post p, Link link, List<Long> mediaIds) {
        var dict = organization.project(List.of(p.getId()), List.of());
        var value = new Editable(p.getId(), link.personId(), link.organizationId(), link.recordType(),
                p.getTitle(), p.getContent(), mediaIds, p.getCategoryId(), dict.topicIds().getOrDefault(p.getId(), List.of()));
        return new VersionedPostValue<>(value, tags.tag(value, p.getRevision()));
    }
    public record Edit(String title,String content,List<Long> mediaIds,Long categoryId,List<Long> topicIds,Set<String> fields) {}
    public VersionedPostValue<Editable> edit(long id,Edit command,String ifMatch) {
        var before=editable(id);long actor=UserContext.requireUserId();var old=before.value();var scope=new Scope(actor,old.personId(),old.organizationId(),old.recordType(),id);publisher(scope);PostProblems.match(ifMatch,before.etag());
        if(command==null || command.fields().isEmpty() || command.fields().contains("attachmentItems"))throw PostProblems.invalid("body","INVALID_VALUE","Use growth mediaIds");
        var fields=command.fields();String title=fields.contains("title")?command.title():old.title();String content=fields.contains("content")?command.content():old.content();List<Long> ids=fields.contains("mediaIds")?command.mediaIds():old.mediaIds();Long category=fields.contains("categoryId")?command.categoryId():old.categoryId();List<Long> topics=fields.contains("topicIds")?command.topicIds():old.topicIds();
        validate(new Create(old.organizationId(),old.recordType(),title,content,ids,category,topics));var items=media.prepare(scope,ids);content(content,items.size());
        boolean manual=cn.jualn.miniapp.common.web.MobileWebRequest.active();
        if(!manual)safety.check(actor,id,Objects.toString(title,"")+"\n"+content,items);
        return execute(status->{
            qualification.guard(actor);publisher(scope);var p=posts.lockPost(id);access.original(p,actor,true);PostProblems.match(ifMatch,version(p).etag());if(Boolean.TRUE.equals(p.getAdminHidden()))throw ContractProblemException.conflict("post-moderation-conflict","Managed hidden content cannot be edited");
            organization.validateReferences("NORMAL",fields.contains("categoryId")?category:null,fields.contains("topicIds")?topics:null);
            if(fields.contains("mediaIds"))media.bind(scope,id,ids);if(fields.contains("topicIds"))organization.replaceTopics(id,topics);
            var edit = new PostEditUpdate(id,title,content,category,p.getRevision(),true);
            if((manual?posts.applyManualEdit(edit):posts.applyEdit(edit))!=1)throw ContractProblemException.preconditionFailed();
            if(manual)audit.reserveAuditLogs(ReserveAuditCommand.builder().auditScene(AuditScene.POST).targetId(id).manualOnly(true).build());
            beforeCommit(()->publisher(scope));return version(posts.lockPost(id));
        });
    }
    private static void validate(Create c){if(c==null || c.organizationId()==null || c.organizationId().isBlank() || !validType(c.recordType()) || c.content()==null || c.content().length()>5000 || c.title()!=null && c.title().length()>128 || c.mediaIds()==null || c.topicIds()!=null && c.topicIds().size()>3)throw PostProblems.invalid("body","INVALID_VALUE","Invalid growth declaration");}
    private static boolean validType(String type){return type!=null && Set.of("GROWTH","POLITICAL_BIRTHDAY").contains(type);}
    private static void content(String value,int media){if(value.isBlank() && media==0)throw PostProblems.invalid("content","REQUIRED","Text or growth media is required");}
    private <T> T execute(org.springframework.transaction.support.TransactionCallback<T> action){try{return tx().execute(action);}catch(org.springframework.dao.DataAccessException failure){throw GrowthProblems.source(GrowthProblems.SourceFailure.RECORD_TRANSACTION, failure);}}
    private TransactionTemplate tx(){var tx=new TransactionTemplate(transactions);tx.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);return tx;}
    private static void beforeCommit(Runnable action){TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){@Override public void beforeCommit(boolean readOnly){action.run();}});}
    private static ContractProblemException conflict(){return ContractProblemException.conflict("growth-idempotency-conflict","Key already belongs to another growth request");}
    private static String decodeCursor(String cursor,String binding){
        if(cursor==null)return null;
        String[] parts;
        try{if(cursor.length()>2048 || !cursor.matches("[A-Za-z0-9_-]+"))throw new IllegalArgumentException();String decoded=new String(Base64.getUrlDecoder().decode(cursor),java.nio.charset.StandardCharsets.UTF_8);parts=decoded.split("\n",-1);if(parts.length!=3 || !"article-v1".equals(parts[0]) || !parts[1].matches("[0-9a-f]{64}") || !QueryBoundCursor.encode(parts[2],parts[1]).equals(cursor))throw new IllegalArgumentException();}
        catch(IllegalArgumentException failure){throw cursorProblem("INVALID_CURSOR");}
        if(!binding.equals(parts[1]))throw cursorProblem("CURSOR_QUERY_MISMATCH");return parts[2];
    }
    private static ContractProblemException cursorProblem(String code){return ContractProblemException.validation(new ContractProblemException.Violation("query","cursor",code,"Invalid cursor for this growth query"));}
}
