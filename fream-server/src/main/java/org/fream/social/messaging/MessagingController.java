package org.fream.social.messaging;

import org.fream.api.ApiProviderRegistryInterface;
import org.fream.api.dto.GifResultForm;
import org.fream.api.gif.AbstractGifApiProvider;
import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.mediamanagement.Media;
import org.fream.mediamanagement.MediaCategory;
import org.fream.mediamanagement.MediaServiceInterface;
import org.fream.mediamanagement.MultipartFileUpload;
import org.fream.settings.SettingsServiceInterface;
import org.fream.social.messaging.datamessage.DataMessage;
import org.fream.social.messaging.systemmessage.SystemMessage;
import org.fream.social.messaging.types.SystemMessageType;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * Rest Controller for Messaging
 */
@RestController
@Slf4j
@RequestMapping("/api/messaging")
public class MessagingController {

    private final org.fream.permission.PermissionService permissions;

    private final SettingsServiceInterface settingsService;
    private final RawMessageServiceInterface rawMessageService;
    private final MessagingTrackerInterface messagingTracker;
    private final ChatServiceInterface chatService;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final ApiProviderRegistryInterface apiProviderRegistry;
    private final MediaServiceInterface mediaService;

    public MessagingController(SettingsServiceInterface settingsService,
                               RawMessageServiceInterface rawMessageService,
                               MessagingTrackerInterface messagingTracker,
                               ChatServiceInterface chatService,
                               JwtAuthenticationFilter jwtAuthenticationFilter,
                               ApiProviderRegistryInterface apiProviderRegistry,
                               MediaServiceInterface mediaService,
            org.fream.permission.PermissionService permissions) {
        this.permissions = permissions;
        this.settingsService = settingsService;
        this.rawMessageService = rawMessageService;
        this.messagingTracker = messagingTracker;
        this.chatService = chatService;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.apiProviderRegistry = apiProviderRegistry;
        this.mediaService = mediaService;
    }

    /**
     * Helper-Method: Get UUID of the currently authenticated user
     * @param request HttpServletRequest object
     * @return UUID of the current user
     */
    private UUID getCurrentUserId(HttpServletRequest request) {
        return jwtAuthenticationFilter.getCurrentUserUUID(request);
    }

    /**
     * Endpoint for sending a message
     * @param chatId UUID of the chat
     * @param content String content of the message, optional
     * @param file MultipartFile containing the attachment, optional
     * @param request HttpServletRequest object
     * @return ResponseEntity with the status of the message sending
     */
    @PostMapping(value = "/send", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.CHAT_USE)
    public ResponseEntity<?> sendMessage(
            @RequestParam("chatId") UUID chatId,
            @RequestParam(value = "content", required = false) String content,
            @RequestParam(value = "file", required = false) MultipartFile file,
            HttpServletRequest request) {

        UUID senderId = getCurrentUserId(request);

        // Check if user is part of the chat
        if (!chatService.isUserInChat(chatId, senderId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("You are not part of this chat.");
        }

        // Check if message contains file or content
        boolean hasContent = content != null && !content.trim().isEmpty();
        boolean hasFile = file != null && !file.isEmpty();
        if (!hasContent && !hasFile) {
            return ResponseEntity.badRequest().body("Message must contain either text content or an attached file.");
        }

        UUID mediaId = null;
        String mimeType = null;

        // Handle file upload
        if (hasFile) {
            org.fream.permission.CurrentUser.require(org.fream.permission.CorePermissions.CHAT_ATTACHMENTS, "Chat attachments");
            long maxBytes = permissions.limitBytes(senderId, org.fream.permission.CorePermissions.LIMIT_CHAT_ATTACHMENT_MB);

            // Check if file size exceeds the maximum allowed size
            if (file.getSize() > maxBytes) {
                long maxMb = maxBytes / (1024 * 1024);
                return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE)
                        .body(Map.of(
                                "error", "FILE_TOO_LARGE",
                                "message", "The uploaded file exceeds the maximum allowed size of " + maxMb + " MB."
                        ));
            }

            try {
                // Upload and save file
                Media media = mediaService.uploadMedia(MultipartFileUpload.of(file), MediaCategory.CHAT_ATTACHMENT, senderId);
                mediaId = media.getId();
                mimeType = file.getContentType() != null ? file.getContentType() : "application/octet-stream";
            } catch (IOException e) {
                log.error("Failed to save attachment", e);
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Could not save file.");
            }
        }

        // Create DataMessage
        String cleanContent = hasContent ? content.trim() : null;
        MessageInterface dataMessage = new DataMessage(cleanContent, mediaId, mimeType, senderId);

        // Create RawMessage
        RawMessage rawMessage = new RawMessageEntity();
        // Set Chat and Message
        rawMessage.setChatIds(Set.of(chatId));
        rawMessage.setMessage(dataMessage);

        // Save RawMessage
        rawMessage = rawMessageService.save(rawMessage);

        // Send notification to all participants except the sender
        Set<UUID> participants = chatService.findChatterIdsByChatId(chatId);
        for (UUID participantId : participants) {
            if (!participantId.equals(senderId)) {
                messagingTracker.trackMessage(participantId, rawMessage.getId());
            }
        }

        // Return success Response with RawMessage
        return ResponseEntity.ok(rawMessage);
    }

