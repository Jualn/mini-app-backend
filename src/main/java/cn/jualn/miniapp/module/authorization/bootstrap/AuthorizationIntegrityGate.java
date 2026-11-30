package cn.jualn.miniapp.module.authorization.bootstrap;

import cn.jualn.miniapp.module.authorization.service.AuthorizationAuthorityService;

import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;

/**
 * Enforce authorization integrity; an installation with no ROOT history may register its initial account.
 */
@Component
@DependsOnDatabaseInitialization
@RequiredArgsConstructor
public class AuthorizationIntegrityGate implements SmartInitializingSingleton {
    private final AuthorizationAuthorityService authorities;

    @Override
    public void afterSingletonsInstantiated() {
        var coverage = authorities.coverage();
        if (coverage.missing() != 0 || coverage.corrupt() != 0 || (authorities.rootSubjects() != 1 && authorities.rootHistory() != 0)) throw new IllegalStateException(
                "Authorization facts are inconsistent; inspect authority coverage and ROOT lifecycle evidence");
    }
}
