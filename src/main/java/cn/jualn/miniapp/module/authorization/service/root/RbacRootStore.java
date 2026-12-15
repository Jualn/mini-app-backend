package cn.jualn.miniapp.module.authorization.service.root;

import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;

import cn.jualn.miniapp.module.authorization.mapper.RbacMapper;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;

import static cn.jualn.miniapp.module.authorization.model.RbacModels.*;
import static cn.jualn.miniapp.module.authorization.service.root.RbacHistoricalEvidence.*;

/** Database access for the formal ROOT lifecycle; no historical migration executor. */
final class RbacRootStore {
    final String url;
    final JdbcTemplate jdbc;
    final RbacMapper mapper;
    final RbacOfflineMapper offline;
    final RbacCatalog catalog;
    final TransactionTemplate writes;
    final TransactionTemplate reads;
    RbacRootStore(String url, DataSource ds, RbacCatalog catalog) throws Exception {
        this.catalog = catalog;
        if (url == null || !url.matches("jdbc:mysql://(?:127[.]0[.]0[.]1|localhost):[0-9]{1,5}/[A-Za-z0-9_]+"))
            throw new IllegalArgumentException("Explicit operator-host loopback port and database required; remote URLs and URL credentials/options forbidden");
        this.url = url;
        jdbc = new JdbcTemplate(ds);
        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.setCacheEnabled(false);
        config.addMapper(RbacMapper.class);
        config.addMapper(RbacOfflineMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(ds);
        factory.setConfiguration(config);
        var globalConfig = new com.baomidou.mybatisplus.core.config.GlobalConfig();
        globalConfig.setBanner(false);
        factory.setGlobalConfig(globalConfig);
        factory.setMapperLocations(new ClassPathResource("mapper/RbacMapper.xml"), new ClassPathResource("mapper/RbacOfflineMapper.xml"));
        var session = new SqlSessionTemplate(Objects.requireNonNull(factory.getObject()));
        mapper = session.getMapper(RbacMapper.class);
        offline = session.getMapper(RbacOfflineMapper.class);
        var manager = new DataSourceTransactionManager(ds);
        writes = new TransactionTemplate(manager);
        writes.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        writes.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        writes.setTimeout(30);
        reads = new TransactionTemplate(manager);
        reads.setReadOnly(true);
        reads.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        reads.setTimeout(30);
    }


    State state(long id) {
        Subject s = mapper.subject(id);
        if (s == null || s.getVersion() == null || s.getVersion().isBlank())
            throw new IllegalStateException("Existing account authorization version required");
        return new State(s, List.copyOf(mapper.assignments(id)));
    }
    String serverUuid() { return jdbc.queryForObject("SELECT @@server_uuid", String.class); }
    String database() { return jdbc.queryForObject("SELECT DATABASE()", String.class); }
}
