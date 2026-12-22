package cn.jualn.miniapp.module.post.mapper;

import cn.jualn.miniapp.module.post.service.growth.GrowthRecord.Link;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface GrowthRecordMapper {
    @Select("SELECT post_id,person_id,organization_id,record_type FROM post_growth_record WHERE post_id=#{id}") Link find(long id);
    @Insert("INSERT INTO post_growth_record(post_id,person_id,organization_id,record_type) VALUES(#{postId},#{personId},#{organizationId},#{recordType})") int insert(Link row);
    record Query(String person,String organization,String type,String viewer,List<String> memberOrganizations,java.time.LocalDateTime time,Long id,int limit) {}
    List<Link> page(Query query);
    record Reactions(long postId, int likes, int shares) {}
    List<Reactions> reactions(@Param("ids") List<Long> ids);
    @Select("SELECT DISTINCT organization_id FROM post_growth_record WHERE (#{person} IS NULL OR person_id=#{person})") List<String> organizations(String person);
}
