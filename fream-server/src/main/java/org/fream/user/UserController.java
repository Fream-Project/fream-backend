package org.fream.user;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.gamemanagement.database.game.Game;
import org.fream.gamemanagement.database.game.GameServiceInterface;
import org.fream.mediamanagement.MultipartFileUpload;
import org.fream.social.comment.Comment;
import org.fream.social.comment.CommentServiceInterface;
import org.fream.social.friend.FriendRelation;
import org.fream.social.friend.FriendRelationServiceInterface;
import org.fream.social.messaging.MessageInterface;
import org.fream.social.tracker.GamingTrackerInterface;
import org.fream.social.tracker.OnlineTrackerInterface;
import org.fream.user.dto.UserAdminForm;
import org.fream.user.profilemedia.ProfileMediaException;
import org.fream.user.profilemedia.ProfileMediaFormat;
import org.fream.user.profilemedia.ProfileMediaServiceInterface;
import org.fream.user.profilemedia.ProfileMediaSlot;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.transaction.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.*;

/**
 * RestController for User management and information retrieval
 */
@RestController
@RequestMapping("/api/user")
public class UserController {

    private final UserServiceInternal userService;
    private final FriendRelationServiceInterface friendRelationService;
    private final CommentServiceInterface commentService;
    private final OwningGameServiceInterface owningGameService;
    private final GameServiceInterface gameService;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final ProfileMediaServiceInterface profileMediaService;
    private final OnlineTrackerInterface onlineTracker;
    private final GamingTrackerInterface gamingTracker;
    private final org.fream.permission.RoleService roleService;
    private final org.fream.permission.PermissionService permissions;

    /**
     * Names of the user's roles, highest first
     */
    private List<String> roleNames(User user) {
        return user instanceof UserEntity entity
                ? permissions.rolesOf(entity).stream().map(org.fream.permission.RoleEntity::getName).toList()
                : List.of();
    }

    public UserController(UserServiceInternal userService,
                          FriendRelationServiceInterface friendRelationService,
                          CommentServiceInterface commentService,
                          OwningGameServiceInterface owningGameService,
                          GameServiceInterface gameService, JwtAuthenticationFilter jwtAuthenticationFilter,
                          ProfileMediaServiceInterface profileMediaService, OnlineTrackerInterface onlineTracker,
                          GamingTrackerInterface gamingTracker,
                          org.fream.permission.RoleService roleService,
                          org.fream.permission.PermissionService permissions) {
        this.roleService = roleService;
        this.permissions = permissions;
        this.profileMediaService = profileMediaService;
        this.onlineTracker = onlineTracker;
        this.gamingTracker = gamingTracker;
        this.userService = userService;
        this.friendRelationService = friendRelationService;
        this.commentService = commentService;
        this.owningGameService = owningGameService;
        this.gameService = gameService;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    /**
     * Username of a user
     * @param userUUID: UUID user
     * @return ResponseEntity name or 404
     */
    @GetMapping("/name")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getName(@RequestParam UUID userUUID) {
        Optional<? extends User> userOpt = userService.findById(userUUID);
        return userOpt.<ResponseEntity<?>>map(user -> ResponseEntity.ok(user.getUsername()))
                .orElseGet(() -> ResponseEntity.ok("Not found"));
    }

    /**
     * Name and profile picture of a user, all a client needs for a list, chat or comment
     * Much lighter than the full profile
     */
    @GetMapping("/summary")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getSummary(@RequestParam UUID userUUID) {
        return userService.findById(userUUID)
                .<ResponseEntity<?>>map(user -> {
                    Map<String, Object> summary = new HashMap<>();
                    summary.put("uuid", user.getId().toString());
                    summary.put("username", user.getUsername());
                    summary.put("profilePictureId", user.getProfilePictureId() != null
                            ? user.getProfilePictureId().toString() : null);
                    summary.put("profileFrameId", blankToNull(user.getProfileFrameId()));
                    return ResponseEntity.ok(summary);
                })
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body("User not found"));
    }

