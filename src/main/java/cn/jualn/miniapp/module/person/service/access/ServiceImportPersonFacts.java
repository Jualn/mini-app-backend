package cn.jualn.miniapp.module.person.service.access;

import cn.jualn.miniapp.module.person.service.profile.ManagedPersonIdentifierService;
import cn.jualn.miniapp.module.person.service.support.PersonPrivateData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;

@Service
@RequiredArgsConstructor
public class ServiceImportPersonFacts {
    private static final String PURPOSE = "service-import-student:";
    private final ManagedPersonIdentifierService identifiers;
    private final PersonPrivateData privateData;

    public String personForStudentNumber(String studentNumber) {
        return identifiers.rosterPerson(studentNumber);
    }

    public byte[] protectStudentNumber(String rowId, String studentNumber) {
        return privateData.encrypt(PURPOSE + rowId, studentNumber.getBytes(StandardCharsets.UTF_8));
    }

    public String readStudentNumber(String rowId, byte[] stored) {
        return new String(privateData.decrypt(PURPOSE + rowId, stored), StandardCharsets.UTF_8);
    }
}
