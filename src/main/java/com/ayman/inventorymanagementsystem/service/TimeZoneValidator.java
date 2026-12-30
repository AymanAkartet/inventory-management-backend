package com.ayman.inventorymanagementsystem.service;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validates saved and exported time-zone identifiers with the same rules as
 * the frontend so the backend never accepts a value the client rejects.
 */
public final class TimeZoneValidator {

    public static final int MAX_LENGTH = 64;
    public static final String INVALID_TIME_ZONE_MESSAGE =
            "Invalid time zone";

    private static final Pattern OFFSET_TIME_ZONE_PATTERN =
            Pattern.compile("^[+-](?:0\\d|1[0-8])(?::?[0-5]\\d)?$");

    private static final Pattern GMT_PREFIX_OFFSET_PATTERN =
            Pattern.compile("^(?:GMT|UTC|UT)[+-]");

    private static final Set<String> SUPPORTED_SHORT_TIME_ZONES = Set.of(
            "CET",
            "CST6CDT",
            "Cuba",
            "EET",
            "EST5EDT",
            "Egypt",
            "Eire",
            "GB",
            "GB-Eire",
            "GMT",
            "GMT0",
            "Greenwich",
            "Hongkong",
            "Iceland",
            "Iran",
            "Israel",
            "Jamaica",
            "Japan",
            "Kwajalein",
            "Libya",
            "MET",
            "MST7MDT",
            "NZ",
            "NZ-CHAT",
            "Navajo",
            "PRC",
            "PST8PDT",
            "Poland",
            "Portugal",
            "ROK",
            "Singapore",
            "Turkey",
            "UCT",
            "UTC",
            "Universal",
            "W-SU",
            "WET",
            "Zulu"
    );

    private TimeZoneValidator() {
    }

    public static boolean isValid(String timeZone) {
        if (timeZone == null) {
            return false;
        }

        String value = timeZone.strip();

        if (value.isEmpty() || value.length() > MAX_LENGTH) {
            return false;
        }

        if (value.startsWith("+") || value.startsWith("-")) {
            return isValidOffsetTimeZone(value);
        }

        // Reject Java-only identifiers that browsers/ICU reject or normalize
        // differently so a saved preference can never become invalid on the
        // client.
        if ("Z".equalsIgnoreCase(value)
                || GMT_PREFIX_OFFSET_PATTERN.matcher(value).find()) {
            return false;
        }

        if (!value.contains("/")) {
            if (!SUPPORTED_SHORT_TIME_ZONES.contains(value)) {
                return false;
            }
        } else {
            for (String segment : value.split("/", -1)) {
                if (segment.isEmpty()) {
                    return false;
                }

                char first = segment.charAt(0);
                if (!Character.isUpperCase(first)
                        && !Character.isDigit(first)) {

                    return false;
                }
            }
        }

        try {
            ZoneId.of(value);
            return true;
        } catch (DateTimeException ex) {
            return false;
        }
    }

    private static boolean isValidOffsetTimeZone(String value) {
        if (!OFFSET_TIME_ZONE_PATTERN.matcher(value).matches()) {
            return false;
        }

        String normalized = value.substring(1).replace(":", "");
        int hours = Integer.parseInt(normalized.substring(0, 2));
        int minutes = normalized.length() > 2
                ? Integer.parseInt(normalized.substring(2, 4))
                : 0;

        if (hours == 18 && minutes != 0) {
            return false;
        }

        try {
            ZoneId.of(value);
            return true;
        } catch (DateTimeException ex) {
            return false;
        }
    }
}
