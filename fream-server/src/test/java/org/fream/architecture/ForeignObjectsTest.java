package org.fream.architecture;

import org.fream.gamemanagement.database.executor.GameExecutor;
import org.fream.gamemanagement.database.executor.GameExecutorServiceInterface;
import org.fream.gamemanagement.database.game.Game;
import org.fream.gamemanagement.database.game.GameServiceInterface;
import org.fream.gamemanagement.database.genre.Genre;
import org.fream.gamemanagement.database.genre.GenreServiceInterface;
import org.fream.gamemanagement.database.library.Library;
import org.fream.gamemanagement.database.library.LibraryServiceInterface;
import org.fream.mediamanagement.MediaServiceInterface;
import org.fream.social.comment.Comment;
import org.fream.social.comment.CommentServiceInterface;
import org.fream.social.friend.FriendRelation;
import org.fream.social.friend.FriendRelationServiceInterface;
import org.fream.social.messaging.RawMessage;
import org.fream.social.messaging.RawMessageServiceInterface;
import org.fream.social.messaging.datamessage.DataMessage;
import org.fream.user.OwningGame;
import org.fream.user.OwningGameServiceInterface;
import org.fream.user.User;
import org.fream.user.UserServiceInterface;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Plugins get the domain interfaces, not the entities
 * An object the services did not load themselves, made up by a plugin, is refused with a clear error before any change
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ForeignObjectsTest {

    @Autowired private UserServiceInterface userService;
    @Autowired private GameServiceInterface gameService;
    @Autowired private LibraryServiceInterface libraryService;
    @Autowired private GenreServiceInterface genreService;
    @Autowired private GameExecutorServiceInterface gameExecutorService;
    @Autowired private CommentServiceInterface commentService;
    @Autowired private FriendRelationServiceInterface friendRelationService;
    @Autowired private OwningGameServiceInterface owningGameService;
    @Autowired private RawMessageServiceInterface rawMessageService;
    @MockitoSpyBean private MediaServiceInterface mediaService;

    /**
     * Helper Method: Made up object of a domain interface, not loaded by a service
     * @param type: Class<T> interface to fake
     * @return T fake object
     */
    private static <T> T foreign(Class<T> type) {
        T object = mock(type);
        when(((Object) object).toString()).thenReturn("foreign " + type.getSimpleName());
        return object;
    }

    /**
     * Helper Method: Call is refused as foreign object
     * @param call: Executable service call
     */
    private static void refused(Executable call) {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, call);
        assertTrue(e.getMessage().contains("was not loaded by"), e.getMessage());
    }

    /**
     * Every save refuses made up objects
     */
    @Test
    void everySaveRefusesMadeUpObjects() {
        refused(() -> userService.save(foreign(User.class)));
        refused(() -> userService.deleteUser(foreign(User.class)));
        refused(() -> gameService.save(foreign(Game.class)));
        refused(() -> libraryService.save(foreign(Library.class)));
        refused(() -> libraryService.delete(foreign(Library.class)));
        refused(() -> genreService.save(foreign(Genre.class)));
        refused(() -> gameExecutorService.save(foreign(GameExecutor.class)));
        refused(() -> commentService.save(foreign(Comment.class)));
        refused(() -> commentService.delete(foreign(Comment.class)));
        refused(() -> friendRelationService.save(foreign(FriendRelation.class)));
        refused(() -> friendRelationService.delete(foreign(FriendRelation.class)));
        refused(() -> owningGameService.save(foreign(OwningGame.class)));
        refused(() -> rawMessageService.save(foreign(RawMessage.class)));
    }

    /**
     * A made up message cannot delete someones media
     */
    @Test
    void aMadeUpMessageCannotDeleteSomeonesMedia() throws Exception {
        UUID victimMedia = UUID.randomUUID();
        RawMessage forged = foreign(RawMessage.class);
        when(forged.getMessage()).thenReturn(new DataMessage("x", victimMedia, "image/png", UUID.randomUUID()));
        Comment forgedComment = foreign(Comment.class);
        when(forgedComment.getMessage()).thenReturn(new DataMessage("x", victimMedia, "image/png", UUID.randomUUID()));

        refused(() -> rawMessageService.deleteWithFile(forged));
        refused(() -> commentService.delete(forgedComment));
        verify(mediaService, never()).deleteMedia(any());
    }
}
