package cn.jualn.miniapp.module.person.service.access;

import cn.jualn.miniapp.module.person.mapper.PersonBusinessMapper;
import cn.jualn.miniapp.module.person.mapper.PersonBusinessMapper.BusinessCandidateFact;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonIdentifierService;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BusinessPersonCandidateReaderTest {
    @Test
    void exactOrgKeysetPreselectsAndVerifiesOnlyReturnedMembershipsReusingStageHead() {
        var mapper = mock(PersonBusinessMapper.class);
        var facts = mock(cn.jualn.miniapp.module.person.mapper.PersonMapper.class);
        var managed = mock(cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper.class);
        var catalog = mock(cn.jualn.miniapp.module.person.service.facts.PersonCatalog.class);
        var scopes = new PersonBusinessScopes(mapper,facts,managed,catalog);
        var at = LocalDateTime.of(2026,12,29,10,0);
        var person = "p2";
        var ids = List.of(person);
        var chosen = List.of("outside",person);
        var membership = new cn.jualn.miniapp.module.person.entity.PersonRows.Membership();
        membership.setPersonId(person);
        membership.setOrganizationId("org");
        membership.setId("cycle");
        membership.setValidFrom(at.minusDays(1));
        var head = new cn.jualn.miniapp.module.person.entity.PersonRows.Head();
        head.setPersonId(person);
        head.setMembershipVerification("VERIFIED");
        head.setMembershipVerifiedBy(1L);
        head.setMembershipVerifiedAt(at);
        head.setIdentityVerification("VERIFIED");
        head.setIdentityPresence("RECORDED");
        head.setIdentityStatus("ACTIVE");
        head.setIdentityValidFrom(at.minusDays(1));
        head.setStageId("PARTY_ACTIVIST");
        when(catalog.confirmed("PARTY_ACTIVIST")).thenReturn(true);
        when(mapper.currentMemberWindow("org",at,"p0",chosen,100)).thenReturn(List.of(
                new cn.jualn.miniapp.module.person.api.RegisteredMember(person,"cycle")));
        when(mapper.recipientHeads(ids)).thenReturn(List.of(head));
        when(mapper.recipientMemberships(ids,"org")).thenReturn(List.of(membership));
        assertEquals(List.of(new PersonBusinessScopes.BusinessMember(person,"PARTY_ACTIVIST")),
                scopes.registeredBusinessMemberWindow("org",at,"p0",chosen,100));
        verify(mapper).recipientHeads(ids);
        verify(mapper).recipientMemberships(ids,"org");
        verify(mapper,never()).recipientHeads(chosen);
        verify(facts,never()).corruptFacts(); // already established once by the caller's shared snapshot
        when(mapper.currentMemberWindow("org",at,"p0",chosen,100)).thenReturn(List.of(
                new cn.jualn.miniapp.module.person.api.RegisteredMember(person,"stale-cycle")));
        assertThrows(cn.jualn.miniapp.common.exception.ContractProblemException.class,
                () -> scopes.registeredBusinessMemberWindow("org",at,"p0",chosen,100));
    }

    @Test
    void cohortMustBeInCurrentStageAndBatchOwnerReadsDoNotExposeOtherOrganization() throws Exception {
        var mapper = mock(PersonBusinessMapper.class);
        var identifiers = mock(ManagedPersonIdentifierService.class);
        var reader = new BusinessPersonCandidateReader(mapper, identifiers);
        var at = LocalDateTime.of(2026,12,29,20,0);
        var ids = List.of("p1","p2","p3");
        when(mapper.businessCandidateFacts(ids,"org",at,LocalDate.of(2026,12,30))).thenReturn(List.of(
                new BusinessCandidateFact("p1","Name",2025,"Class","cohort",3,"PARTY_ACTIVIST"),
                new BusinessCandidateFact("p2","Name",2024,null,"old",1,"PARTY_ACTIVIST"),
                new BusinessCandidateFact("p3","Name",null,null,"unverified",1,"PARTY_ACTIVIST")));
        var result=reader.candidates("org",List.of(
                new PersonBusinessScopes.BusinessMember("p1","PARTY_ACTIVIST"),
                new PersonBusinessScopes.BusinessMember("p2","FULL_PARTY_MEMBER"),
                new PersonBusinessScopes.BusinessMember("p3",null)),at);
        assertEquals("cohort",result.get("p1").cohortId());
        assertNull(result.get("p2").cohortId());
        assertNull(result.get("p3").cohortId());
        assertNull(result.get("p3").stageId());
        verify(mapper).businessCandidateFacts(ids,"org",at,LocalDate.of(2026,12,30));
        var cfg=new Configuration();
        try(var stream=getClass().getResourceAsStream("/mapper/PersonBusinessMapper.xml")) {
            new XMLMapperBuilder(stream,cfg,"PersonBusinessMapper.xml",cfg.getSqlFragments()).parse();
        }
        String sql=cfg.getMappedStatement(PersonBusinessMapper.class.getName()+".businessCandidateFacts")
                .getBoundSql(Map.of("persons",ids,"organization","org","at",at,"today",LocalDate.of(2026,12,30))).getSql();
        assertTrue(sql.contains("cohort.organization_id=?"));
        assertTrue(sql.contains("cohort.stage_id=x.stage_id"));
        assertTrue(sql.contains("x.current_slot=1"));
        assertTrue(sql.contains("c.last_action='SET'"));
        assertFalse(sql.contains("identifier"));
        String windowSql=cfg.getMappedStatement(PersonBusinessMapper.class.getName()+".currentMemberWindow")
                .getBoundSql(Map.of("persons",List.of("p1"),"organization","org","at",at,"after","p0","limit",100)).getSql();
        assertTrue(windowSql.contains("person_id > ?") && windowSql.contains("person_id IN"));
        assertTrue(windowSql.contains("ORDER BY person_id LIMIT ?"));
        assertFalse(windowSql.contains("OFFSET"));
    }
}
