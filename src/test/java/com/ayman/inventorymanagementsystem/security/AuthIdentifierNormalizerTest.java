package com.ayman.inventorymanagementsystem.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AuthIdentifierNormalizerTest {

    private Locale originalLocale;

    @BeforeEach
    void rememberDefaultLocale() {
        originalLocale = Locale.getDefault();
    }

    @AfterEach
    void restoreDefaultLocale() {
        Locale.setDefault(originalLocale);
    }

    @Test
    void normalizesUsernameAndEmailUnderDefaultLocale() {
        Locale.setDefault(Locale.US);

        assertEquals("inventoryadmin", AuthIdentifierNormalizer.normalizeUsername("  InventoryAdmin  "));
        assertEquals("user@example.com", AuthIdentifierNormalizer.normalizeEmail("  User@Example.COM  "));
    }

    @Test
    void normalizesWithRootLocaleWhenTurkishLocaleIsDefault() {
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));

        assertEquals("admin", AuthIdentifierNormalizer.normalizeUsername("  ADMIN  "));
        assertEquals("inventory@example.com", AuthIdentifierNormalizer.normalizeEmail("  INVENTORY@EXAMPLE.COM  "));
    }

    @Test
    void stripsSurroundingWhitespaceAndPreservesInternalCharacters() {
        assertEquals(
                "inventory   admin.user+tag",
                AuthIdentifierNormalizer.normalizeUsername(" \t Inventory   Admin.User+Tag \n ")
        );
        assertEquals(
                "first.last+tag@example.com",
                AuthIdentifierNormalizer.normalizeEmail("  First.Last+Tag@Example.COM  ")
        );
    }

    @Test
    void rejectsNullIdentifiers() {
        assertThrows(NullPointerException.class, () -> AuthIdentifierNormalizer.normalizeUsername(null));
        assertThrows(NullPointerException.class, () -> AuthIdentifierNormalizer.normalizeEmail(null));
    }
}
