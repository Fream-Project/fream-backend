package org.fream.gamemanagement;

import org.fream.gamemanagement.database.game.GameEntity;
import org.fream.gamemanagement.database.game.GameRepository;
import org.fream.gamemanagement.database.tag.TagEntity;
import org.fream.gamemanagement.database.tag.TagRepository;
import org.fream.permission.CorePermissions;
import org.fream.permission.PermissionService;
import org.fream.permission.RoleService;
import org.fream.plugin.RequiresPermission;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * Admin tags for games, e.g. FSK 16 or FSK 18
 * Roles or users can be denied a tag with right content.tag.&lt;id&gt;, games with it are hidden from them
 */
@RestController
public class TagController {

    /**
     * Body of a tag
     * @param name: String unique name, 1 to 40 characters
     * @param description: String optional text
     */
    public record TagForm(String name, String description) {
    }

    private final TagRepository tags;
    private final GameRepository games;
    private final RoleService roleService;
    private final PermissionService permissions;

    public TagController(TagRepository tags, GameRepository games, RoleService roleService, PermissionService permissions) {
        this.tags = tags;
        this.games = games;
        this.roleService = roleService;
        this.permissions = permissions;
    }

    /**
     * All tags
     * @return List sorted by name
     */
    @GetMapping("/api/gm/tags")
    @PreAuthorize("isAuthenticated()")
    public List<Map<String, Object>> all() {
        return tags.findAll().stream().sorted(Comparator.comparing(TagEntity::getName, String.CASE_INSENSITIVE_ORDER))
                .map(TagController::view).toList();
    }

    /**
     * Creates a tag
     * @param form: TagForm
     * @return ResponseEntity tag, 400 for invalid name
     */
    @PostMapping("/api/admin/tags")
    @RequiresPermission(CorePermissions.ADMIN_GAMES)
    public ResponseEntity<?> create(@RequestBody TagForm form) {
        String name = validName(form, null);
        if (name == null) return invalidName();
        TagEntity tag = new TagEntity();
        tag.setName(name);
        tag.setDescription(form.description());
        tag = tags.save(tag);
        permissions.invalidateAll();
        return ResponseEntity.ok(view(tag));
    }

    /**
     * Changes a tag
     * @param id: UUID of the tag
     * @param form: TagForm
     * @return ResponseEntity tag, 400 or 404
     */
    @PutMapping("/api/admin/tags/{id}")
    @RequiresPermission(CorePermissions.ADMIN_GAMES)
    public ResponseEntity<?> update(@PathVariable UUID id, @RequestBody TagForm form) {
        TagEntity tag = tags.findById(id).orElse(null);
        if (tag == null) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "UNKNOWN_TAG"));
        String name = validName(form, id);
        if (name == null) return invalidName();
        tag.setName(name);
        if (form.description() != null) tag.setDescription(form.description());
        permissions.invalidateAll();
        return ResponseEntity.ok(view(tags.save(tag)));
    }

    /**
     * Deletes the tag: off every game, and out of every role and user
     */
    @DeleteMapping("/api/admin/tags/{id}")
    @RequiresPermission(CorePermissions.ADMIN_GAMES)
    @Transactional
    public ResponseEntity<?> delete(@PathVariable UUID id) {
        if (!tags.existsById(id)) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "UNKNOWN_TAG"));
        for (GameEntity game : games.findAll()) {
            if (game.getTagIds().remove(id)) games.save(game);
        }
        roleService.forgetPermission(CorePermissions.CONTENT_TAG_PREFIX + id);
        tags.deleteById(id);
        permissions.invalidateAll();
        return ResponseEntity.ok(Map.of("deleted", id));
    }

    /**
     * Replaces the tags of a game
     */
    @PutMapping("/api/admin/games/{gameId}/tags")
    @RequiresPermission(CorePermissions.ADMIN_GAMES)
    @Transactional
    public ResponseEntity<?> setGameTags(@PathVariable UUID gameId, @RequestBody Set<UUID> tagIds) {
        GameEntity game = games.findById(gameId).orElse(null);
        if (game == null) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "UNKNOWN_GAME"));
        Set<UUID> wanted = new HashSet<>(tagIds == null ? Set.of() : tagIds);
        wanted.remove(null);
        for (UUID tagId : wanted) {
            if (!tags.existsById(tagId)) {
                return ResponseEntity.badRequest().body(Map.of("error", "UNKNOWN_TAG", "message", "Unknown tag " + tagId));
            }
        }
        game.getTagIds().clear();
        game.getTagIds().addAll(wanted);
        games.save(game);
        return ResponseEntity.ok(Map.of("gameId", gameId, "tagIds", wanted));
    }

    /**
     * Helper Method: Trimmed unique name
     * @param form: TagForm
     * @param self: UUID of the tag itself, null for new
     * @return String name, null if invalid or taken
     */
    private String validName(TagForm form, UUID self) {
        String name = form == null || form.name() == null ? "" : form.name().trim();
        if (name.isEmpty() || name.length() > 40) return null;
        if (tags.findByNameIgnoreCase(name).filter(t -> !t.getId().equals(self)).isPresent()) return null;
        return name;
    }

    /**
     * Helper Method: Answer for an invalid name
     * @return ResponseEntity 400
     */
    private static ResponseEntity<?> invalidName() {
        return ResponseEntity.badRequest().body(Map.of("error", "INVALID_NAME",
                "message", "A tag needs a unique name with 1 to 40 characters"));
    }

    /**
     * Helper Method: Tag as JSON map
     * @param t: TagEntity
     * @return Map id, name and description
     */
    private static Map<String, Object> view(TagEntity t) {
        return Map.of("id", t.getId(), "name", t.getName(), "description", t.getDescription() == null ? "" : t.getDescription());
    }
}
