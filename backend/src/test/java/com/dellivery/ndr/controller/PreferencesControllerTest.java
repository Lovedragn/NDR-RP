package com.dellivery.ndr.controller;

import com.dellivery.ndr.entity.UserPreference;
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
        UserPreferenceRepository repo = mock(UserPreferenceRepository.class);
        when(repo.findById("admin@dellivery.demo")).thenReturn(Optional.empty());

        PreferencesController controller = new PreferencesController(repo);
        ResponseEntity<?> resp = controller.getPreferences("admin@dellivery.demo");
        assertEquals(200, resp.getStatusCode().value());

        PreferencesController.PreferenceResponse body =
                (PreferencesController.PreferenceResponse) resp.getBody();
        assertEquals("IN", body.country());
        assertEquals("INR", body.currency());
        assertTrue(body.showRoutingInspector());
    }

    @Test
    void savesAndValidatesCountryCurrencyAndInspectorToggle() {
        UserPreferenceRepository repo = mock(UserPreferenceRepository.class);
        when(repo.findById("admin@dellivery.demo")).thenReturn(Optional.empty());
        when(repo.save(any(UserPreference.class))).thenAnswer(inv -> inv.getArgument(0));

        PreferencesController controller = new PreferencesController(repo);
        ResponseEntity<?> resp = controller.updatePreferences("admin@dellivery.demo",
                new PreferencesController.PreferenceRequest("us", "usd", false));
        assertEquals(200, resp.getStatusCode().value());

        PreferencesController.PreferenceResponse body =
                (PreferencesController.PreferenceResponse) resp.getBody();
        assertEquals("US", body.country());
        assertEquals("USD", body.currency());
        assertFalse(body.showRoutingInspector());

        ResponseEntity<?> bad = controller.updatePreferences("admin@dellivery.demo",
                new PreferencesController.PreferenceRequest("ZZ", null, null));
        assertEquals(400, bad.getStatusCode().value());
    }
}
