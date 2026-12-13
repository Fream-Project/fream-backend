package org.fream.social;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.social.comment.CommentServiceInterface;
import org.fream.social.friend.FriendRelation;
import org.fream.social.friend.FriendRelationEntity;
import org.fream.social.friend.FriendRelationServiceInterface;
import org.fream.social.messaging.MessagingTrackerInterface;
import org.fream.social.messaging.RawMessage;
import org.fream.social.messaging.RawMessageEntity;
import org.fream.social.messaging.RawMessageServiceInterface;
import org.fream.social.messaging.systemmessage.SystemMessage;
import org.fream.social.messaging.types.SystemMessageType;
import org.fream.social.tracker.GamingTrackerInterface;
import org.fream.social.tracker.OnlineTrackerInterface;
import org.fream.user.*;
import org.fream.user.profilemedia.ProfileMediaServiceInterface;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Profile Controller handles all social profile related requests
 * No Admin Mappings, just common user request
 */
@RestController
@Slf4j
@RequestMapping("/api/profile")
public class ProfileController {

    private final org.fream.permission.PermissionService permissions;

    private final FriendRelationServiceInterface friendRelationService;
    private final OwningGameServiceInterface owningGameService;
    private final CommentServiceInterface commentService;
    private final UserServiceInterface userService;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final RawMessageServiceInterface rawMessageService;
    private final MessagingTrackerInterface messagingTracker;
    private final PasswordEncoder passwordEncoder;
    private final OnlineTrackerInterface onlineTracker;
    private final GamingTrackerInterface gamingTracker;
    private final ProfileMediaServiceInterface profileMediaService;

    public ProfileController(PasswordEncoder passwordEncoder,
                             FriendRelationServiceInterface friendRelationService,
                             OwningGameServiceInterface owningGameService,
                             CommentServiceInterface commentService,
                             UserServiceInterface userService,
                             JwtAuthenticationFilter jwtAuthenticationFilter,
                             RawMessageServiceInterface rawMessageService,
                             MessagingTrackerInterface messagingTracker,
                             OnlineTrackerInterface onlineTracker,
                             GamingTrackerInterface gamingTracker,
                             ProfileMediaServiceInterface profileMediaService,
            org.fream.permission.PermissionService permissions) {
        this.permissions = permissions;
        this.profileMediaService = profileMediaService;
        this.passwordEncoder = passwordEncoder;
        this.friendRelationService = friendRelationService;
        this.owningGameService = owningGameService;
        this.commentService = commentService;
        this.userService = userService;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.rawMessageService = rawMessageService;
        this.messagingTracker = messagingTracker;
        this.onlineTracker = onlineTracker;
        this.gamingTracker = gamingTracker;
    }

