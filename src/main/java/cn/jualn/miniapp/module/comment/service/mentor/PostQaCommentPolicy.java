package cn.jualn.miniapp.module.comment.service.mentor;

import cn.jualn.miniapp.module.comment.entity.Comment;
import cn.jualn.miniapp.module.post.PostProblems;
import cn.jualn.miniapp.module.post.api.PostCommentAccess;
import cn.jualn.miniapp.module.post.model.PostWritePermission;
import cn.jualn.miniapp.module.post.service.mentor.PostCommentPermissions;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PostQaCommentPolicy {
    private final PostCommentPermissions permissions;

    public void guardWrite(long userId) {
        permissions.guardWrite(userId);
    }

    public String authorize(PostCommentAccess post, long actor, Comment parent, Comment target) {
        if (!"MENTOR_QA".equals(post.postType())) {
            if (!"NORMAL".equals(post.postType())) {
                throw forbidden();
            }
            return null;
        }
        if (parent == null) {
            return permissions.requireMentor(actor);
        }
        if(target==null)throw PostProblems.invalid("replyToCommentId","REQUIRED","A concrete public discussion target is required");
        return null;
    }

    /** Discussion replies never consume the formal-answer mentor permission. */
    public PostWritePermission replyPermission(PostCommentAccess post, Long actor) {
        if (post == null || "NORMAL".equals(post.postType())) {
            return permissions.answer(actor, "NORMAL");
        }
        if (!"MENTOR_QA".equals(post.postType())) {
            return PostWritePermission.denied("TYPE_UNSUPPORTED");
        }
        if (actor == null) {
            return PostWritePermission.denied("NOT_AUTHORIZED");
        }
        return PostWritePermission.allowed();
    }

    private cn.jualn.miniapp.common.exception.ContractProblemException forbidden() {
        return PostProblems.problem(HttpStatus.FORBIDDEN, "mentor-answer-forbidden", "This account cannot participate in this mentor question");
    }
}
