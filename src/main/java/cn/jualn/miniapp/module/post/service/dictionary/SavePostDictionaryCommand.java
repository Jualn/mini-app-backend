package cn.jualn.miniapp.module.post.service.dictionary;

import java.util.List;
import java.util.Set;

public record SavePostDictionaryCommand(String code, String name, String status, Integer displayOrder,
                                   List<String> postTypes, Set<String> fields) {
}