    /**
     * Endpoint to remove a friend relation between the current user and the specified friend UUID
     * @param request: HttpServletRequest Object
     * @param friendsUUID: UUID of the friend to remove
     * @return ResponseEntity with status of the deletion
     */
    @PostMapping("/friend/remove")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.FRIENDS_USE)
    public ResponseEntity<?> removeFriend(HttpServletRequest request, @RequestParam UUID friendsUUID) {
        // Check if friend relation exists
        Optional<FriendRelation> friendRelationOpt = friendRelationService
                .findRelationOfUser1AndUser2(jwtAuthenticationFilter.getCurrentUserUUID(request), friendsUUID);
        if (friendRelationOpt.isEmpty()) {
            return ResponseEntity.status(404).body("Friend Relation not found! Not a friend?");
        }

        // Delete friend relation
        friendRelationService.delete(friendRelationOpt.get());

        // Successful deletion
        return ResponseEntity.ok("Friend deleted");
    }

    /**
     * Endpoint to edit a user field for the current user
     * @param request: HttpServletRequest Object
     * @param field: The field to edit, "username", "password", "description"
     * @param value: The new value for the field
     * @return ResponseEntity with the result of the edit operation
     */
    @PostMapping("/me/edit/{field}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> editUser(HttpServletRequest request, @PathVariable String field,
                                      @RequestParam String value) {
        // The own password can always be changed, name, description etc. need profile.edit
        if (!"password".equals(field)) {
            org.fream.permission.CurrentUser.require(org.fream.permission.CorePermissions.PROFILE_EDIT, "Edit profile");
        }
        // Get current authenticated user UUID
        UUID meUUID = jwtAuthenticationFilter.getCurrentUserUUID(request);

        // Get Optional User Entity
        Optional<? extends User> meOpt = userService.findById(meUUID);

        // Check if user exists and is of type UserEntity
        if (meOpt.isEmpty() || !(meOpt.get() instanceof UserEntity me)) {
            return ResponseEntity.status(404).body("User not found!");
        }

        // Keep if any changes were made
        boolean changed = false;
        // Do changes
        switch (field) {
            case "username":
                // Check if username already exists
                if (userService.existsByUsername(value)) {
                    return ResponseEntity.badRequest().body("Username already taken");
                }
                // Set new username
                me.setUsername(value);
                changed = true;
                break;
            case "password":
                // Set new password, enc
                me.setEncPassword(passwordEncoder.encode(value));
                changed = true;
                break;
            case "description":
                // Set new description
                me.setDescription(value);
                changed = true;
                break;
        }

        // Save changes
        if (changed) {
            userService.save(me);
        }

        return ResponseEntity.ok(field + " changed and saved");
    }

    /**
     * Get Data of the current logged-in user
     * @param request HttpServletRequest Object
     * @return ResponseEntity with the current user data
     */
    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    public ResponseEntity<?> getMyUserData(HttpServletRequest request) {
        // Get UUID
        UUID userUUID = jwtAuthenticationFilter.getCurrentUserUUID(request);
        // Return Data
        return getUserData(request, userUUID);
    }

    /**
     * Get Data of a specific user
     * @param request: HttpServletRequest Object
     * @param userUUID: UUID of the user to get data for
     * @return ResponseEntity with the user data
     */
    @GetMapping("/{userUUID}")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    public ResponseEntity<?> getUserData(HttpServletRequest request, @PathVariable UUID userUUID) {
        UUID me = jwtAuthenticationFilter.getCurrentUserUUID(request);
        if (!userUUID.equals(me)) {
            org.fream.permission.CurrentUser.require(org.fream.permission.CorePermissions.PROFILE_VIEW_OTHERS, "See other profiles");
        }
        // Get User Data
        Optional<? extends User> userOpt = userService.findById(userUUID);

        // Check if user exists
        if (userOpt.isPresent()) {
            User user = userOpt.get();
            // Get common Data of the User
            Map<String, Object> ret = getUserDataMap(user);

            // Check if current user is requesting his own profile
            if (jwtAuthenticationFilter.getCurrentUserUUID(request).equals(userUUID)) {
                // My Profile
                // Boolean for Frontend to know: that is his data
                ret.put("myProfile", true);
                // Add all Incoming Friend Requests, UUIDs of the attempting users
                ret.put("incomingFriendRequests", new ArrayList<>(user.getIncomingFriendRequest()));
                // Requests the user sent that are still pending, UUIDs of the requested users
                ret.put("outgoingFriendRequests", new ArrayList<>(user.getOutgoingFriendRequest()));
            } else {
                // Other Profile
                // Boolean for Frontend to know: that is not his data
                ret.put("myProfile", false);
                // Already friends?
                ret.put("isAlreadyMyFriend", friendRelationService.findRelationOfUser1AndUser2(user.getId(),
                        jwtAuthenticationFilter.getCurrentUserUUID(request)).isPresent());
                if (ret.get("isAlreadyMyFriend").equals(false)) {
                    // Not already friends: Check if he has a pending friend request
                    ret.put("isAlreadyRequested", user.getIncomingFriendRequest()
                            .contains(jwtAuthenticationFilter.getCurrentUserUUID(request)));
                }
            }

            // Return Data
            return ResponseEntity.ok(ret);
        }

        // User not found
        return ResponseEntity.status(404).body("User not found!");
    }

    /**
     * Endpoint to send a friend request from the current user to another user
     * @param request: HttpServletRequest Object
     * @param friendUUID:: UUID of the friend to send the request to
     * @return ResponseEntity with status of the request
     */
    @PostMapping("/FriendRequest/send")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.FRIENDS_USE)
    public ResponseEntity<?> sendFriendRequest(HttpServletRequest request, @RequestParam UUID friendUUID) {
        UUID me = jwtAuthenticationFilter.getCurrentUserUUID(request);
        Optional<? extends User> meOpt = userService.findById(me);
        Optional<? extends User> friendOpt = userService.findById(friendUUID);

        // Check if both users exist
        if (meOpt.isEmpty() || friendOpt.isEmpty()) {
            return ResponseEntity.status(404).body("User not found!");
        }

        // Check if both users are different user
        if (me.equals(friendUUID)) {
            return ResponseEntity.status(400).body("Cant send friend request to yourself");
        }

        // Check if Internal handling is responsible for the request
        if (!(meOpt.get() instanceof UserEntity meUser) || !(friendOpt.get() instanceof UserEntity friendUser)) {
            return ResponseEntity.status(500).body("Internal User representation error");
        }

        // Already friends: nothing to ask, a second request would create a second friendship
        if (alreadyFriends(me, friendUUID)) {
            return ResponseEntity.status(409).body("Already friends");
        }

        // Check if current user already has a request pending from the other user
        // if so: accept it instead of creating a new request
        if (meUser.getIncomingFriendRequest().contains(friendUUID)) {
            return changeFriendRequest(request, friendUUID, "accept");
        }

        // Create new request
        // Friend: add to incoming requests
        friendUser.getIncomingFriendRequest().add(me);
        // Current User: add to outgoing requests
        meUser.getOutgoingFriendRequest().add(friendUUID);

        // Save changes to both users
        userService.save(meUser);
        userService.save(friendUser);

        // Create System Message for Friend Request to Friend
        createFriendRequestSystemMessage(me, friendUUID);
        return ResponseEntity.ok().body("Requested");
    }

    /**
     * Endpoint to accept or decline a friend request from another user
     * @param request: HttpServletRequest Object
     * @param friendUUID: Friend UUID to accept or decline the request for
     * @param status: "accept" or "decline" the request
     * @return ResponseEntity with status of the request
     */
    @PostMapping("/FriendRequest/{status}")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.FRIENDS_USE)
    public ResponseEntity<?> changeFriendRequest(HttpServletRequest request, @RequestParam UUID friendUUID, @PathVariable String status) {
        // Check if status is correct
        if (!status.equalsIgnoreCase("accept") && !status.equalsIgnoreCase("decline")) {
            return ResponseEntity.badRequest().body("Illegal Status");
        }

        // Get current user and friend
        UUID me = jwtAuthenticationFilter.getCurrentUserUUID(request);
        Optional<? extends User> meOpt = userService.findById(me);
        Optional<? extends User> friendOpt = userService.findById(friendUUID);

        // Check if both users exist
        if (meOpt.isEmpty() || friendOpt.isEmpty()) {
            return ResponseEntity.status(404).body("User not found!");
        }

        // Check if Internal handling is responsible for the request
        if (!(meOpt.get() instanceof UserEntity meUser) || !(friendOpt.get() instanceof UserEntity friendUser)) {
            return ResponseEntity.status(500).body("Internal User representation error");
        }

        // Check if their is a pending friend request from the friend to the current user
        if (!meUser.getIncomingFriendRequest().contains(friendUUID)) {
            return ResponseEntity.status(404).body("No pending friend request from this user");
        }

        // Remove the friend request from both users, incoming and outgoing
        friendUser.getOutgoingFriendRequest().remove(me);
        meUser.getIncomingFriendRequest().remove(friendUUID);

        // Save changes to both users
        userService.save(meUser);
        userService.save(friendUser);

        // Create Friend Relation in "accept" case, not twice: an old request between friends only goes away
        if (status.equalsIgnoreCase("accept") && alreadyFriends(me, friendUUID)) {
            return ResponseEntity.ok().body("Updated");
        }
        if (status.equalsIgnoreCase("accept")) {
            FriendRelation friendRelation = new FriendRelationEntity();
            friendRelation.setUser1UUID(me);
            friendRelation.setUser2UUID(friendUUID);
            friendRelationService.save(friendRelation);
            // Send System Message to Friend: friend request was accepted
            createFriendRequestAcceptedMessage(me, friendUUID);
        } else {
            // Send System Message to Friend: friend request was declined
            createFriendRequestDeclinedMessage(me, friendUUID);
        }

        // Response Entity with status
        return ResponseEntity.ok().body("Updated");
    }

    /**
     * Search for a user by username
     * @param searchTerm: The term to search for in usernames
     * @return ResponseEntity with a list of UUIDs of the found users
     */
    @GetMapping("/search/{searchTerm}")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.USERS_SEARCH)
    public ResponseEntity<?> searchProfile(@PathVariable String searchTerm) {
        return ResponseEntity.ok().body(new HashSet<>(userService.searchIdsByUsername(searchTerm)));
    }

    /**
     * Endpoint to start a gaming session with a specific game
     * @param owningGameUUID: UUID of the game to start session
     * @return ResponseEntity with status of the operation
     */
    @PostMapping("/gaming/start/{owningGameUUID}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> startGaming(@PathVariable UUID owningGameUUID) {
        // Set Gaming
        gamingTracker.setGaming(owningGameUUID);
        return ResponseEntity.ok().build();
    }

    /**
     * Endpoint to stop a gaming session with a specific game
     * @param owningGameUUID: UUID of the game to stop session
     * @return ResponseEntity with status of the operation
     */
    @PostMapping("/gaming/stop/{owningGameUUID}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> stopGaming(@PathVariable UUID owningGameUUID) {
        // Stop Gaming
        gamingTracker.stopGaming(owningGameUUID);
        return ResponseEntity.ok().build();
    }

    /**
     * Helper-Record for owned games in UserDataMap
     * @param gameUUID: UUID of the game entity
     * @param playtimeMinutes: Playtime in minutes
     * @param lastPlayed: Last played date
     * @param boughtDateTime: Date of purchase
     * @param playing: Whether the user is currently playing the game
     */
    private record OwnedGame(String gameUUID, String playtimeMinutes, LocalDateTime lastPlayed, LocalDateTime boughtDateTime, boolean playing) {}

    /**
     * Helper-Record for friends in UserDataMap
     * @param friendUUID: UUID of the friend
     * @param since: Date since the friendship started
     */
    private record FriendInfo(String friendUUID, LocalDateTime since) {}

    /**
     * Helper-Method: Creates a map of user data
     *
     * @param user: User Entity to get data from
     * @return Map with User Data
     *
     * TODO: ADD LAST ONLINE IF OFFLINE
     */
    private Map<String, Object> getUserDataMap(User user) {
        Map<String, Object> ret = new HashMap<>();
        // Basic Data
        ret.put("uuid", user.getId().toString());
        ret.put("username", user.getUsername());
        ret.put("description", user.getDescription());
        ret.put("profilePictureId", user.getProfilePictureId() != null ? user.getProfilePictureId() : "");
        // Frame / profile background / card background: {id, mimeType} or null each
        ret.putAll(profileMediaService.describeDecorations(user));

        // Friends
        List<FriendRelation> friendRelations = friendRelationService.findAllWithUserInRelation(user.getId());
        List<FriendInfo> friendsUUIDs = new ArrayList<>();
        for (FriendRelation friendRelation : friendRelations) {
            // Every Friendship: Others UUID and starting point
            friendsUUIDs.add(new FriendInfo(friendRelation.getOtherUUID(user.getId()).toString(),
                    friendRelation.getSince()));
        }
        ret.put("friends", friendsUUIDs);

        // Games
        List<OwningGame> owningGames = owningGameService.findByUserUUID(user.getId());
        List<OwnedGame> ownedGames = new ArrayList<>();
        for (OwningGame owningGame : owningGames) {
            // Every OwningGame: Game UUID, Playtime, minutes, Last Played, Bought Date and if currently playing
            ownedGames.add(new OwnedGame(owningGame.getGameUUID().toString(),
                    String.valueOf(owningGame.getPlaytimeMinutes()),
                    owningGame.getLastPlayed(), owningGame.getBoughtDateTime(),
                    gamingTracker.isGaming(owningGame.getId())
            ));
        }
        ret.put("ownedGames", ownedGames);

        // Comment Count of User, how much he was written
        ret.put("commentCount", commentService.countByWritersUUID(user.getId()));

        // Online Status
        ret.put("online", onlineTracker.isOnline(user.getId()));

        // Return Map
        return ret;
    }

    /**
     * Helper Method: SystemMessage for incoming friend requests
     * @param senderId: UUID of Sender of the request
     * @param receiverId: UUID of Receiver of the request
     */
    private void createFriendRequestSystemMessage(UUID senderId, UUID receiverId) {
        // Create System Message
        RawMessage systemMessage = new RawMessageEntity();
        // System Message has no chatID, because it is a notification
        systemMessage.setChatIds(null);
        // Set Message to new System Message, Type FRIEND_REQUEST
        systemMessage.setMessage(new SystemMessage(SystemMessageType.FRIEND_REQUEST, senderId));
        // Save Raw Message
        systemMessage = rawMessageService.save(systemMessage);
        // track Message
        messagingTracker.trackMessage(receiverId, systemMessage.getId());
    }

    /**
     * Helper-Method: SystemMessage for accepted friend requests
     * @param senderId UUID of the accepter of the friend request
     * @param receiverId UUID of the requester of the friend request
     */
    private void createFriendRequestAcceptedMessage(UUID senderId, UUID receiverId) {
        // Create System Message
        RawMessage systemMessage = new RawMessageEntity();
        // System Message has no chatID, because it is a notification
        systemMessage.setChatIds(null);
        // Set Message to new System Message, Type FRIEND_REQUEST_ACCEPTED
        systemMessage.setMessage(new SystemMessage(SystemMessageType.FRIEND_REQUEST_ACCEPTED, senderId));
        // Save Raw Message
        systemMessage = rawMessageService.save(systemMessage);

        // track Message
        messagingTracker.trackMessage(receiverId, systemMessage.getId());
    }

    /**
     * Helper-Method: SystemMessage for declined friend requests
     * @param senderId UUID of the decliner of the friend request
     * @param receiverId UUID of the requester of the friend request
     */
    private void createFriendRequestDeclinedMessage(UUID senderId, UUID receiverId) {
        // Create System Message
        RawMessage systemMessage = new RawMessageEntity();
        // System Message has no chatID, because it is a notification
        systemMessage.setChatIds(null);
        // Set Message to new System Message, Type FRIEND_REQUEST_DECLINED
        systemMessage.setMessage(new SystemMessage(SystemMessageType.FRIEND_REQUEST_DECLINED, senderId));
        // Save Raw Message
        systemMessage = rawMessageService.save(systemMessage);

        // track Message
        messagingTracker.trackMessage(receiverId, systemMessage.getId());
    }

    /**
     * Helper Method: Two users are friends
     * @param a: UUID user
     * @param b: UUID other user
     * @return true if a relation exists
     */
    private boolean alreadyFriends(UUID a, UUID b) {
        return friendRelationService.findAllWithUserInRelation(a).stream()
                .anyMatch(r -> b.equals(r.getUser1UUID()) || b.equals(r.getUser2UUID()));
    }
}
