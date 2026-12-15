package cn.jualn.miniapp.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/**
 * Platform time infrastructure.
 * <p>
 * {@link #BUSINESS_ZONE} is the sole authoritative definition of the platform business timezone.
 * No other code may construct {@code ZoneId.of("Asia/Shanghai")} or {@code ZoneId.of("+08:00")}.
 * <p>
 * {@link #applicationClock()} is the sole {@link Clock} bean. All code that needs the current
 * time must inject this Clock and convert through {@link #BUSINESS_ZONE} when business time is needed.
 */
@Configuration
public class TimeConfig {

    /**
     * Platform business timezone. The single authoritative definition.
     */
    public static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    @Bean
    public Clock applicationClock() {
        return Clock.systemUTC();
    }
}