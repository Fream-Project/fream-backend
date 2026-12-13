package org.fream.events;

import org.fream.mediamanagement.FileUpload;
import org.fream.mediamanagement.Media;
import org.fream.mediamanagement.MediaCategory;
import org.fream.mediamanagement.MediaServiceInterface;
import org.fream.settings.SettingsServiceInterface;
import org.fream.social.friend.FriendRelation;
import org.fream.social.friend.FriendRelationEntity;
import org.fream.social.friend.FriendRelationServiceInterface;
import org.fream.social.tracker.GamingTrackerInterface;
import org.fream.social.tracker.OnlineTrackerInterface;
import org.fream.user.OwningGameEntity;
import org.fream.user.OwningGameServiceInterface;
import org.fream.user.User;
import org.fream.user.UserServiceInternal;
import org.fream.user.dto.UserAdminForm;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every core change publishes its event with the right ids, recorded as published, before delivery
 */
@SpringBootTest
@ActiveProfiles("test")
@RecordApplicationEvents
class CoreEventsTest {

    @Autowired private ApplicationEvents events;
    @Autowired private UserServiceInternal users;
    @Autowired private MediaServiceInterface media;
    @Autowired private SettingsServiceInterface settings;
    @Autowired private FriendRelationServiceInterface friends;
    @Autowired private OwningGameServiceInterface owning;
    @Autowired private GamingTrackerInterface gaming;
    @Autowired private OnlineTrackerInterface online;

    @TempDir
    Path root;

    /**
     * Setup before each test
     */
    @BeforeEach
    void mediaInTemp() {
        settings.updateSettingValue("fream_data_root_path", root.toString());
    }

    /**
     * Helper Method: Published events of a type
     * @param type: Class<E> event class
     * @return List of events
     */
    private <E extends FreamEvent> List<E> published(Class<E> type) {
        return events.stream(type).toList();
    }

    /**
     * User created and deleted
     */
    @Test
    void userCreatedAndDeleted() {
        String name = "ev" + UUID.randomUUID().toString().substring(0, 8);
        users.createUser(new UserAdminForm(name, "pw-123456"));
        User user = users.findByUsername(name).orElseThrow();
        assertEquals(List.of(new CoreEvents.UserCreated(user.getId())), published(CoreEvents.UserCreated.class));

        user.setDescription("changed");
        users.save(user);
        assertEquals(1, published(CoreEvents.UserCreated.class).size(), "an update is no creation");

        users.deleteUser(user);
        assertEquals(List.of(new CoreEvents.UserDeleted(user.getId())), published(CoreEvents.UserDeleted.class));
    }

    /**
     * Media stored and deleted
     */
    @Test
    void mediaStoredAndDeleted() throws Exception {
        UUID owner = UUID.randomUUID();
        Media m = media.uploadMedia(FileUpload.ofBytes("a.png", "image/png", new byte[]{1}), MediaCategory.forPlugin("shop", "x"), owner);
        assertEquals(List.of(new CoreEvents.MediaStored(m.getId(), MediaCategory.forPlugin("shop", "x"), owner)),
                published(CoreEvents.MediaStored.class));
        media.deleteMedia(m.getId());
        // second time: nothing there, no event
        media.deleteMedia(m.getId());
        assertEquals(List.of(new CoreEvents.MediaDeleted(m.getId(), MediaCategory.forPlugin("shop", "x"))),
                published(CoreEvents.MediaDeleted.class));
    }

    /**
     * Friendship created and removed
     */
    @Test
    void friendshipCreatedAndRemoved() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        FriendRelation relation = new FriendRelationEntity();
        relation.setUser1UUID(a);
        relation.setUser2UUID(b);
        friends.save(relation);
        // update: no second event
        friends.save(friends.findRelationOfUser1AndUser2(a, b).orElseThrow());
        friends.delete(friends.findRelationOfUser1AndUser2(a, b).orElseThrow());
        assertEquals(List.of(new CoreEvents.FriendshipCreated(a, b)), published(CoreEvents.FriendshipCreated.class));
        assertEquals(List.of(new CoreEvents.FriendshipRemoved(a, b)), published(CoreEvents.FriendshipRemoved.class));
    }

    /**
     * Owned game and a game session
     */
    @Test
    void ownedGameAndAGameSession() {
        UUID user = UUID.randomUUID();
        UUID game = UUID.randomUUID();
        OwningGameEntity owned = new OwningGameEntity();
        owned.setUserUUID(user);
        owned.setGameUUID(game);
        owning.save(owned);
        assertEquals(List.of(new CoreEvents.GameOwned(user, game)), published(CoreEvents.GameOwned.class));

        UUID owningId = owning.findByUserUUID(user).getFirst().getId();
        gaming.setGaming(owningId);
        // heartbeat of the same session: no new start
        gaming.setGaming(owningId);
        gaming.stopGaming(owningId);
        // already stopped: no second end
        gaming.stopGaming(owningId);
        assertEquals(List.of(new CoreEvents.GameSessionStarted(user, game)), published(CoreEvents.GameSessionStarted.class));
        List<CoreEvents.GameSessionEnded> ended = published(CoreEvents.GameSessionEnded.class);
        assertEquals(1, ended.size(), ended.toString());
        assertEquals(game, ended.getFirst().gameId());
        assertTrue(ended.getFirst().minutes() >= 0);
    }

    /**
     * Coming online once
     */
    @Test
    void comingOnlineOnce() {
        UUID user = UUID.randomUUID();
        online.setOnline(user);
        online.setOnline(user);
        assertEquals(List.of(new CoreEvents.UserOnline(user)), published(CoreEvents.UserOnline.class));
    }
}
