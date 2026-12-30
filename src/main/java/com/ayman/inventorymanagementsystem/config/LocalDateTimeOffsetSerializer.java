package com.ayman.inventorymanagementsystem.config;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Serializes stored timezone-naive LocalDateTime values as offset-aware
 * ISO-8601 strings by interpreting them in the configured application zone.
 */
public class LocalDateTimeOffsetSerializer
        extends ValueSerializer<LocalDateTime> {

    private final ZoneId zone;

    public LocalDateTimeOffsetSerializer(ZoneId zone) {
        if (zone == null) {
            throw new IllegalArgumentException("zone must not be null");
        }
        this.zone = zone;
    }

    @Override
    public void serialize(
            LocalDateTime value,
            JsonGenerator generator,
            SerializationContext context) {

        generator.writeString(
                value.atZone(zone).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
        );
    }
}
