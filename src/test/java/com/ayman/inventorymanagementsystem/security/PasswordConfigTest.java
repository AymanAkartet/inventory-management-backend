package com.ayman.inventorymanagementsystem.security;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordConfigTest {

    @Test
    void exposesExactlyOneBcryptEncoderBeanMethod() {
        Method[] beanMethods = java.util.Arrays.stream(PasswordConfig.class.getDeclaredMethods())
                .filter(method -> method.isAnnotationPresent(Bean.class))
                .toArray(Method[]::new);

        assertEquals(1, beanMethods.length);
        assertEquals(BCryptPasswordEncoder.class, beanMethods[0].getReturnType());
    }

    @Test
    void bcryptEncoderUsesStrengthTwelve() {
        BCryptPasswordEncoder encoder = new PasswordConfig().passwordEncoder();

        assertNotNull(encoder);
        String hash = encoder.encode("CorrectHorseBatteryStaple");
        assertTrue(hash.matches("^\\$2[aby]\\$12\\$[./0-9A-Za-z]{53}$"));
    }

    @Test
    void hashesAndVerifiesPasswordsWithoutReturningOrStoringPlaintext() {
        BCryptPasswordEncoder encoder = new PasswordConfig().passwordEncoder();
        String rawPassword = "CorrectHorseBatteryStaple";

        String firstHash = encoder.encode(rawPassword);
        String secondHash = encoder.encode(rawPassword);

        assertNotEquals(rawPassword, firstHash);
        assertNotEquals(firstHash, secondHash);
        assertFalse(firstHash.contains(rawPassword));
        assertFalse(secondHash.contains(rawPassword));
        assertTrue(encoder.matches(rawPassword, firstHash));
        assertTrue(encoder.matches(rawPassword, secondHash));
        assertFalse(encoder.matches(rawPassword + "x", firstHash));
    }
}
