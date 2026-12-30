package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.service.ReportDateParser.ParsedReportDate;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReportDateParserTest {

    private static final ZoneId CASABLANCA =
            ZoneId.of("Africa/Casablanca");
    private static final ZoneId ISTANBUL =
            ZoneId.of("Europe/Istanbul");

    @Test
    void parsesDateOnlyAsStartOfCalendarDay() {
        ParsedReportDate parsed =
                ReportDateParser.parse("2026-07-01", CASABLANCA);

        assertThat(parsed.queryDateTime())
                .isEqualTo(LocalDateTime.parse("2026-07-01T00:00:00"));
        assertThat(parsed.calendarDate())
                .isEqualTo(LocalDate.parse("2026-07-01"));
    }

    @Test
    void convertsOffsetAwareIstanbulMidnightToCasablancaQueryBound() {
        ParsedReportDate parsed = ReportDateParser.parse(
                "2026-07-01T00:00:00+03:00",
                CASABLANCA
        );

        assertThat(parsed.queryDateTime())
                .isEqualTo(LocalDateTime.parse("2026-06-30T22:00:00"));
        assertThat(parsed.calendarDate())
                .isEqualTo(LocalDate.parse("2026-07-01"));
    }

    @Test
    void convertsCasablancaMidnightToIstanbulQueryBound() {
        ParsedReportDate parsed = ReportDateParser.parse(
                "2026-01-15T00:00:00+01:00",
                ISTANBUL
        );

        assertThat(parsed.queryDateTime())
                .isEqualTo(LocalDateTime.parse("2026-01-15T02:00:00"));
        assertThat(parsed.calendarDate())
                .isEqualTo(LocalDate.parse("2026-01-15"));
    }

    @Test
    void convertsUtcTimestampWithZDesignator() {
        ParsedReportDate parsed = ReportDateParser.parse(
                "2026-07-01T00:00:00Z",
                CASABLANCA
        );

        assertThat(parsed.queryDateTime())
                .isEqualTo(LocalDateTime.parse("2026-07-01T01:00:00"));
        assertThat(parsed.calendarDate())
                .isEqualTo(LocalDate.parse("2026-07-01"));
    }

    @Test
    void acceptsLegacyNaiveLocalDateTimeAsWallClockInApplicationZone() {
        ParsedReportDate parsed = ReportDateParser.parse(
                "2026-01-15T10:30:00",
                CASABLANCA
        );

        assertThat(parsed.queryDateTime())
                .isEqualTo(LocalDateTime.parse("2026-01-15T10:30:00"));
        assertThat(parsed.calendarDate())
                .isEqualTo(LocalDate.parse("2026-01-15"));
    }

    @Test
    void rejectsNullBlankAndMalformedValuesWithBadRequest() {
        assertBadRequest(null);
        assertBadRequest("   ");
        assertBadRequest("not-a-date");
        assertBadRequest("2026-02-30");
        assertBadRequest("2026-01-01T25:00:00");
    }

    private void assertBadRequest(String value) {
        assertThatThrownBy(() -> ReportDateParser.parse(value, CASABLANCA))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(
                        ((ResponseStatusException) ex).getStatusCode()
                ).isEqualTo(HttpStatus.BAD_REQUEST));
    }
}
