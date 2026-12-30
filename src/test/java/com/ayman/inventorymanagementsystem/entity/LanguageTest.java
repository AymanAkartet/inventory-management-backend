package com.ayman.inventorymanagementsystem.entity;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LanguageTest {

    @Test
    void supportedLanguageCodesMatchApprovedValues() {
        assertArrayEquals(
                new Language[]{
                        Language.EN,
                        Language.TR,
                        Language.FR,
                        Language.AR
                },
                Language.values()
        );
        assertEquals("EN", Language.EN.name());
        assertEquals("TR", Language.TR.name());
        assertEquals("FR", Language.FR.name());
        assertEquals("AR", Language.AR.name());
    }

    @Test
    void textDirectionsMatchApprovedLanguages() {
        Set<String> approvedDirections = Set.of("ltr", "rtl");

        for (Language language : Language.values()) {
            String expectedDirection = language == Language.AR ? "rtl" : "ltr";

            assertEquals(expectedDirection, language.getDirection());
            assertTrue(approvedDirections.contains(language.getDirection()));
        }
    }
}
