package cn.jualn.miniapp.module.post.mapper;

import java.time.LocalDateTime;

public record PostPageFilter(String postType, Long categoryId, Long topicId, Long userId, String keyword,
                           Integer status, Long lastId, LocalDateTime pendingAfter, int pageSize,String answerState) {
    public PostPageFilter(String type,Long category,Long topic,Long user,String keyword,Integer status,Long last,LocalDateTime pending,int size) {this(type,category,topic,user,keyword,status,last,pending,size,null); }
}
