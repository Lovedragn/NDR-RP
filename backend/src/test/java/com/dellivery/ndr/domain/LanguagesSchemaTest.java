package com.dellivery.ndr.domain;

import com.dellivery.ndr.domain.entity.Language;
import com.dellivery.ndr.repository.LanguageRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class LanguagesSchemaTest {

    @Autowired
    private LanguageRepository languageRepository;

    @Test
    void schemaSqlDefinesLanguagesLookupAndForeignKeys() throws IOException {
        Path schemaPath = Path.of("src/main/resources/schema.sql");
        String sql = Files.readString(schemaPath, StandardCharsets.UTF_8);

        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS languages"), "languages table must exist");
        assertTrue(sql.contains("code  VARCHAR(16) PRIMARY KEY"), "languages.code must be VARCHAR(16) PRIMARY KEY");
        assertTrue(sql.contains("INSERT INTO languages (code, label) VALUES"), "languages seed rows must exist");

        assertTrue(sql.contains("preferred_language    VARCHAR(16) NOT NULL DEFAULT 'en' REFERENCES languages(code)"));
        assertTrue(sql.contains("language                  VARCHAR(16) NOT NULL DEFAULT 'en' REFERENCES languages(code)"));
        assertTrue(sql.contains("language        VARCHAR(16) NOT NULL DEFAULT 'en' REFERENCES languages(code)"));
        assertTrue(sql.contains("language            VARCHAR(16) NOT NULL REFERENCES languages(code)"));

        assertFalse(sql.contains("CHECK (preferred_language IN ('en', 'hi', 'ta'))"));
        assertFalse(sql.contains("CHECK (language IN ('en', 'hi', 'ta'))"));
    }

    @Test
    void h2PostgresModeEnforcesLanguageForeignKeysAndAllowsDynamicCodes() {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:langfk_" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "sa",
                ""
        );
        JdbcTemplate jdbc = new JdbcTemplate(ds);

        jdbc.execute("""
                CREATE TABLE languages (
                    code  VARCHAR(16) PRIMARY KEY,
                    label VARCHAR(64) NOT NULL
                )
                """);
        jdbc.update("INSERT INTO languages (code, label) VALUES ('en', 'English'), ('hi', 'हिन्दी'), ('ta', 'தமிழ்')");

        jdbc.execute("""
                CREATE TABLE shipments (
                    id                 BIGSERIAL PRIMARY KEY,
                    awb                VARCHAR(64) NOT NULL UNIQUE,
                    preferred_language VARCHAR(16) NOT NULL DEFAULT 'en' REFERENCES languages(code)
                )
                """);
        jdbc.execute("""
                CREATE TABLE conversations (
                    id          BIGSERIAL PRIMARY KEY,
                    shipment_id BIGINT NOT NULL REFERENCES shipments(id),
                    language    VARCHAR(16) NOT NULL DEFAULT 'en' REFERENCES languages(code)
                )
                """);
        jdbc.execute("""
                CREATE TABLE messages (
                    id              BIGSERIAL PRIMARY KEY,
                    conversation_id BIGINT NOT NULL REFERENCES conversations(id),
                    language        VARCHAR(16) NOT NULL DEFAULT 'en' REFERENCES languages(code)
                )
                """);
        jdbc.execute("""
                CREATE TABLE rescue_outcomes (
                    id              BIGSERIAL PRIMARY KEY,
                    shipment_id     BIGINT NOT NULL REFERENCES shipments(id),
                    conversation_id BIGINT NOT NULL UNIQUE REFERENCES conversations(id),
                    language        VARCHAR(16) NOT NULL REFERENCES languages(code)
                )
                """);

        // Register a brand-new language without altering constraints
        jdbc.update("INSERT INTO languages (code, label) VALUES (?, ?)", "mr", "मराठी");

        jdbc.update("INSERT INTO shipments (id, awb, preferred_language) VALUES (1, 'AWB-MR', 'mr')");
        jdbc.update("INSERT INTO conversations (id, shipment_id, language) VALUES (10, 1, 'mr')");
        jdbc.update("INSERT INTO messages (id, conversation_id, language) VALUES (100, 10, 'mr')");
        jdbc.update("INSERT INTO rescue_outcomes (id, shipment_id, conversation_id, language) VALUES (1000, 1, 10, 'mr')");

        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM rescue_outcomes WHERE language = 'mr'", Integer.class));

        // Unregistered language codes must fail FK checks on all four tables
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("INSERT INTO shipments (id, awb, preferred_language) VALUES (2, 'AWB-BAD', 'xx')"));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("INSERT INTO conversations (id, shipment_id, language) VALUES (11, 1, 'xx')"));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("INSERT INTO messages (id, conversation_id, language) VALUES (101, 10, 'xx')"));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("INSERT INTO rescue_outcomes (id, shipment_id, conversation_id, language) VALUES (1001, 1, 10, 'xx')"));
    }

    @Test
    void languageRepositoryEnsureLanguageIsIdempotentAndNormalizesCode() {
        Language created = languageRepository.ensureLanguage("  BN  ", "বাংলা");
        assertEquals("bn", created.getCode());
        assertEquals("বাংলা", created.getLabel());

        Language existing = languageRepository.ensureLanguage("bn", "Different Label");
        assertEquals("bn", existing.getCode());
        assertEquals("বাংলা", existing.getLabel());
        assertTrue(languageRepository.existsById("bn"));
    }
}