    /**
     * Data of the small user card shown when hovering a name: picture, frame, card background, online state and,
     * for friends, and oneself, the game being played
     */
    @GetMapping("/card")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getCard(HttpServletRequest request, @RequestParam UUID userUUID) {
        UUID me = jwtAuthenticationFilter.getCurrentUserUUID(request);
        Optional<? extends User> userOpt = userService.findById(userUUID);
        if (userOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("User not found");
        }
        User user = userOpt.get();
        boolean self = userUUID.equals(me);
        boolean friend = !self && friendRelationService.findRelationOfUser1AndUser2(userUUID, me).isPresent();

        Map<String, Object> card = new HashMap<>();
        card.put("uuid", userUUID.toString());
        card.put("username", user.getUsername());
        card.put("profilePictureId", blankToNull(user.getProfilePictureId()));
        card.put("profileFrameId", blankToNull(user.getProfileFrameId()));
        card.put("cardBackground", profileMediaService.describe(user, ProfileMediaSlot.CARD_BACKGROUND).orElse(null));
        card.put("online", onlineTracker.isOnline(userUUID));
        card.put("isFriend", friend);
        card.put("isSelf", self);
        // What someone plays is only visible to their friends
        if (friend || self) {
            card.put("playingGameTitle", owningGameService.findByUserUUID(userUUID).stream()
                    .filter(og -> gamingTracker.isGaming(og.getId()))
                    .findFirst()
                    .flatMap(og -> gameService.findById(og.getGameUUID()))
                    .map(Game::getTitle)
                    .orElse(null));
        }
        return ResponseEntity.ok(card);
    }

    /**
     * Size limit and accepted formats per profile media slot, for the edit page
     */
    @GetMapping("/profile-media/limits")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getProfileMediaLimits(HttpServletRequest request) {
        UUID me = jwtAuthenticationFilter.getCurrentUserUUID(request);
        Map<String, Object> slots = new LinkedHashMap<>();
        for (ProfileMediaSlot slot : ProfileMediaSlot.values()) {
            slots.put(slot.pathName(), slot.formats().stream().map(ProfileMediaFormat::mimeType).toList());
        }
        return ResponseEntity.ok(Map.of("maxSizeMb", profileMediaService.maxSizeMb(me), "formats", slots));
    }

