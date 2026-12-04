package cn.jualn.miniapp.module.person.service.binding;

import cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper;
import cn.jualn.miniapp.module.person.mapper.QualificationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MobileInvitationPersonReader {
    private final ManagedPersonMapper people;
    private final QualificationMapper qualifications;
    private final JdbcTemplate jdbc;

    public record Person(boolean active, boolean mentor, Long userId, boolean trustedBinding, boolean confirmedBinding) {}

    public Person current(String personId) {
        var profile = people.profile(personId);
        if (profile == null) return null;
        var binding = people.personBinding(personId);
        var inverse = binding == null ? null : people.accountBinding(binding.getUserId());
        boolean trusted = PersonBindingTrust.trusted(binding) && inverse != null && binding.getId().equals(inverse.getId());
        return new Person("ACTIVE".equals(profile.getStatus()),
                qualifications.mentor(personId) != null && qualifications.mentorCorruption(personId) == 0,
                binding == null ? null : binding.getUserId(), trusted, trusted && people.confirmedAdminBinding(binding.getId()) == 1);
    }

    public boolean lockProfile(String personId) {
        return !jdbc.queryForList("SELECT id FROM person_profile WHERE id=? FOR UPDATE", String.class, personId).isEmpty();
    }
}
