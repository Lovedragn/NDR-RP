package com.dellivery.ndr.auth;

import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.domain.entity.OpsUser;
import com.dellivery.ndr.repository.OpsUserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdminAuthServiceTest {

    private AdminAuthService createService(OpsUserRepository repo) {
        AppProperties props = new AppProperties();
        props.getAdmin().setTokenSecret("test-secret-key-for-unit-tests");
        props.getAdmin().setTokenTtlHours(1);
        return new AdminAuthService(props, repo);
    }

    private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder(10);

    @Test
    void authenticateSucceedsWhenEmailAndPasswordMatchDbRow() {
        OpsUserRepository repo = mock(OpsUserRepository.class);
        OpsUser user = new OpsUser("admin@dellivery.demo", ENCODER.encode("demo-admin-2026"), "Demo Ops Admin", "ADMIN", true);
        when(repo.findByEmailIgnoreCaseAndActiveTrue("admin@dellivery.demo")).thenReturn(Optional.of(user));

        AdminAuthService service = createService(repo);
        Optional<AdminAuthService.LoginResponse> res = service.authenticate("Admin@Dellivery.Demo", "demo-admin-2026");

        assertTrue(res.isPresent());
        assertEquals("admin@dellivery.demo", res.get().email());
        assertTrue(service.isValidToken("Bearer " + res.get().token()));
    }

    @Test
    void authenticateRejectsWrongPassword() {
        OpsUserRepository repo = mock(OpsUserRepository.class);
        OpsUser user = new OpsUser("admin@dellivery.demo", ENCODER.encode("demo-admin-2026"), "Demo Ops Admin", "ADMIN", true);
        when(repo.findByEmailIgnoreCaseAndActiveTrue("admin@dellivery.demo")).thenReturn(Optional.of(user));

        AdminAuthService service = createService(repo);
        assertTrue(service.authenticate("admin@dellivery.demo", "wrong-password").isEmpty());
    }

    @Test
    void authenticateRejectsUnknownOrInactiveUser() {
        OpsUserRepository repo = mock(OpsUserRepository.class);
        when(repo.findByEmailIgnoreCaseAndActiveTrue("ghost@dellivery.demo")).thenReturn(Optional.empty());

        AdminAuthService service = createService(repo);
        assertTrue(service.authenticate("ghost@dellivery.demo", "demo-admin-2026").isEmpty());
    }
}
