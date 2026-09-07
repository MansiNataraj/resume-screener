package com.example.recruitmentplatform.persistence;

import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Persists a small String-to-String map (used for AI "evidence": which
 * resume text backs up a given skill/conclusion) as a single JSON TEXT
 * column, instead of a separate join table. A dedicated evidence table
 * would be more "proper" relationally, but for a handful of short
 * key/value pairs per screening result it's unnecessary complexity - this
 * converter keeps the mapping on the ScreeningResult row itself while
 * still storing/reading it as structured data (not a hand-rolled string
 * format).
 */
@Converter
public class StringMapConverter implements AttributeConverter<Map<String, String>, String> {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, String>> TYPE = new TypeReference<>() {
    };

    @Override
    public String convertToDatabaseColumn(Map<String, String> attribute) {
        if (attribute == null || attribute.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(attribute);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize evidence map", e);
        }
    }

    @Override
    public Map<String, String> convertToEntityAttribute(String dbData) {
        if (dbData == null || dbData.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return MAPPER.readValue(dbData, TYPE);
        } catch (Exception e) {
            // A row with unreadable JSON shouldn't crash the whole screening
            // read - evidence is a nice-to-have explanation, not the score itself.
            return new LinkedHashMap<>();
        }
    }
}
