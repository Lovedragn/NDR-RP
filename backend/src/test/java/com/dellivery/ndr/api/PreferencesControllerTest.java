package com.dellivery.ndr.api;

import com.dellivery.ndr.auth.AdminAuthService;
import com.dellivery.ndr.domain.entity.UserPreference;
import com.dellivery.ndr.repository.UserPreferenceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PreferencesControllerTest {

    @Test
    void returnsDefaultsWhenNoPreferenceSaved() {
        AdminAuthService auth = mock(AdminAuthService.class);
        UserPreferenceRepository repo = mock(UserPreferenceRepository.class);
        when(auth.extractEmail("Bearer ok")).thenReturn(Optional.of("admin@dellivery.demo"));
        when(repo.findById("admin@dellivery.demo")).thenReturn(Optional.empty());

        PreferencesController controller = new PreferencesController(auth, repo);
        ResponseEntity<?> resp = controller.getPreferences("Bearer ok");
        assertEquals(200, resp.getStatusCode().value());

        PreferencesController.PreferenceResponse body =
                (PreferencesController.PreferenceResponse) resp.getBody();
        assertEquals("IN", body.country());
        assertEquals("INR", body.currency());
        assertTrue(body.showRoutingInspector());
    }

    @Test
    void savesAndValidatesCountryCurrencyAndInspectorToggle() {
        AdminAuthService auth = mock(AdminAuthService.class);
        UserPreferenceRepository repo = mock(UserPreferenceRepository.class);
        when(auth.extractEmail("Bearer ok")).thenReturn(Optional.of("admin@dellivery.demo"));
        when(repo.findById("admin@dellivery.demo")).thenReturn(Optional.empty());
        when(repo.save(any(UserPreference.class))).thenAnswer(inv -> inv.getArgument(0));

        PreferencesController controller = new PreferencesController(auth, repo);
        ResponseEntity<?> resp = controller.updatePreferences("Bearer ok",
                new PreferencesController.PreferenceRequest("us", "usd", false));
        assertEquals(200, resp.getStatusCode().value());

        PreferencesController.PreferenceResponse body =
                (PreferencesController.PreferenceResponse) resp.getBody();
        assertEquals("US", body.country());
        assertEquals("USD", body.currency());
        assertFalse(body.showRoutingInspector());

        ResponseEntity<?> bad = controller.updatePreferences("Bearer ok",
                new PreferencesController.PreferenceRequest("ZZ", null, null));
        assertEquals(400, bad.getStatusCode().value());
    }

    @Test
    void rejectsUnauthenticatedRequests() {
        AdminAuthService auth = mock(AdminAuthService.class);
        UserPreferenceRepository repo = mock(UserPreferenceRepository.class);
        when(auth.extractEmail(any())).thenReturn(Optional.empty());

        PreferencesController controller = new PreferencesController(auth, repo);
        assertEquals(401, controller.getPreferences("Bearer bad").getStatusCode().value());
        assertEquals(401, controller.updatePreferences("Bearer bad",
                new PreferencesController.PreferenceRequest("IN", "INR", true)).getStatusCode().value());
    }
}
