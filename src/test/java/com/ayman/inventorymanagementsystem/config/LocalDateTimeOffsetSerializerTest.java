package com.ayman.inventorymanagementsystem.config;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class LocalDateTimeOffsetSerializerTest {

    record TimestampPayload(LocalDateTime value) {
    }

    record DatePayload(LocalDate value) {
    }

    private JsonMapper mapperFor(String zoneId) {
        return JsonMapper.builder()
                .addModule(
                        TimeConfiguration.createLocalDateTimeModule(
                                ZoneId.of(zoneId)
                        )
                )
                .build();
    }

    @Test
    void serializesNaiveLocalDateTimeWithConfiguredZoneOffset() {
        JsonMapper mapper = mapperFor("Africa/Casablanca");

        String json = mapper.writeValueAsString(
                new TimestampPayload(
                        LocalDateTime.parse("2026-07-01T10:30:00")
                )
        );

        assertThat(json)
                .contains("\"2026-07-01T10:30:00+01:00\"");
    }

    @Test
    void serializesUsingEuropeIstanbulOffset() {
        JsonMapper mapper = mapperFor("Europe/Istanbul");

        String json = mapper.writeValueAsString(
                new TimestampPayload(
                        LocalDateTime.parse("2026-07-01T00:00:00")
                )
        );

        assertThat(json)
                .contains("\"2026-07-01T00:00:00+03:00\"");
    }

    @Test
    void serializesUtcWithZDesignatorOnlyWhenZoneIsUtc() {
        JsonMapper mapper = mapperFor("UTC");

        String json = mapper.writeValueAsString(
                new TimestampPayload(
                        LocalDateTime.parse("2026-01-15T10:30:00")
                )
        );

        assertThat(json)
                .contains("\"2026-01-15T10:30:00Z\"");
    }

    @Test
    void doesNotFalselyAppendZForNonUtcZone() {
        JsonMapper mapper = mapperFor("Europe/Istanbul");

        String json = mapper.writeValueAsString(
                new TimestampPayload(
                        LocalDateTime.parse("2026-01-15T10:30:00")
                )
        );

        assertThat(json)
                .contains("\"2026-01-15T10:30:00+03:00\"")
                .doesNotContain("Z\"");
    }

    @Test
    void serializesDateOnlyValuesAsCalendarDates() {
        JsonMapper mapper = mapperFor("Africa/Casablanca");

        String json = mapper.writeValueAsString(
                new DatePayload(LocalDate.parse("2026-07-01"))
        );

        assertThat(json).isEqualTo("{\"value\":\"2026-07-01\"}");
    }

    @Test
    void customizerRegistersModuleThroughSpringJsonMapperBuilder() {
        TimeConfiguration configuration = new TimeConfiguration();
        ZoneId zone = ZoneId.of("Africa/Casablanca");
        JsonMapper.Builder builder = JsonMapper.builder();

        configuration.localDateTimeOffsetJsonMapperCustomizer(zone)
                .customize(builder);

        JsonMapper mapper = builder.build();
        String json = mapper.writeValueAsString(
                new TimestampPayload(
                        LocalDateTime.parse("2026-07-01T10:30:00")
                )
        );

        assertThat(json)
                .contains("\"2026-07-01T10:30:00+01:00\"");
    }

    @Test
    void applicationClockUsesConfiguredZone() {
        TimeConfiguration configuration = new TimeConfiguration();
        ZoneId zone = ZoneId.of("Europe/Istanbul");

        Clock clock = configuration.applicationClock(zone);

        assertThat(clock.getZone()).isEqualTo(zone);
    }
}
