package org.fream.social.messaging;

import org.fream.social.messaging.datamessage.DataMessage;
import org.fream.social.messaging.systemmessage.SystemMessage;
import org.fream.social.messaging.types.SystemMessageType;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of MessageInterfaceConverter: rows stored before the switch to Jackson 3 stay readable and new rows keep
 * their format
 */
class MessageInterfaceConverterTest {

    private final MessageInterfaceConverter converter = new MessageInterfaceConverter();

    /**
     * A data message exactly as Jackson 2 stored it: class name as type, timestamp as number array
     */
    @Test
    void readsDataMessageStoredByJackson2() {
        String row = "{\"@class\":\"org.fream.social.messaging.datamessage.DataMessage\","
                + "\"senderId\":\"6f1d2c4e-8a1b-4c7e-9d2f-1a2b3c4d5e6f\",\"timestamp\":[2026,11,3,18,4,5,123456789],"
                + "\"content\":\"hallo\",\"mediaId\":null,\"mimeType\":null}";

        MessageInterface message = converter.convertToEntityAttribute(row);

        DataMessage data = assertInstanceOf(DataMessage.class, message);
        assertEquals("hallo", data.getContent());
        assertEquals(UUID.fromString("6f1d2c4e-8a1b-4c7e-9d2f-1a2b3c4d5e6f"), data.getSenderId());
        assertEquals(LocalDateTime.of(2026, 11, 3, 18, 4, 5, 123456789), data.getTimestamp());
    }

    /**
     * A system message as Jackson 2 stored it
     */
    @Test
    void readsSystemMessageStoredByJackson2() {
        String row = "{\"@class\":\"org.fream.social.messaging.systemmessage.SystemMessage\","
                + "\"systemMessageType\":\"NOTIFICATION\",\"senderId\":null,\"timestamp\":[2026,11,3,18,4],"
                + "\"payload\":\"{}\"}";

        SystemMessage system = assertInstanceOf(SystemMessage.class, converter.convertToEntityAttribute(row));

        assertEquals(SystemMessageType.NOTIFICATION, system.getSystemMessageType());
        assertEquals(LocalDateTime.of(2026, 11, 3, 18, 4), system.getTimestamp());
    }

    /**
     * New rows are written like the old ones and read back the same
     */
    @Test
    void writesTheStoredFormat() {
        DataMessage message = new DataMessage("hi", null, null, UUID.randomUUID());
        message.setTimestamp(LocalDateTime.of(2026, 12, 12, 9, 30, 15, 7));

        String row = converter.convertToDatabaseColumn(message);

        assertTrue(row.contains("\"@class\":\"org.fream.social.messaging.datamessage.DataMessage\""), row);
        assertTrue(row.contains("\"timestamp\":[2026,12,12,9,30,15,7]"), row);
        DataMessage back = assertInstanceOf(DataMessage.class, converter.convertToEntityAttribute(row));
        assertEquals(message.getTimestamp(), back.getTimestamp());
        assertEquals("hi", back.getContent());
    }
}
