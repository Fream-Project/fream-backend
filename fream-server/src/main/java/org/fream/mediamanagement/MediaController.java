package org.fream.mediamanagement;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.social.messaging.ChatServiceInterface;
import org.fream.social.messaging.RawMessageServiceInterface;
import org.fream.social.messaging.StreamingResourceHttpRequestHandler;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.catalina.connector.ClientAbortException;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.resource.ResourceHttpRequestHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Controller for Media Management
 */
@RestController
@Slf4j
@RequestMapping("/api/media")
public class MediaController {

    private final org.fream.permission.PermissionService permissions;

    private final MediaServiceInterface mediaService;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final StreamingResourceHttpRequestHandler streamingResourceHttpRequestHandler;
    private final ChatServiceInterface chatService;
    private final RawMessageServiceInterface rawMessageService;

    /**
     * Chats a chat attachment was sent to, finding the message of an attachment scans the message table, a video
     * is streamed with many range requests, each of them checked here, the assignment never changes
     */
    private final Map<UUID, Set<UUID>> attachmentChats = new java.util.concurrent.ConcurrentHashMap<>();

    public MediaController(MediaServiceInterface mediaService,
                           JwtAuthenticationFilter jwtAuthenticationFilter,
                           StreamingResourceHttpRequestHandler streamingResourceHttpRequestHandler,
                           ChatServiceInterface chatService,
                           RawMessageServiceInterface rawMessageService,
            org.fream.permission.PermissionService permissions) {
        this.permissions = permissions;
        this.mediaService = mediaService;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.streamingResourceHttpRequestHandler = streamingResourceHttpRequestHandler;
        this.chatService = chatService;
        this.rawMessageService = rawMessageService;
    }

    /**
     * Client aborted a video stream, nothing to do
     */
    @ExceptionHandler({ClientAbortException.class, AsyncRequestNotUsableException.class})
    public void handleClientAbort() {
        log.debug("Video-Stream canceled by client.");
    }

    /**
     * Streams a media file to the client, Content-Disposition with the original file name
     * @param mediaId: UUID of the media to be streamed
     * @param request: HttpServletRequest Object
     * @param response: HttpServletResponse Object
     * @throws IOException if something went wrong
     */
    @GetMapping("/{mediaId}")
    @PreAuthorize("isAuthenticated()")
    public void streamMedia(@PathVariable UUID mediaId,
                            HttpServletRequest request,
                            HttpServletResponse response) throws IOException {
        try {
            Optional<? extends Media> mediaOpt = mediaService.findById(mediaId);
            if (mediaOpt.isEmpty()) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "Media not found.");
                return;
            }

            Media media = mediaOpt.get();
            UUID currentUserId = jwtAuthenticationFilter.getCurrentUserUUID(request);

            if (isAccessDenied(media, currentUserId)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied to this media.");
                return;
            }
            if ("RUNTIME".equals(media.getCategory().name())
                    && !permissions.has(currentUserId, org.fream.permission.CorePermissions.RUNTIME_DOWNLOAD)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setContentType("application/json");
                response.getWriter().write("{\"error\":\"PERMISSION_DENIED\",\"permission\":\"runtime.download\","
                        + "\"message\":\"You are missing the permission: Download runtimes\"}");
                return;
            }

