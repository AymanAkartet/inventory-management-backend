package com.ayman.inventorymanagementsystem.security;

import com.ayman.inventorymanagementsystem.exception.InvalidPasswordException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PasswordPolicyTest {

    private static final String EXPECTED_MESSAGE =
            "Password must be between 8 and 72 UTF-8 bytes";

    @Test
    void rejectsSevenAsciiBytes() {
        assertInvalid("1234567");
    }

    @Test
    void acceptsEightAsciiBytes() {
        assertDoesNotThrow(() -> PasswordPolicy.validate("12345678"));
    }

    @Test
    void acceptsSeventyTwoAsciiBytes() {
        assertDoesNotThrow(() -> PasswordPolicy.validate("a".repeat(72)));
    }

    @Test
    void rejectsSeventyThreeAsciiBytes() {
        assertInvalid("a".repeat(73));
    }

    @Test
    void rejectsNullPassword() {
        InvalidPasswordException exception = assertThrows(
                InvalidPasswordException.class,
                () -> PasswordPolicy.validate(null)
        );

        assertEquals(EXPECTED_MESSAGE, exception.getMessage());
    }

    @Test
    void enforcesUtf8ByteBoundariesForMultiByteCharacters() {
        String twoByteCharacter = "\u00e9";
        assertDoesNotThrow(() -> PasswordPolicy.validate(twoByteCharacter.repeat(36)));
        assertInvalid(twoByteCharacter.repeat(36) + "a");

        String threeByteCharacter = "\u20ac";
        assertDoesNotThrow(() -> PasswordPolicy.validate(threeByteCharacter.repeat(24)));
        assertInvalid(threeByteCharacter.repeat(24) + "a");

        String fourByteCharacter = "\uD83D\uDE00";
        assertDoesNotThrow(() -> PasswordPolicy.validate(fourByteCharacter.repeat(18)));
        assertInvalid(fourByteCharacter.repeat(18) + "a");
        assertDoesNotThrow(() -> PasswordPolicy.validate(fourByteCharacter.repeat(2)));
        assertInvalid(fourByteCharacter + "abc");
    }

    @Test
    void preservesWhitespaceWithoutTrimmingOrModifyingValue() {
        String surroundedPassword = "    a    ";

        assertDoesNotThrow(() -> PasswordPolicy.validate(surroundedPassword));
        assertEquals("    a    ", surroundedPassword);
        assertDoesNotThrow(() -> PasswordPolicy.validate("        "));
        assertInvalid("       ");
    }

    @Test
    void invalidPasswordMessageIsFixedAndDoesNotContainSubmittedPassword() {
        String submittedPassword = "secret!";
        InvalidPasswordException exception = assertThrows(
                InvalidPasswordException.class,
                () -> PasswordPolicy.validate(submittedPassword)
        );

        assertEquals(EXPECTED_MESSAGE, exception.getMessage());
        assertFalse(exception.getMessage().contains(submittedPassword));
    }

    private static void assertInvalid(String password) {
        InvalidPasswordException exception = assertThrows(
                InvalidPasswordException.class,
                () -> PasswordPolicy.validate(password)
        );

        assertEquals(EXPECTED_MESSAGE, exception.getMessage());
    }
}
