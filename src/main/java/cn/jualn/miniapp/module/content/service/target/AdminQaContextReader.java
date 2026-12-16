package cn.jualn.miniapp.module.content.service.target;

import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.content.mapper.AdminContentMapper;
import cn.jualn.miniapp.module.content.model.AdminQaProjection.Node;
import cn.jualn.miniapp.module.content.model.AdminQaProjection.QaContext;
import cn.jualn.miniapp.module.content.model.AdminQaProjection.Relation;
import java.time.OffsetDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AdminQaContextReader {
    private final AdminContentMapper mapper;
    private final CurrentAuthorization authorization;

    public QaContext management(String type, long id) {
        // Authorization for a managed target does not include the related POST namespace.
        Relation relation = relation(type, id);
        if (relation == null) {
            return null;
        }
        var decision = authorization.current(AdminStpUtil.STP_LOGIC.getLoginIdAsLong());
        return project(relation, decision.allows("content:read", "POST"));
    }

    /** Report owner has authorized the case target; only return its fixed question/answer context. */
    public QaContext reportEvidence(String type, long id) {
        Relation relation = relation(type, id);
        return relation == null ? null : project(relation, true);
    }

    /** Called by the safety owner only after same-source POST_SAFETY_REVIEW authorization. */
    public QaContext safety(Relation fixed) {
        return fixed == null || fixed.question() == null ? null : project(fixed, true);
    }

    private Relation relation(String type, long id) {
        return "post".equals(type) ? mapper.postRelation(id) : mapper.commentRelation(id);
    }

    private QaContext project(Relation relation, boolean allowed) {
        String preview = allowed ? mapper.questionPreview(relation.question()) : null;
        Node question = node(relation.question(), "post", preview);
        Node root = relation.answerRoot() == null ? null : node(relation.answerRoot(), "comment",
                preview == null ? null : mapper.answerPreview(
                        relation.answerRoot(), relation.question(), relation.answerRoot()));
        boolean readableRoot = preview != null && root != null && "AVAILABLE".equals(root.availability());
        Node reply = relation.replyTo() == null ? null : node(relation.replyTo(), "comment",
                readableRoot ? mapper.answerPreview(relation.replyTo(), relation.question(), relation.answerRoot()) : null);
        return new QaContext(question, root, reply, OffsetDateTime.now(TimeConfig.BUSINESS_ZONE).toString(),
                relation.questionVersion());
    }

    private Node node(Long id, String type, String preview) {
        return preview == null ? Node.unavailable() : new Node("AVAILABLE", id.toString(), type, preview);
    }
}
