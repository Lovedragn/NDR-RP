package com.dellivery.ndr.repository;

import com.dellivery.ndr.domain.entity.Language;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Locale;

public interface LanguageRepository extends JpaRepository<Language, String> {

    /**
     * Ensures a language code exists in {@code languages} before inserting FK-constrained rows.
     * Normalizes code to trimmed lowercase; uses the code itself as label if none is provided.
     */
    default Language ensureLanguage(String code, String label) {
        String normalizedCode = code == null || code.isBlank()
                ? "en"
                : code.trim().toLowerCase(Locale.ROOT);
        String resolvedLabel = (label == null || label.isBlank()) ? normalizedCode : label.trim();
        return findById(normalizedCode)
                .orElseGet(() -> save(new Language(normalizedCode, resolvedLabel)));
    }
}
