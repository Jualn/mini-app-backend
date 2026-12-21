package cn.jualn.miniapp.module.person.service.roster;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.person.PersonProblems;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.service.access.PersonAuthentication;
import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;
import cn.jualn.miniapp.module.person.service.facts.PersonReadContext;
import cn.jualn.miniapp.module.person.web.roster.PartyPersonnelController;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ClassPathResource;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PartyMemberFilterOptionsTest {
    @Mock PersonFactReaders readers;
    @Mock PersonMapper mapper;
    @Mock RosterAccess access;
    @InjectMocks PartyPersonnelDirectory directory;
    private final LocalDateTime at = LocalDateTime.of(2026, 11, 1, 8, 30);

    private void openContext() {
        var context = mock(PersonReadContext.class);
        when(readers.open(7L)).thenReturn(context);
        when(context.evaluatedAt()).thenReturn(at);
    }

    @Test void onlyReturnsTheScopedProjectionAfterCheckingTheSameMemberSnapshot() {
        openContext();
        var auth = mock(PersonAuthentication.class);
        when(auth.actor()).thenReturn(7L);
        when(mapper.partyMemberAdmissionYears("org", at)).thenReturn(List.of(2025, 2023), List.of());
        var controller = new PartyPersonnelController(auth, directory, null, null, null, null);
        var result = controller.memberFilterOptions("org");
        assertEquals("no-store", result.getHeaders().getCacheControl());
        assertEquals(List.of(2025, 2023), result.getBody().admissionYears());
        var order = inOrder(access, mapper);
        order.verify(access).requireOrganization(7L, "org", false, at);
        order.verify(mapper).corruptOrganizationMembers(new PersonMapper.OrganizationMembers("org", at, 1, 0));
        order.verify(mapper).partyMemberAdmissionYears("org", at);
        verifyNoMoreInteractions(mapper);
        assertTrue(controller.memberFilterOptions("org").getBody().admissionYears().isEmpty());
    }

    @Test void unavailableOrUnauthorizedEvidenceCannotExposeYearsOrBePresentedAsAnEmptyList() {
        openContext();
        doThrow(PersonProblems.missing()).when(access).requireOrganization(7L, "other", false, at);
        assertEquals("/problems/not-found", assertThrows(ContractProblemException.class,
                () -> directory.memberAdmissionYears(7L, "other")).getType());
        verifyNoInteractions(mapper);
        when(mapper.corruptOrganizationMembers(any())).thenReturn(1L);
        assertEquals("/problems/person-foundation-unavailable", assertThrows(ContractProblemException.class,
                () -> directory.memberAdmissionYears(7L, "org")).getType());
        verify(mapper, never()).partyMemberAdmissionYears(any(), any());
    }

    @Test void boundMapperProjectsDistinctNonNullYearsForTheExactCurrentOrganizationInDescendingOrder() throws Exception {
        var config = new Configuration();
        var resource = new ClassPathResource("mapper/PersonMapper.xml");
        try (var stream = resource.getInputStream()) {
            new XMLMapperBuilder(stream, config, resource.getPath(), config.getSqlFragments()).parse();
        }
        var bound = config.getMappedStatement(PersonMapper.class.getName() + ".partyMemberAdmissionYears")
                .getBoundSql(Map.of("organization", "org", "now", at));
        var sql = bound.getSql().replaceAll("\\s+", " ").trim();
        assertTrue(sql.startsWith("SELECT DISTINCT profile.admission_year FROM person_membership m "));
        assertTrue(sql.contains("m.organization_id=? AND m.ended_event_id IS NULL"));
        assertTrue(sql.contains("m.valid_from<=? AND (m.valid_until IS NULL OR m.valid_until>?)"));
        assertTrue(sql.endsWith("AND profile.admission_year IS NOT NULL ORDER BY profile.admission_year DESC"));
        assertEquals(List.of("organization", "now", "now"), bound.getParameterMappings().stream()
                .map(p -> p.getProperty()).toList());
    }
}