    /**
     * Upload profile picture / frame / background / card background, slot: picture, frame
     */
    @PostMapping("/profile-media/{slot}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> uploadProfileMedia(@PathVariable String slot, @RequestParam("file") MultipartFile file,
                                                HttpServletRequest request) {
        Optional<ProfileMediaSlot> target = ProfileMediaSlot.fromPathName(slot);
        if (target.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "UNKNOWN_SLOT"));
        }
        return storeProfileMedia(jwtAuthenticationFilter.getCurrentUserUUID(request), target.get(), file);
    }

    /**
     * Removes a profile media of the own user
     * @param slot: String slot path name
     * @param request: HttpServletRequest of the user
     * @return ResponseEntity ok, 404 unknown slot
     */
    @DeleteMapping("/profile-media/{slot}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> deleteProfileMedia(@PathVariable String slot, HttpServletRequest request) {
        Optional<ProfileMediaSlot> target = ProfileMediaSlot.fromPathName(slot);
        if (target.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "UNKNOWN_SLOT"));
        }
        requireSlot(jwtAuthenticationFilter.getCurrentUserUUID(request), target.get());
        profileMediaService.remove(jwtAuthenticationFilter.getCurrentUserUUID(request), target.get());
        return ResponseEntity.ok(Map.of("status", "removed"));
    }

    /**
     * Right to change a profile medium slot
     */
    static String slotPermission(ProfileMediaSlot slot) {
        return switch (slot) {
            case PICTURE -> org.fream.permission.CorePermissions.PROFILE_MEDIA_PICTURE;
            case FRAME -> org.fream.permission.CorePermissions.PROFILE_MEDIA_FRAME;
            case BACKGROUND -> org.fream.permission.CorePermissions.PROFILE_MEDIA_BACKGROUND;
            case CARD_BACKGROUND -> org.fream.permission.CorePermissions.PROFILE_MEDIA_CARD;
        };
    }

    /**
     * Helper Method: User may change the slot
     * @param userId: UUID user
     * @param slot: ProfileMediaSlot
     * @throws ProfileMediaException right missing
     */
    private void requireSlot(UUID userId, ProfileMediaSlot slot) {
        String key = slotPermission(slot);
        if (!org.fream.permission.CurrentUser.has(key)) {
            String name = permissions.definition(key).map(d -> d.name()).orElse(key);
            throw new org.fream.permission.PermissionException("PERMISSION_DENIED",
                    "You are missing the permission: " + name, key);
        }
    }

    /**
     * Helper Method: Stores an upload in a profile slot
     * @param userId: UUID user
     * @param slot: ProfileMediaSlot
     * @param file: MultipartFile upload
     * @return ResponseEntity media id or error
     */
    private ResponseEntity<?> storeProfileMedia(UUID userId, ProfileMediaSlot slot, MultipartFile file) {
        requireSlot(userId, slot);
        try {
            ProfileMediaServiceInterface.ProfileMedia saved = profileMediaService.upload(userId, slot, MultipartFileUpload.of(file));
            return ResponseEntity.ok(Map.of("mediaId", saved.id(), "mimeType", saved.mimeType(),
                    // older clients read this name
                    "profilePictureId", saved.id()));
        } catch (ProfileMediaException e) {
            HttpStatus status = "FILE_TOO_LARGE".equals(e.code()) ? HttpStatus.CONTENT_TOO_LARGE : HttpStatus.BAD_REQUEST;
            return ResponseEntity.status(status).body(Map.of(
                    "error", e.code(), "message", e.getMessage(), "maxSizeMb", profileMediaService.maxSizeMb(userId)));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "UPLOAD_FAILED", "message", String.valueOf(e.getMessage())));
        }
    }

    /**
     * Helper Method: Blank as null
     * @param value: String
     * @return String or null
     */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    /**
     * All users for the admin
     * @return ResponseEntity map of users
     */
    @GetMapping("/list")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_USERS_VIEW)
    public ResponseEntity<?> listUsers() {
        List<? extends User> users = userService.findAll();
        Map<String, Map<String, String>> usersMap = new HashMap<>();
        for (User user : users) {
            String uuid = String.valueOf(user.getId());
            Map<String, String> userInformation = Map.of(
                    "username", user.getUsername() != null ? user.getUsername() : "",
                    "roles", String.join(", ", roleNames(user))
            );

            usersMap.put(uuid, userInformation);
        }

        return ResponseEntity.ok(usersMap);
    }

    /**
     * Creates a user as admin
     * @param userAdminForm: UserAdminForm
     * @return ResponseEntity ok
     */
    @PostMapping("/add")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_USERS_MANAGE)
    public ResponseEntity<?> addUser(@RequestBody UserAdminForm userAdminForm) {
        userService.createUser(userAdminForm);
        return ResponseEntity.ok("User added!");
    }

    /**
     * User with friends, comments and games for the admin
     * @param userUUID: String id of the user
     * @return ResponseEntity details or 404
     */
    @GetMapping("/information")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_USERS_VIEW)
    public ResponseEntity<?> getUserInformation(@RequestParam String userUUID) {
        Optional<? extends User> userOpt = userService.findById(UUID.fromString(userUUID));
        if (userOpt.isEmpty()) {
            return ResponseEntity.status(404).body("User not found!");
        } else {
            User user = userOpt.get();
            List<String> roles = roleNames(user);

            // Friends
            List<String> friends = new ArrayList<>();
            for (FriendRelation friendRelation : this.friendRelationService.findAllWithUserInRelation(user.getId())) {
                String friendsUUID = friendRelation.getUser1UUID().toString();
                if (friendsUUID.equals(userUUID)) {
                    friendsUUID = friendRelation.getUser2UUID().toString();
                }
                friends.add(getUsernameIfPossible(UUID.fromString(friendsUUID)));
            }

            // Comments
            List<Comment> comments = this.commentService.findAllByCommentedObjectUUID(user.getId());

            record CommentDto(UUID id, String writerUsername, UUID writerUuid, MessageInterface message, LocalDateTime createdAt) {}

            List<CommentDto> commentDtos = new ArrayList<>();
            for (Comment comment : comments) {
                commentDtos.add(new CommentDto(
                        comment.getId(),
                        getUsernameIfPossible(comment.getWritersUUID()),
                        comment.getWritersUUID(),
                        comment.getMessage(),
                        comment.getCreatedAt()
                ));
            }

            // Owned Games
            List<String> ownedGames = new ArrayList<>();
            List<OwningGame> owningGameList = owningGameService.findByUserUUID(UUID.fromString(userUUID));
            for (OwningGame owningGame : owningGameList) {
                Optional<? extends Game> gameOpt = gameService.findById(owningGame.getGameUUID());
                gameOpt.ifPresent(game -> ownedGames.add(game.getTitle()));
            }

            return ResponseEntity.ok(Map.of(
                    "username", user.getUsername() != null ? user.getUsername() : "",
                    "roles", roles,
                    "friends", friends,
                    "comments", commentDtos,
                    "ownedGames", ownedGames,
                    "profilePictureId", user.getProfilePictureId() != null ? user.getProfilePictureId() : ""
            ));
        }
    }

    /**
     * Changes a user as admin
     * @param userAdminForm: UserAdminForm
     * @param userUUID: UUID user
     * @param request: HttpServletRequest of the admin
     * @return ResponseEntity ok or 404
     */
    @PostMapping("/edit")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_USERS_MANAGE)
    public ResponseEntity<?> editUser(@RequestBody UserAdminForm userAdminForm, @RequestParam UUID userUUID,
                                      HttpServletRequest request) {
        Optional<? extends User> userOpt = userService.findById(userUUID);
        if (userOpt.isPresent()) {
            // Setting the password of a higher user would be a way up: only users below the own highest role
            UUID actor = jwtAuthenticationFilter.getCurrentUserUUID(request);
            if (!actor.equals(userUUID) && userOpt.get() instanceof UserEntity entity) {
                roleService.requireManageable(permissions.effective(actor), entity);
            }
            userService.editUser(userOpt.get(), userAdminForm);
            return ResponseEntity.ok("User updated successfully!");
        }
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body("User not found!");
    }

    /**
     * Sets the profile picture of the own user by media id
     * @param request: HttpServletRequest of the user
     * @param profilePictureId: String media id
     * @return ResponseEntity ok
     */
    @PostMapping("/edit/pb")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.PROFILE_MEDIA_PICTURE)
    public ResponseEntity<?> updateProfilePicture(HttpServletRequest request, @RequestParam String profilePictureId) {
        UUID currentUserUUID = jwtAuthenticationFilter.getCurrentUserUUID(request);

        if (currentUserUUID == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("User not authenticated!");
        }

        if (!userService.existsById(currentUserUUID)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("User not found!");
        }

        userService.updateProfilePicture(currentUserUUID, profilePictureId);
        return ResponseEntity.ok("Profile picture updated");
    }

    /**
     * Deletes a user, last admin protected
     * @param userUUID: String id of the user
     * @param request: HttpServletRequest of the admin
     * @return ResponseEntity ok, 404 or 409
     */
    @PostMapping("/delete")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_USERS_MANAGE)
    public ResponseEntity<?> deleteUser(@RequestParam String userUUID, HttpServletRequest request) {
        Optional<? extends User> userOpt = userService.findById(UUID.fromString(userUUID));
        if (userOpt.isPresent()) {
            User user = userOpt.get();
            if (user instanceof UserEntity entity && roleService.isLastAdmin(entity)) {
                return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "LAST_ADMIN",
                        "message", "Deleting the last admin account is not allowed"));
            }
            // Only users below the own highest role, admins: everyone
            if (user instanceof UserEntity entity) {
                roleService.requireManageable(permissions.effective(jwtAuthenticationFilter.getCurrentUserUUID(request)), entity);
            }
            userService.deleteUser(user);
            return ResponseEntity.ok("User deleted!");
        } else {
            return ResponseEntity.status(404).body("User not found!");
        }
    }

    /**
     * Older clients: same as POST /profile-media/picture
     */
    @PostMapping("/profile-picture")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.PROFILE_MEDIA_PICTURE)
    public ResponseEntity<?> uploadProfilePicture(@RequestParam("file") MultipartFile file,
                                                  HttpServletRequest request) {
        return storeProfileMedia(jwtAuthenticationFilter.getCurrentUserUUID(request), ProfileMediaSlot.PICTURE, file);
    }

    /**
     * Older clients: same as DELETE /profile-media/picture
     */
    @DeleteMapping("/profile-picture")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.PROFILE_MEDIA_PICTURE)
    public ResponseEntity<?> deleteProfilePicture(HttpServletRequest request) {
        profileMediaService.remove(jwtAuthenticationFilter.getCurrentUserUUID(request), ProfileMediaSlot.PICTURE);
        return ResponseEntity.ok("Profile picture deleted successfully");
    }

    /**
     * Helper Method: Username or placeholder for deleted users
     * @param uuid: UUID user
     * @return String name
     */
    private String getUsernameIfPossible(UUID uuid) {
        Optional<? extends User> friendsOpt = userService.findById(uuid);
        if (friendsOpt.isEmpty()) {
            return uuid.toString() + " (User not found)";
        } else {
            return friendsOpt.get().getUsername();
        }
    }
}