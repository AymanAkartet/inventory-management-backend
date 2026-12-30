package com.ayman.inventorymanagementsystem.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

/**
 * Parses report boundary parameters without silently guessing an instant.
 *
 * <p>Accepted inputs:</p>
 * <ul>
 *     <li>ISO date-only values (YYYY-MM-DD), treated as start of that calendar
 *     day in the application zone;</li>
 *     <li>Offset-aware or zone-aware ISO date-times, converted to the
 *     application zone's local date-time for repository queries;</li>
 *     <li>Legacy naive ISO date-times, interpreted as wall-clock values in the
 *     application zone because that is how stored LocalDateTime values are
 *     written.</li>
 * </ul>
 */
public final class ReportDateParser {

    public static final String INVALID_DATE_MESSAGE =
            "Invalid report date. Use an ISO-8601 date or date-time with offset.";

    private static final Pattern DATE_ONLY_PATTERN =
            Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    private ReportDateParser() {
    }

    public record ParsedReportDate(
            LocalDateTime queryDateTime,
            LocalDate calendarDate,
            boolean startsAtDayBoundary
    ) {
    }

    public static ParsedReportDate parse(String rawValue, ZoneId zone) {
        if (zone == null) {
            throw new IllegalArgumentException("zone must not be null");
        }

        if (rawValue == null || rawValue.isBlank()) {
            throw badRequest();
        }

        String value = rawValue.strip();

        if (DATE_ONLY_PATTERN.matcher(value).matches()) {
            try {
                LocalDate date = LocalDate.parse(
                        value,
                        DateTimeFormatter.ISO_LOCAL_DATE
                );
                return new ParsedReportDate(date.atStartOfDay(), date, true);
            } catch (DateTimeParseException ex) {
                throw badRequest();
            }
        }

        try {
            OffsetDateTime offsetDateTime = OffsetDateTime.parse(
                    value,
                    DateTimeFormatter.ISO_OFFSET_DATE_TIME
            );
            return new ParsedReportDate(
                    offsetDateTime.atZoneSameInstant(zone).toLocalDateTime(),
                    offsetDateTime.toLocalDate(),
                    offsetDateTime.toLocalTime().equals(LocalTime.MIDNIGHT)
            );
        } catch (DateTimeParseException ignored) {
            // Try zone-aware and legacy local formats below.
        }

        try {
            ZonedDateTime zonedDateTime = ZonedDateTime.parse(
                    value,
                    DateTimeFormatter.ISO_ZONED_DATE_TIME
            );
            return new ParsedReportDate(
                    zonedDateTime.withZoneSameInstant(zone).toLocalDateTime(),
                    zonedDateTime.toLocalDate(),
                    zonedDateTime.toLocalTime().equals(LocalTime.MIDNIGHT)
            );
        } catch (DateTimeParseException ignored) {
            // Try legacy naive local date-time below.
        }

        try {
            LocalDateTime localDateTime = LocalDateTime.parse(
                    value,
                    DateTimeFormatter.ISO_LOCAL_DATE_TIME
            );
            return new ParsedReportDate(
                    localDateTime,
                    localDateTime.toLocalDate(),
                    localDateTime.toLocalTime().equals(LocalTime.MIDNIGHT)
            );
        } catch (DateTimeParseException ex) {
            throw badRequest();
        }
    }

    private static ResponseStatusException badRequest() {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                INVALID_DATE_MESSAGE
        );
    }
}
