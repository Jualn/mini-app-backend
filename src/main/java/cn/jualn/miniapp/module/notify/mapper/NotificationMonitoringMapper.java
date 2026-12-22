package cn.jualn.miniapp.module.notify.mapper;
import org.apache.ibatis.annotations.Param;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
public interface NotificationMonitoringMapper {
    long unknown(@Param("from") LocalDateTime from,@Param("until") LocalDateTime until,@Param("channel") String channel);
    List<Map<String,Object>> summary(@Param("from") LocalDateTime from,@Param("until") LocalDateTime until,@Param("channel") String channel,@Param("category") String category);
}
