package org.fream.social.messaging;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of ChatService
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ChatServiceTest {

    @Autowired private ChatServiceInterface chatService;

    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    private final UUID c = UUID.randomUUID();

    /**
     * Same members give the same chat whatever the order
     */
    @Test
    void sameMembersGiveTheSameChatWhateverTheOrder() {
        UUID first = chatService.getOrCreateChat(new HashSet<>(Set.of(a, b)));
        UUID again = chatService.getOrCreateChat(new LinkedHashSet<>(List.of(b, a)));
        UUID group = chatService.getOrCreateChat(new HashSet<>(Set.of(a, b, c)));

        assertEquals(first, again);
        assertNotEquals(first, group);
        assertTrue(chatService.isUserInChat(first, a));
        assertFalse(chatService.isUserInChat(first, c));
        assertEquals(2, chatService.findByChatterId(a).size());
        assertEquals(1, chatService.findByChatterId(c).size());
    }

    /**
     * Leaving a two person chat deletes it
     */
    @Test
    void leavingATwoPersonChatDeletesIt() {
        UUID chat = chatService.getOrCreateChat(new HashSet<>(Set.of(a, b)));
        chatService.leaveChat(chat, a);
        assertTrue(chatService.findById(chat).isEmpty());
        assertEquals(Set.of(), chatService.findChatterIdsByChatId(chat));
    }

    /**
     * Leaving a group keeps it for the others
     */
    @Test
    void leavingAGroupKeepsItForTheOthers() {
        UUID chat = chatService.getOrCreateChat(new HashSet<>(Set.of(a, b, c)));
        chatService.leaveChat(chat, c);
        assertEquals(Set.of(a, b), chatService.findChatterIdsByChatId(chat));
    }

    /**
     * Unknown chats and strangers are harmless
     */
    @Test
    void unknownChatsAndStrangersAreHarmless() {
        UUID unknown = UUID.randomUUID();
        chatService.leaveChat(unknown, a);
        assertFalse(chatService.isUserInChat(unknown, a));
        UUID chat = chatService.getOrCreateChat(new HashSet<>(Set.of(a, b)));
        chatService.leaveChat(chat, c);
        assertEquals(Set.of(a, b), chatService.findChatterIdsByChatId(chat), "a stranger leaving changes nothing");
    }

    /**
     * Newest first puts chats without messages last
     */
    @Test
    void newestFirstPutsChatsWithoutMessagesLast() {
        UUID quiet = chatService.getOrCreateChat(new HashSet<>(Set.of(a, b)));
        List<Chat> chats = chatService.findByChatterIdNewestFirst(a);
        assertEquals(quiet, chats.getFirst().getId());
        assertTrue(chatService.findByChatterIdNewestFirst(UUID.randomUUID()).isEmpty());
    }
}
