package cn.jualn.miniapp.module.post.web.dictionary;

import cn.jualn.miniapp.module.post.model.PostCategory;
import cn.jualn.miniapp.module.post.model.PostTopic;
import cn.jualn.miniapp.module.post.service.dictionary.PostDictionaryPage;
import cn.jualn.miniapp.module.post.service.dictionary.PostOrganizationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class PostDictionaryController {
    private final PostOrganizationService organization;

    @GetMapping("/v1/post-categories")
    public PostDictionaryPage<PostCategory> categories(@RequestParam(defaultValue = "ACTIVE") String status, @RequestParam(required = false) String postType,
                             @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int pageSize) {
        return organization.categories(status, postType, cursor, pageSize);
    }

    @GetMapping("/v1/topics")
    public PostDictionaryPage<PostTopic> topics(@RequestParam(defaultValue = "ACTIVE") String status, @RequestParam(required = false) String cursor,
                         @RequestParam(defaultValue = "20") int pageSize) {
        return organization.topics(status, cursor, pageSize);
    }
}