            Path filePath = mediaService.getPhysicalPath(media);
            if (!Files.exists(filePath)) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "Physical file not found on disk.");
                return;
            }

            Resource resource = new FileSystemResource(filePath);
            request.setAttribute(ResourceHttpRequestHandler.class.getName() + ".RESOURCE", resource);
            // stored as <id>.<ext>, a saved download gets the name of the upload again
            if (media.getOriginalFilename() != null && !media.getOriginalFilename().isBlank()) {
                response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(media.getOriginalFilename(), StandardCharsets.UTF_8).build().toString());
            }

            streamingResourceHttpRequestHandler.handleRequest(request, response);

        } catch (ClientAbortException | AsyncRequestNotUsableException e) {
            log.debug("Video stream canceled by client for media ID: {}", mediaId);
        } catch (Exception e) {
            log.error("Could not stream media with ID: {}", mediaId, e);
            if (!response.isCommitted()) {
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Error reading media stream.");
            }
        }
    }

    /**
     * Get Info of a Media File
     * @param mediaId UUID of the Media File
     * @param request HttpServletRequest Object
     * @return ResponseEntity with the media info:
     * ID, Filename, MIME Type, Size Bytes, Category, Media Type, Upload Date
     */
    @GetMapping("/{mediaId}/info")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getMediaInfo(@PathVariable UUID mediaId, HttpServletRequest request) {
        Optional<? extends Media> mediaOpt = mediaService.findById(mediaId);
        if (mediaOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Media not found.");
        }

        Media media = mediaOpt.get();
        UUID currentUserId = jwtAuthenticationFilter.getCurrentUserUUID(request);

        if (isAccessDenied(media, currentUserId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Access denied.");
        }

        return ResponseEntity.ok(Map.of(
                "id", media.getId(),
                "originalFilename", media.getOriginalFilename(),
                "mimeType", media.getMimeType() != null ? media.getMimeType() : "",
                "sizeBytes", media.getSizeBytes(),
                "category", media.getCategory(),
                "mediaType", media.getMediaType(),
                "uploadDateTime", media.getUploadDateTime()
        ));
    }

    /**
     * Upload a Media File
     * @param file MultipartFile Object containing the file
     * @param category Category of the Media File
     * @param request HttpServletRequest Object
     * @return ResponseEntity with the upload state
     */
    @PostMapping("/upload")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> uploadMedia(@RequestParam("file") MultipartFile file,
                                         @RequestParam("category") MediaCategory category,
                                         HttpServletRequest request) {
        try {
            if (category == MediaCategory.PROFILE_PICTURE || category == MediaCategory.PROFILE_FRAME
                    || category == MediaCategory.PROFILE_BACKGROUND || category == MediaCategory.PROFILE_CARD_BACKGROUND) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body("Profile media must be uploaded via /api/user/profile-media/{slot}");
            }

            UUID currentUserId = jwtAuthenticationFilter.getCurrentUserUUID(request);
            Media savedMedia = mediaService.uploadMedia(MultipartFileUpload.of(file), category, currentUserId);

            return ResponseEntity.ok(Map.of(
                    "mediaId", savedMedia.getId(),
                    "originalFilename", savedMedia.getOriginalFilename(),
                    "category", savedMedia.getCategory()
            ));
        } catch (Exception e) {
            log.error("Error uploading media file", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Upload failed: " + e.getMessage());
        }
    }

    /**
     * Helper Method: Checks if the current user has access to the given media
     * @param media Media Object of the media to be checked
     * @param currentUserId User UUID of the current user
     * @return Boolean: true if access is granted, false if access is denied
     */
    private boolean isAccessDenied(Media media, UUID currentUserId) {
        if (media == null) return true;

        return switch (media.getCategory().name()) {
            case "PROFILE_PICTURE", "PROFILE_FRAME", "PROFILE_BACKGROUND", "PROFILE_CARD_BACKGROUND", "GAME_COVER", "GAME_LOGO", "GAME_BANNER", "GAME_SCREENSHOT", "GAME_TRAILER", "COMMENT_ATTACHMENT", "RUNTIME", "OTHER" -> false;

            case "SAVE_GAME" -> currentUserId == null || !currentUserId.equals(media.getOwnerId());

            case "CHAT_ATTACHMENT" -> {
                if (currentUserId == null) yield true;
                if (currentUserId.equals(media.getOwnerId())) yield false;

                Set<UUID> chatIds = attachmentChats.computeIfAbsent(media.getId(), id ->
                        rawMessageService.findByMediaId(id)
                                .map(rawMessage -> Set.copyOf(rawMessage.getChatIds()))
                                .orElse(Set.of()));
                yield chatIds.stream().noneMatch(chatId -> chatService.isUserInChat(chatId, currentUserId));
            }

            // Media of plugins: with an owner only for the owner, without owner, the plugin's own pictures etc
            // for every logged-in user, anything else unknown: denied
            default -> !media.getCategory().pluginId().isPresent()
                    || currentUserId == null
                    || (media.getOwnerId() != null && !media.getOwnerId().equals(currentUserId));
        };
    }
}