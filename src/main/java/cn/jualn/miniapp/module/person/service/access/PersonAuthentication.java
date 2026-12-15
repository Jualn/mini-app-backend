package cn.jualn.miniapp.module.person.service.access;

import org.springframework.http.HttpStatus;
import static cn.jualn.miniapp.module.person.PersonProblems.missing;
import static cn.jualn.miniapp.module.person.PersonProblems.problem;

import java.time.LocalDateTime;

/**
 * Session and capability boundary. It never supplies identity or membership facts.
 */
public interface PersonAuthentication {
    long actor();

    default void verifyActor(long actor) {
        if (actor() != actor) throw cn.jualn.miniapp.module.person.PersonProblems.denied();
    }

    void require(long actor, String namespace, String permission, LocalDateTime at);

    public static long userId(String value) {
        try {
            if (value == null || !value.matches("[1-9][0-9]{0,18}")) throw missing();
            return Long.parseLong(value);
        } catch (NumberFormatException failure) {
            throw missing();
        }
    }

    public static void selfAccount(long actor, long user) {
        if (actor == user) throw problem(HttpStatus.FORBIDDEN, "person-self-governance-forbidden");
    }

}
