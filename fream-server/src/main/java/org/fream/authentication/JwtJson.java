package org.fream.authentication;

import io.jsonwebtoken.io.AbstractDeserializer;
import io.jsonwebtoken.io.AbstractSerializer;
import io.jsonwebtoken.io.Deserializer;
import io.jsonwebtoken.io.Serializer;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.OutputStream;
import java.io.Reader;
import java.util.Map;

/**
 * JSON of JWT header and claims with Jackson 3, the server's only JSON library
 * jjwt's own module jjwt-jackson needs Jackson 2, so builder and parser get these two explicitly
 */
public final class JwtJson {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    /**
     * Writes header and claims
     */
    public static final Serializer<Map<String, ?>> SERIALIZER = new AbstractSerializer<>() {
        @Override
        protected void doSerialize(Map<String, ?> value, OutputStream out) {
            MAPPER.writeValue(out, value);
        }
    };

    /**
     * Reads header and claims as map, numbers stay Integer / Long like jjwt expects
     */
    public static final Deserializer<Map<String, ?>> DESERIALIZER = new AbstractDeserializer<>() {
        @Override
        protected Map<String, ?> doDeserialize(Reader reader) {
            return MAPPER.readValue(reader, new TypeReference<Map<String, Object>>() {});
        }
    };

    private JwtJson() {
    }
}