    /**
     * Endpoint for pulling unread messages
     * @param request HttpServletRequest object
     * @return ResponseEntity with a list of RawMessages
     */
    @GetMapping("/pull")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<RawMessage>> pullMessages(HttpServletRequest request) {
        UUID userId = getCurrentUserId(request);

        // Pull unread messages for the user
        Set<UUID> unreadMessageIds = messagingTracker.pullMessages(userId);

        // Check if there are any unread messages
        if (unreadMessageIds.isEmpty()) {
            return ResponseEntity.ok(List.of());
        }

        // Fetch the RawMessages and convert them to DataMessages
        List<RawMessage> messages = unreadMessageIds.stream()
                .map(rawMessageService::findById)
                .filter(Optional::isPresent)
                .map(Optional::get)
                .collect(Collectors.toList());

        // Return unread RawMessages for the user
        return ResponseEntity.ok(messages);
    }

    /**
     * Endpoint for getting all chats of the current user
     * @param request HttpServletRequest object
     * @return ResponseEntity with a list of Chats
     */
    @GetMapping("/chat")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.CHAT_USE)
    public ResponseEntity<List<Chat>> getUserChats(HttpServletRequest request) {
        // Get current user UUID
        UUID userId = getCurrentUserId(request);
        // Find all chats
        List<Chat> userChats = chatService.findByChatterIdNewestFirst(userId);
        return ResponseEntity.ok(userChats);
    }

    /**
     * Create or find a chat between two users
     * @param targetUserId Set of UUIDs of the users to chat with
     * @param request HttpServletRequest object
     * @return ResponseEntity with the UUID of the chat
     */
    @PostMapping("/chat/create")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.CHAT_USE)
    public ResponseEntity<?> createChat(@RequestParam("targetUserId") Set<UUID> targetUserId, HttpServletRequest request) {
        UUID currentUserId = getCurrentUserId(request);
        targetUserId.add(currentUserId);
        // More than two people: a group chat
        if (targetUserId.size() > 2) {
            org.fream.permission.CurrentUser.require(org.fream.permission.CorePermissions.CHAT_GROUP_CREATE, "Create group chats");
        }

        // Create or get the chat entity
        UUID chatId = chatService.getOrCreateChat(targetUserId);

        // Add current user to chat
        return ResponseEntity.ok(chatId);
    }

    /**
     * Endpoint for getting all messages of a chat
     * @param chatId UUID of the chat
     * @param request HttpServletRequest object
     * @return ResponseEntity with a list of RawMessages
     */
    @GetMapping("/chat/{chatId}/messages")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.CHAT_USE)
    public ResponseEntity<?> getChatMessages(@PathVariable UUID chatId, HttpServletRequest request) {
        UUID userId = getCurrentUserId(request);

        // Check if user is part of the chat
        if (!chatService.isUserInChat(chatId, userId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Access denied: You are not a member of this chat.");
        }

        // Fetch all messages for the chat
        List<RawMessage> messages = rawMessageService.findAllByChatId(chatId);

        // Return the messages
        return ResponseEntity.ok(messages);
    }

    /**
     * Endpoint for leaving a chat
     * @param chatId UUID of the chat
     * @param request HttpServletRequest object
     * @return ResponseEntity with the status of the operation
     */
    @DeleteMapping("/chat/{chatId}/leave")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> leaveChat(@PathVariable UUID chatId, HttpServletRequest request) {
        UUID currentUserId = getCurrentUserId(request);
        // Only members leave, otherwise anyone knowing the id could post "left" notices into the chat
        if (!chatService.isUserInChat(chatId, currentUserId)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Chat not found");
        }

        Set<UUID> remainingParticipants = chatService.findChatterIdsByChatId(chatId);
        remainingParticipants.remove(currentUserId);

        // leave chat
        chatService.leaveChat(chatId, currentUserId);

        // create notification for remaining participants
        if (remainingParticipants.size() > 1) {
            try {
                // Create leave notice message
                SystemMessage leaveNotice = new SystemMessage(SystemMessageType.USER_LEFT, currentUserId);
                RawMessage rawMessage = new RawMessageEntity();
                rawMessage.setChatIds(Set.of(chatId));
                rawMessage.setMessage(leaveNotice);
                rawMessage = rawMessageService.save(rawMessage);

                // track notification for remaining participants
                for (UUID participantId : remainingParticipants) {
                    messagingTracker.trackMessage(participantId, rawMessage.getId());
                }
            } catch (Exception e) {
                log.error("Failed to create leave notification message for chat {}", chatId, e);
            }
        }

        return ResponseEntity.ok(Map.of("message", "Left chat successfully."));
    }

    /**
     * Search GIFs from all active GIF providers
     * @param query Search Query
     * @return ResponseEntity with a list of {@link GifResultForm} objects
     */
    @GetMapping("/gifs/search")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.CHAT_GIFS)
    public ResponseEntity<?> searchGifs(@RequestParam(value = "q", required = false) String query) {
        // Get all active GIF providers
        List<AbstractGifApiProvider> activeProviders = apiProviderRegistry.getActiveGifProviders();

        // check if there are any active providers
        if (activeProviders.isEmpty()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", "NO_GIF_PROVIDERS", "message", "No GIF providers available."));
        }


        // Clean the search query
        boolean isSearch = query != null && !query.trim().isEmpty();
        String cleanQuery = isSearch ? query.trim() : "";

        // Search GIFs in all active providers concurrently
        List<CompletableFuture<List<GifResultForm>>> futures = activeProviders.stream()
                .map(provider -> CompletableFuture.supplyAsync(() -> {
                    try {
                        return isSearch
                                ? provider.searchGifs(cleanQuery, 15)
                                : provider.getTrendingGifs(15);
                    } catch (Exception e) {
                        log.warn("[GifSearch] Error while fetching from {}: {}", provider.getProviderName(),
                                e.getMessage());
                        return List.<GifResultForm>of();
                    }
                }))
                .toList();

        // Collect results from all providers
        List<List<GifResultForm>> resultsFromAllProviders = futures.stream()
                .map(CompletableFuture::join)
                .toList();

        // Combine results from all providers into a single list
        List<GifResultForm> combinedResults = new ArrayList<>();
        int maxItemsPerProvider = resultsFromAllProviders.stream().mapToInt(List::size).max().orElse(0);

        for (int i = 0; i < maxItemsPerProvider; i++) {
            for (List<GifResultForm> providerResults : resultsFromAllProviders) {
                if (i < providerResults.size()) {
                    combinedResults.add(providerResults.get(i));
                }
            }
        }

        // Return the combined results
        return ResponseEntity.ok(combinedResults);
    }
}