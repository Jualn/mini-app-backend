package cn.jualn.miniapp.module.post.model;

import java.util.List;

public record PostCategory(Long id, String code, String name, List<String> postTypes, String status,
                             Integer displayOrder) {
}
