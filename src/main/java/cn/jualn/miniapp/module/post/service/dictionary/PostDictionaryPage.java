package cn.jualn.miniapp.module.post.service.dictionary;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

public record PostDictionaryPage<T>(List<T> items, @JsonInclude(JsonInclude.Include.NON_NULL) String nextCursor) {
}
