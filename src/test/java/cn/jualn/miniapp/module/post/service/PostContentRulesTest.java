package cn.jualn.miniapp.module.post.service;
import cn.jualn.miniapp.module.media.bo.AttachmentItemBO;
import cn.jualn.miniapp.module.media.enums.MediaType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
class PostContentRulesTest {
    @Test void pureImageIsContentButLinksAndTitleAreNotSubstitutes() {
        assertDoesNotThrow(()->PostContentRules.validate("",List.of(AttachmentItemBO.builder().type(MediaType.IMAGE).objectKey("verified-image").build())));
        assertThrows(ContractProblemException.class,()->PostContentRules.validate("",List.of(AttachmentItemBO.builder().type(MediaType.URL).url("https://example.invalid").build())));
        assertThrows(ContractProblemException.class,()->PostContentRules.validate("",List.of()));
    }
    @Test void textAndCompositeEmptyEditsKeepTheOriginalLengthBoundary() {
        assertDoesNotThrow(()->PostContentRules.validate("text",List.of()));
        assertThrows(ContractProblemException.class,()->PostContentRules.validate(" ",List.of()));
        assertThrows(ContractProblemException.class,()->PostContentRules.validate("x".repeat(5001),List.of()));
    }

    @Test void creationDistinguishesImageOnlyPostsFromQuestionsAndKeepsTheAttachmentLimit() {
        var image = AttachmentItemBO.builder().type(MediaType.IMAGE).build();
        var command = cn.jualn.miniapp.module.post.bo.PostCreateBO.builder()
                .content("").attachmentItems(List.of(image)).build();
        assertDoesNotThrow(() -> PostContentRules.validateCreation(command));
        command.setPostType(cn.jualn.miniapp.module.post.PostType.MENTOR_QA);
        assertEquals("/content", assertThrows(ContractProblemException.class,
                () -> PostContentRules.validateCreation(command)).getErrors().get(0).pointer());
        command.setContent("question");
        command.setAttachmentItems(java.util.Collections.nCopies(9, image));
        assertDoesNotThrow(() -> PostContentRules.validateCreation(command));
        command.setAttachmentItems(java.util.Collections.nCopies(10, image));
        assertEquals("/attachmentItems", assertThrows(ContractProblemException.class,
                () -> PostContentRules.validateCreation(command)).getErrors().get(0).pointer());
    }
}
