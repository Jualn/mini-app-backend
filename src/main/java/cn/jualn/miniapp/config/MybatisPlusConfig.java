package cn.jualn.miniapp.config;

import cn.jualn.miniapp.config.TimeConfig;

import cn.jualn.miniapp.common.time.PlatformTime;
import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * MyBatis-Plus configuration
 * 1. pagination plugin
 * 2. autofill created_at / updated_at / agreed_at / deleted_at
 * <p>
 * Auto-fill timestamps are business datetime (Asia/Shanghai), sourced from the
 * unified {@link TimeConfig#applicationClock()} and converted through
 * {@link TimeConfig#BUSINESS_ZONE}.
 */
@Configuration
public class MybatisPlusConfig {

    /**
     * Pagination plugin
     * DbType.MYSQL avoids generating invalid paging SQL
     * overflow=false returns empty results when the page exceeds the total
     */
    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        PaginationInnerInterceptor paginationInterceptor =
            new PaginationInnerInterceptor(DbType.MYSQL);
        paginationInterceptor.setOverflow(false);
        paginationInterceptor.setMaxLimit(500L);
        interceptor.addInnerInterceptor(paginationInterceptor);
        return interceptor;
    }

    /**
     * Autofill handler using the unified Clock and BUSINESS_ZONE.
     * <p>
     * TableField(fill = FieldFill.INSERT) fills created_at
     * TableField(fill = FieldFill.INSERT_UPDATE) fills updated_at
     * <p>
     * deletedAt is set on logical delete (updateFill) to an application-generated
     * timestamp, replacing the previous database NOW().
     */
    @Bean
    public MetaObjectHandler metaObjectHandler(Clock clock) {
        return new MetaObjectHandler() {
            @Override
            public void insertFill(MetaObject metaObject) {
                LocalDateTime now = PlatformTime.businessNow(clock);
                this.strictInsertFill(metaObject, "createdAt", LocalDateTime.class, now);
                this.strictInsertFill(metaObject, "updatedAt", LocalDateTime.class, now);
                this.strictInsertFill(metaObject, "agreedAt", LocalDateTime.class, now);
            }

            @Override
            public void updateFill(MetaObject metaObject) {
                LocalDateTime now = PlatformTime.businessNow(clock);
                this.strictUpdateFill(metaObject, "updatedAt", LocalDateTime.class, now);
                this.strictUpdateFill(metaObject, "deletedAt", LocalDateTime.class, now);
            }
        };
    }
}