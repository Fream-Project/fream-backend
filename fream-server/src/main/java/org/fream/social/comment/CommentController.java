package org.fream.social.comment;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.mediamanagement.MultipartFileUpload;
import org.fream.social.messaging.MessagingTrackerInterface;
import org.fream.social.messaging.RawMessage;
import org.fream.social.messaging.RawMessageEntity;
import org.fream.social.messaging.RawMessageServiceInterface;
import org.fream.social.messaging.datamessage.DataMessage;
import org.fream.social.messaging.systemmessage.SystemMessage;
import org.fream.social.messaging.types.SystemMessageType;
import org.fream.user.User;
import org.fream.user.UserServiceInterface;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

/**
 * Rest Controller for Comment Management
 */
@RestController
@Slf4j
@RequestMapping("/api/comment")
public class CommentController {

    private final org.fream.permission.PermissionService permissions;

    private final CommentServiceInterface commentService;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final UserServiceInterface userService;
    private final RawMessageServiceInterface rawMessageService;
    private final MessagingTrackerInterface messagingTracker;

    public CommentController(CommentServiceInterface commentService,
                             JwtAuthenticationFilter jwtAuthenticationFilter,
                             UserServiceInterface userService,
                             RawMessageServiceInterface rawMessageService,
                             MessagingTrackerInterface messagingTracker,
            org.fream.permission.PermissionService permissions) {
        this.permissions = permissions;
        this.commentService = commentService;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.userService = userService;
        this.rawMessageService = rawMessageService;
        this.messagingTracker = messagingTracker;
    }

