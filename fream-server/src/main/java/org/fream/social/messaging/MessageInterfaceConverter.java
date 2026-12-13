package org.fream.social.messaging;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * JPA AttributeConverter for serializing {@link MessageInterface} objects into JSON strings
 * for database storage and deserializing them back into entities
 */
@Converter
public class MessageInterfaceConverter implements AttributeConverter<MessageInterface, String> {

    // Stored rows keep their format: timestamps as number arrays like before Jackson 3, which writes ISO text by default
    private static final JsonMapper mapper = JsonMapper.builder()
            .enable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();

    /**
     * Converts {@link MessageInterface} entity attribute into JSON string representation
     * to store in the database column
     *
     * @param attribute MessageInterface instance to convert
     * @return JSON string or null if the attribute is null
     */
    @Override
    public String convertToDatabaseColumn(MessageInterface attribute) {
        // Return null if there is no message object to process
        if (attribute == null) return null;

        try {
            // Serialize message object to JSON string
            return mapper.writeValueAsString(attribute);
        } catch (JacksonException e) {
            // Wrap Jackson serialization error in unchecked exception
            throw new IllegalArgumentException("Error converting message to JSON", e);
        }
    }

    /**
     * Converts JSON string from database column back into {@link MessageInterface} entity attribute
     *
     * @param dbData JSON string retrieved from the database
     * @return Deserialized MessageInterface instance or null if dbData is null/empty
     */
    @Override
    public MessageInterface convertToEntityAttribute(String dbData) {
        // Return null if database column contains no payload
        if (dbData == null || dbData.isEmpty()) return null;

        try {
            // Deserialize JSON string back into MessageInterface object
            return mapper.readValue(dbData, MessageInterface.class);
        } catch (JacksonException e) {
            // Wrap Jackson deserialization error in unchecked exception
            throw new IllegalArgumentException("Error reading message from JSON", e);
        }
    }
}