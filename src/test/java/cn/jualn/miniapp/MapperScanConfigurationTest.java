package cn.jualn.miniapp;

import cn.jualn.miniapp.infrastructure.async.job.AsyncJobMapper;
import cn.jualn.miniapp.infrastructure.async.job.JobHandler;
import cn.jualn.miniapp.infrastructure.async.message.DeadMessageMapper;
import cn.jualn.miniapp.infrastructure.async.message.EventConsumptionMapper;
import cn.jualn.miniapp.infrastructure.async.message.EventHandler;
import cn.jualn.miniapp.infrastructure.async.outbox.OutboxMapper;
import cn.jualn.miniapp.module.search.mapper.SearchDocMapper;
import cn.jualn.miniapp.module.user.mapper.UserProfileMapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.mybatis.spring.annotation.MapperScan;
import org.mybatis.spring.annotation.MapperScans;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.mapper.ClassPathMapperScanner;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.core.env.StandardEnvironment;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapperScanConfigurationTest {

    @Test
    void mybatisScansPreserveModuleMappersAndIncludeOnlyAnnotatedAsyncInterfaces() {
        var registry = applicationScans();

        assertMapperRegistered(registry, UserProfileMapper.class);
        assertMapperRegistered(registry, SearchDocMapper.class);
        assertFalse(registry.containsBeanDefinition("searchIndexOfflineMapper"));
        assertMapperRegistered(registry, AsyncJobMapper.class);
        assertMapperRegistered(registry, OutboxMapper.class);
        assertMapperRegistered(registry, EventConsumptionMapper.class);
        assertMapperRegistered(registry, DeadMessageMapper.class);
        assertFalse(registry.containsBeanDefinition(beanName(JobHandler.class)));
        assertFalse(registry.containsBeanDefinition(beanName(EventHandler.class)));
    }

    @Test
    void applicationMapperMethodsAndStatementsMatchInBothDirections() throws Exception {
        var config = applicationConfiguration();
        var registry = applicationScans();
        verifyStatements(registry, config);
    }

    @Test
    void emptyBatchFiltersCannotExpandTheQueryOrProduceAnEmptyInClause() throws Exception {
        var config = applicationConfiguration();
        var bindings = Map.ofEntries(
                Map.entry("activity.mapper.ActivityEnrollmentMapper.selectEnrolledActivityIds", "activityIds"),
                Map.entry("publicevent.mapper.PublicEventSubscriptionMapper.selectActiveByUserAndExamIds", "examIds"),
                Map.entry("report.mapper.ReportResolutionMapper.outcome", "ids"),
                Map.entry("user.mapper.UserProfileMapper.selectMiniProgramUserIds", "ids"),
                Map.entry("user.mapper.UserProfileMapper.selectLearningTaskEligibleForShare", "ids"),
                Map.entry("points.mapper.PointsPlanMapper.plans", "organizations"),
                Map.entry("points.mapper.CompetitionMapper.records", "organizations"),
                Map.entry("points.mapper.PointsEntryMapper.serviceFacts", "people"),
                Map.entry("points.mapper.PointsLearningMapper.facts", "people"),
                Map.entry("points.mapper.CompetitionMapper.entries", "people"),
                Map.entry("points.mapper.PointsMapper.applicationsByIds", "ids"),
                Map.entry("points.mapper.ServiceHoursMapper.existingParticipantIds", "persons"),
                Map.entry("comment.mapper.CommunityCommentMapper.restoreFacts", "ids"));
        bindings.forEach((method, parameter) -> {
            var statement = config.getMappedStatement("cn.jualn.miniapp.module." + method);
            var empty = statement.getBoundSql(Map.of(parameter, List.of())).getSql();
            var populated = statement.getBoundSql(Map.of(parameter, List.of(1, 2))).getSql();
            assertTrue(empty.contains("1 = 0"), method);
            assertFalse(populated.contains("1 = 0"), method);
            assertTrue(populated.matches("(?is).*\\bIN\\s*\\(\\s*\\?\\s*,\\s*\\?\\s*\\).*"), method);
        });
    }

    private MybatisConfiguration applicationConfiguration() throws Exception {
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(new DriverManagerDataSource());
        var yaml = new org.springframework.beans.factory.config.YamlPropertiesFactoryBean();
        yaml.setResources(new org.springframework.core.io.ClassPathResource("application.yaml"));
        var settings = yaml.getObject();
        String locations = settings.getProperty("mybatis-plus.mapper-locations");
        factory.setMapperLocations(new PathMatchingResourcePatternResolver().getResources(locations));
        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(Boolean.parseBoolean(settings.getProperty("mybatis-plus.configuration.map-underscore-to-camel-case")));
        factory.setConfiguration(config);
        factory.getObject();
        return config;
    }

    private void verifyStatements(DefaultListableBeanFactory registry, MybatisConfiguration config) {
        Set<String> methods = new HashSet<>();
        Set<String> missing = new TreeSet<>();
        for (String bean : registry.getBeanDefinitionNames()) {
            var definition = registry.getBeanDefinition(bean);
            if (!org.mybatis.spring.mapper.MapperFactoryBean.class.getName().equals(definition.getBeanClassName())) continue;
            var type = (Class<?>) definition.getAttribute(org.springframework.beans.factory.FactoryBean.OBJECT_TYPE_ATTRIBUTE);
            if (!config.hasMapper(type)) config.addMapper(type);
            for (var method : type.getMethods()) {
                String id = type.getName() + "." + method.getName();
                methods.add(id);
                if (method.getDeclaringClass() == type) {
                    for (var annotation : method.getDeclaredAnnotations()) {
                        if (annotation.annotationType().getPackageName().equals("org.apache.ibatis.annotations"))
                            assertFalse(annotation.toString().contains("<script>"), id + " needs mapper XML");
                    }
                }
                if (method.getDeclaringClass() == type && Modifier.isAbstract(method.getModifiers())
                        && !config.hasStatement(id, false)) missing.add(id);
            }
        }
        assertTrue(config.hasMapper(UserProfileMapper.class));
        assertTrue(config.hasMapper(AsyncJobMapper.class));
        var orphaned = new TreeSet<String>();
        for (String id : config.getMappedStatementNames()) {
            if (id.contains(".") && !id.endsWith("!selectKey") && !methods.contains(id)) orphaned.add(id);
        }
        assertTrue(missing.isEmpty() && orphaned.isEmpty(), () -> "Missing " + missing + ", orphaned " + orphaned);
    }

    private DefaultListableBeanFactory applicationScans() {
        var registry = new DefaultListableBeanFactory();
        for (MapperScan scan : MiniAppApplication.class.getAnnotation(MapperScans.class).value()) {
            var scanner = new ClassPathMapperScanner(registry, new StandardEnvironment());
            if (scan.annotationClass() != java.lang.annotation.Annotation.class) scanner.setAnnotationClass(scan.annotationClass());
            scanner.registerFilters();
            scanner.scan(scan.value().length == 0 ? scan.basePackages() : scan.value());
        }
        return registry;
    }

    private void assertMapperRegistered(DefaultListableBeanFactory registry, Class<?> mapperType) {
        assertTrue(registry.containsBeanDefinition(beanName(mapperType)), mapperType.getName());
    }

    private String beanName(Class<?> type) {
        String simpleName = type.getSimpleName();
        return Character.toLowerCase(simpleName.charAt(0)) + simpleName.substring(1);
    }
}
