package com.ayman.inventorymanagementsystem.dto;

import com.ayman.inventorymanagementsystem.entity.Language;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;

public class CompanyLanguageDeserializer extends StdDeserializer<Language> {

    public CompanyLanguageDeserializer() {
        super(Language.class);
    }

    @Override
    public Language deserialize(
            JsonParser parser,
            DeserializationContext context) throws JacksonException {

        if (!parser.hasToken(JsonToken.VALUE_STRING)) {
            return context.reportInputMismatch(
                    Language.class,
                    "Language must be a JSON string"
            );
        }

        String value = parser.getString();
        if ("EN".equals(value)) {
            return Language.EN;
        }
        if ("TR".equals(value)) {
            return Language.TR;
        }
        if ("FR".equals(value)) {
            return Language.FR;
        }
        if ("AR".equals(value)) {
            return Language.AR;
        }

        return context.reportInputMismatch(
                Language.class,
                "Language must be one of EN, TR, FR, AR"
        );
    }
}
