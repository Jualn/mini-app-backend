package cn.jualn.miniapp.module.person.service.facts;

import static cn.jualn.miniapp.module.person.service.facts.PersonFactJournal.one;

import cn.jualn.miniapp.module.person.entity.PersonRows;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import static cn.jualn.miniapp.module.person.PersonProblems.unavailable;

/** Common locking caller’s Person aggregate head and monotonic writes. */
@Service
@RequiredArgsConstructor
public class PersonFactHeads {
    private final PersonMapper mapper;

    PersonRows.Head head(String person) {
        if (mapper.corruptPerson(person) != 0) throw unavailable();
        return mapper.head(person);
    }

    void saveHead(PersonRows.Head head) {
        one(head.getRevision() == 1 ? mapper.insertHead(head) : mapper.saveHead(head));
    }

    PersonRows.Head mutable(String person, PersonRows.Head h) {
        if (h != null) return h;
        h = new PersonRows.Head();
        h.setPersonId(person);
        h.setIdentityVerification("UNKNOWN");
        h.setMembershipVerification("UNKNOWN");
        return h;
    }

}
