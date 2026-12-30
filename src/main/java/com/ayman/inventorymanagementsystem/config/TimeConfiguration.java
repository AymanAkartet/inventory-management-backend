package com.ayman.inventorymanagementsystem.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.module.SimpleModule;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.ZoneId;

@Configuration
public class TimeConfiguration {

    @Bean
    public ZoneId applicationZone(
            @Value("${app.time.zone:}") String configuredZone) {

        if (configuredZone == null || configuredZone.isBlank()) {
            return ZoneId.systemDefault();
        }

        try {
            return ZoneId.of(configuredZone.strip());
        } catch (DateTimeException ex) {
            throw new IllegalStateException(
                    "app.time.zone must be a valid IANA time zone",
                    ex
            );
        }
    }

    @Bean
    public Clock applicationClock(ZoneId applicationZone) {
        return Clock.system(applicationZone);
    }

    @Bean
    public JsonMapperBuilderCustomizer localDateTimeOffsetJsonMapperCustomizer(
            ZoneId applicationZone) {

        return builder -> builder.addModule(
                createLocalDateTimeModule(applicationZone)
        );
    }

    public static SimpleModule createLocalDateTimeModule(ZoneId zone) {
        SimpleModule module = new SimpleModule(
                "OffsetAwareLocalDateTimeModule"
        );
        module.addSerializer(
                java.time.LocalDateTime.class,
                new LocalDateTimeOffsetSerializer(zone)
        );
        return module;
    }
}