    /**
     * Post a Text Comment to a Commentable Object
     * @param request HttpServletRequest Object
     * @param commentForm CommentForm containing the commentableObjectUUID and commentText
     * @return ResponseEntity with the status of the comment creation
     */
    @PostMapping("/write")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.COMMENT_WRITE)
    public ResponseEntity<?> writeTextComment(HttpServletRequest request, @RequestBody CommentForm commentForm) {

        // Get writer UUID
        UUID writerUuid = jwtAuthenticationFilter.getCurrentUserUUID(request);

        // Find Commentable Object
        Optional<CommentableObject> commentableObjectOpt = commentService
                .findCommentableObjectById(commentForm.commentableObjectUUID());

        if (commentableObjectOpt.isPresent() && visible(writerUuid, commentableObjectOpt.get())) {
            CommentableObject target = commentableObjectOpt.get();
            // Create Text Comment
            Comment comment = commentService.createTextComment(
                    writerUuid,
                    target.getCommentableType(),
                    target.getId(),
                    commentForm.commentText()
            );

            // Create System Message, Notification
            createCommentReceivedSystemMessage(writerUuid, target.getId());
            // Return ResponseEntity ok after creation
            return ResponseEntity.ok(comment);
        }

        return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Commentable Object not found!");
    }

    /**
     * Post a Media Comment to a Commentable Object
     * @param request HttpServletRequest Object
     * @param targetUuid UUID of the Commentable Object
     * @param commentText Text of the Comment
     * @param file File to be uploaded
     * @return ResponseEntity with the status of the comment creation
     */
    @PostMapping(value = "/write-media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission({org.fream.permission.CorePermissions.COMMENT_WRITE, org.fream.permission.CorePermissions.COMMENT_MEDIA})
    public ResponseEntity<?> writeMediaComment(
            HttpServletRequest request,
            @RequestParam("commentableObjectUUID") UUID targetUuid,
            @RequestParam(value = "commentText", required = false) String commentText,
            @RequestParam("file") MultipartFile file) {

        // Get writer UUID
        UUID writerUuid = jwtAuthenticationFilter.getCurrentUserUUID(request);

        // Find Commentable Object
        Optional<CommentableObject> commentableObjectOpt = commentService.findCommentableObjectById(targetUuid);

        if (commentableObjectOpt.isPresent() && visible(writerUuid, commentableObjectOpt.get())) {
            CommentableObject target = commentableObjectOpt.get();
            long maxBytes = permissions.limitBytes(writerUuid, org.fream.permission.CorePermissions.LIMIT_COMMENT_ATTACHMENT_MB);
            if (file.getSize() > maxBytes) {
                return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).body(Map.of("error", "FILE_TOO_LARGE",
                        "message", "The file exceeds your limit of " + (maxBytes / (1024 * 1024)) + " MB"));
            }
            // Create Media Comment
            Comment comment = commentService.createMediaComment(
                    writerUuid,
                    target.getCommentableType(),
                    target.getId(),
                    commentText,
                    MultipartFileUpload.of(file)
            );

            // Create System Message, Notification
            createCommentReceivedSystemMessage(writerUuid, target.getId());
            return ResponseEntity.ok(comment);
        }

        return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Commentable Object not found!");
    }

    /**
     * Delete a Comment
     * @param request HttpServletRequest Object
     * @param commentUUID UUID of the Comment to be deleted
     * @return ResponseEntity with the status of the deletion
     */
    @DeleteMapping("/delete")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    public ResponseEntity<?> deleteComment(HttpServletRequest request, @RequestParam UUID commentUUID) {
        // Get Comment
        Optional<Comment> commentOpt = commentService.findById(commentUUID);

        if (commentOpt.isEmpty()) {
            // Comment not found
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Comment not found");
        }

        Comment comment = commentOpt.get();
        UUID requesterUuid = jwtAuthenticationFilter.getCurrentUserUUID(request);
        Optional<? extends User> userOpt = userService.findById(requesterUuid);

        if (userOpt.isEmpty()) {
            // Authentication failed
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Authentication Error");
        }

        // Is User who wants to delete Admin?
        boolean isAdmin = org.fream.permission.CurrentUser.has(org.fream.permission.CorePermissions.MODERATION_COMMENTS_DELETE);
        // Is User who wants to delete Writer?
        boolean isWriter = comment.getWritersUUID().equals(requesterUuid);
        // Is User who wants to comment Object?
        boolean isUserCommentedObject = comment.getCommentedObjectUUID().equals(requesterUuid);

        if (isAdmin || isWriter || isUserCommentedObject) {
            // Delete Comment
            commentService.delete(comment);
            return ResponseEntity.ok(Map.of("message", "Comment deleted"));
        }

        // User is not allowed to delete this Comment
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Not your Comment!");
    }

    /**
     * Get all Comments for a Commentable Object
     * @param request HttpServletRequest Object
     * @param commentableObjectUUID UUID of the Commentable Object
     * @return ResponseEntity with a List of CommentResponseDto Objects
     */
    @GetMapping("/get")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.COMMENT_READ)
    public ResponseEntity<?> getCommentsForObject(HttpServletRequest request, @RequestParam UUID commentableObjectUUID) {
        // Comments of a game the user may not see: as if there were none
        Optional<CommentableObject> object = commentService.findCommentableObjectById(commentableObjectUUID);
        if (object.isPresent() && !visible(jwtAuthenticationFilter.getCurrentUserUUID(request), object.get())) {
            return ResponseEntity.ok(List.of());
        }
        // Get all Comments for Commentable Object
        List<Comment> commentList = commentService.findAllByCommentedObjectUUID(commentableObjectUUID);

        // Get UUID of the requesting User
        UUID requesterUUID = jwtAuthenticationFilter.getCurrentUserUUID(request);
        // Is requesting User Admin?
        boolean isAdmin = org.fream.permission.CurrentUser.has(org.fream.permission.CorePermissions.MODERATION_COMMENTS_DELETE);

        // List of the Comments to be returned as Response
        List<CommentResponseDto> response = new ArrayList<>();

        for (Comment comment : commentList) {
            // Check if User is allowed to delete this Comment
            boolean deleteAble = comment.getWritersUUID().equals(requesterUUID)
                    || commentableObjectUUID.equals(requesterUUID)
                    || isAdmin;

            // Get MimeType of the Message
            // NUll if its just a text message
            String mimeType = null;
            if (comment.getMessage() instanceof DataMessage dataMessage) {
                mimeType = dataMessage.getMimeType();
            }

            // Add Comment to Response
            response.add(new CommentResponseDto(
                    comment.getId(),
                    comment.getWritersUUID(),
                    deleteAble,
                    comment.getMessage(),
                    comment.getCreatedAt(),
                    mimeType
            ));
        }

        // Return ResponseEntity with the List of Comments
        return ResponseEntity.ok(response);
    }

    /**
     * Helper Method: Create a System Message for a Comment Received Notification
     * @param senderUUID UUID of the User who sent the Comment
     * @param receiverUUID UUID of the User who received the Comment
     */
    private void createCommentReceivedSystemMessage(UUID senderUUID, UUID receiverUUID) {
        if (userService.existsById(receiverUUID)) {
            RawMessage systemMessage = new RawMessageEntity();
            systemMessage.setChatIds(null);
            systemMessage.setMessage(new SystemMessage(SystemMessageType.COMMENT_RECEIVED, senderUUID));
            systemMessage = rawMessageService.save(systemMessage);

            messagingTracker.trackMessage(receiverUUID, systemMessage.getId());
        }
    }

    /**
     * Games hidden from the user, library / tag denied cannot be commented or read
     */
    private boolean visible(UUID userId, CommentableObject object) {
        return !(object instanceof org.fream.gamemanagement.database.game.Game game) || permissions.visible(userId, game);
    }
}
