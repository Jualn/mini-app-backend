package cn.jualn.miniapp.module.post.mapper;

public record PostEditUpdate(long id, String title, String content, Long categoryId, long revision,
                                  boolean checked) {
}
