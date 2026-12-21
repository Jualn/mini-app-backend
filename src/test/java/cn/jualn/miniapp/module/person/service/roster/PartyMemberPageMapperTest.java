package cn.jualn.miniapp.module.person.service.roster;

import cn.jualn.miniapp.module.person.mapper.PartyMemberPageMapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.*;

class PartyMemberPageMapperTest {
    @Test
    void bothQueriesBindOnlyPageIdsAndCurrentFactsUseOrganizationBoundCohort() throws Exception {
        var configuration = new MybatisConfiguration();
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setConfiguration(configuration);
        factory.setDataSource(new DriverManagerDataSource("jdbc:mysql://127.0.0.1:1/not-used"));
        factory.setMapperLocations(new ClassPathResource("mapper/PartyMemberPageMapper.xml"));
        factory.getObject();
        assertTrue(configuration.hasMapper(PartyMemberPageMapper.class));

        var parameters = Map.of("ids", List.of("p3", "p7"), "actor", 1L, "organization", "org", "namespace", "student");
        String prefix = PartyMemberPageMapper.class.getName() + ".";
        var facts = configuration.getMappedStatement(prefix + "facts").getBoundSql(parameters);
        assertEquals(4, facts.getParameterMappings().size());
        assertTrue(facts.getSql().contains("x.current_slot=1"));
        assertTrue(facts.getSql().contains("c.organization_id=?"));
        assertTrue(facts.getSql().contains("WHERE p.id IN"));
        var numbers = configuration.getMappedStatement(prefix + "activeRosterIdentifiers").getBoundSql(parameters);
        assertEquals(3, numbers.getParameterMappings().size());
        assertTrue(numbers.getSql().contains("WHERE person_id IN"));
        assertTrue(numbers.getSql().contains("PARTITION BY person_id ORDER BY id"));
        assertTrue(numbers.getSql().contains("position_in_person <= 101"));
        assertTrue(numbers.getSql().contains("i.id=ranked.id AND ranked.verification='VERIFIED'"));
    }
}
