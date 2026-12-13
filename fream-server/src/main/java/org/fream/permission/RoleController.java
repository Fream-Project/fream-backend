package org.fream.permission;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.plugin.LimitDefinition;
import org.fream.plugin.PermissionDefinition;
import org.fream.plugin.RequiresPermission;
import org.fream.user.UserEntity;
import org.fream.user.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * Roles, the rights of users, and what the logged-in user may do
 */
@RestController
public class RoleController {

    private final RoleService roleService;
    private final PermissionService permissions;
    private final UserRepository users;
    private final JwtAuthenticationFilter auth;

    public RoleController(RoleService roleService, PermissionService permissions, UserRepository users,
                          JwtAuthenticationFilter auth) {
        this.roleService = roleService;
        this.permissions = permissions;
        this.users = users;
        this.auth = auth;
    }

    /**
     * Invalid input as 400
     * @param e: IllegalArgumentException thrown
     * @return ResponseEntity 400 with message
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<?> invalid(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", "INVALID", "message", e.getMessage()));
    }

    /**
     * What the logged-in user may do, clients hide what he may not
     */
    @GetMapping("/api/user/permissions")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> mine(HttpServletRequest request) {
        PermissionService.Effective e = permissions.effective(auth.getCurrentUserUUID(request));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("admin", e.admin());
        m.put("permissions", e.admin()
                ? permissions.definitions().stream().map(PermissionDefinition::key).sorted().toList()
                : e.allowed().stream().sorted().toList());
        Map<String, Long> limits = new LinkedHashMap<>();
        permissions.limitDefinitions().forEach(l -> limits.put(l.key(), e.limit(l.key())));
        m.put("limits", limits);
        return m;
    }

    /**
     * Every right and limit, core, plugins, libraries, tags for the admin UI
     */
    @GetMapping("/api/admin/permissions")
    @RequiresPermission(CorePermissions.ADMIN_PANEL)
    public Map<String, Object> definitions() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (PermissionDefinition d : permissions.definitions()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", d.key());
            m.put("name", d.name());
            m.put("description", d.description() == null ? "" : d.description());
            m.put("grantedByDefault", d.grantedByDefault());
            m.put("group", group(d.key()));
            list.add(m);
        }
        List<Map<String, Object>> limits = new ArrayList<>();
        for (LimitDefinition l : permissions.limitDefinitions()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", l.key());
            m.put("name", l.name());
            m.put("description", l.description() == null ? "" : l.description());
            m.put("defaultValue", l.defaultValue());
            m.put("unit", l.unit() == null ? "" : l.unit());
            m.put("group", group(l.key()));
            limits.add(m);
        }
        return Map.of("permissions", list, "limits", limits);
    }

    /**
     * "account", "admin", "plugin:<id>", "content.library", "content.tag".
     */
    static String group(String key) {
        if (key.startsWith(CorePermissions.CONTENT_LIBRARY_PREFIX)) return "content.library";
        if (key.startsWith(CorePermissions.CONTENT_TAG_PREFIX)) return "content.tag";
        if (key.startsWith("plugin.")) {
            String rest = key.substring("plugin.".length());
            return "plugin:" + (rest.contains(".") ? rest.substring(0, rest.indexOf('.')) : rest);
        }
        return key.contains(".") ? key.substring(0, key.indexOf('.')) : key;
    }

    /**
     * All roles, editable marked for the actor
     * @param request: HttpServletRequest of the admin
     * @return List of roles
     */
    @GetMapping("/api/admin/roles")
    @RequiresPermission(CorePermissions.ADMIN_PANEL)
    public List<Map<String, Object>> roles(HttpServletRequest request) {
        PermissionService.Effective actor = permissions.effective(auth.getCurrentUserUUID(request));
        return roleService.findAll().stream().map(r -> view(r, actor)).toList();
    }

    /**
     * Creates a role
     * @param form: RoleForm
     * @param request: HttpServletRequest of the admin
     * @return Map role
     */
    @PostMapping("/api/admin/roles")
    @RequiresPermission(CorePermissions.ADMIN_ROLES)
    public Map<String, Object> create(@RequestBody RoleService.RoleForm form, HttpServletRequest request) {
        UUID actor = auth.getCurrentUserUUID(request);
        return view(roleService.create(actor, form), permissions.effective(actor));
    }

    /**
     * Changes a role
     * @param id: UUID of the role
     * @param form: RoleForm
     * @param request: HttpServletRequest of the admin
     * @return Map role
     */
    @PutMapping("/api/admin/roles/{id}")
    @RequiresPermission(CorePermissions.ADMIN_ROLES)
    public Map<String, Object> update(@PathVariable UUID id, @RequestBody RoleService.RoleForm form, HttpServletRequest request) {
        UUID actor = auth.getCurrentUserUUID(request);
        return view(roleService.update(actor, id, form), permissions.effective(actor));
    }

    /**
     * Deletes a role
     * @param id: UUID of the role
     * @param request: HttpServletRequest of the admin
     * @return ResponseEntity deleted id
     */
    @DeleteMapping("/api/admin/roles/{id}")
    @RequiresPermission(CorePermissions.ADMIN_ROLES)
    public ResponseEntity<?> delete(@PathVariable UUID id, HttpServletRequest request) {
        roleService.delete(auth.getCurrentUserUUID(request), id);
        return ResponseEntity.ok(Map.of("deleted", id));
    }

    /**
     * Moves a role one step up or down in priority
     * @param id: UUID of the role
     * @param up: boolean direction
     * @param request: HttpServletRequest of the admin
     * @return List of roles in new order
     */
    @PostMapping("/api/admin/roles/{id}/move")
    @RequiresPermission(CorePermissions.ADMIN_ROLES)
    public List<Map<String, Object>> move(@PathVariable UUID id, @RequestParam boolean up, HttpServletRequest request) {
        UUID actor = auth.getCurrentUserUUID(request);
        PermissionService.Effective effective = permissions.effective(actor);
        return roleService.move(actor, id, up).stream().map(r -> view(r, effective)).toList();
    }

    /**
     * Helper Method: Role as JSON map
     * @param r: RoleEntity
     * @param actor: Effective rights of the admin
     * @return Map with editable flag
     */
    private static Map<String, Object> view(RoleEntity r, PermissionService.Effective actor) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("name", r.getName());
        m.put("description", r.getDescription() == null ? "" : r.getDescription());
        m.put("priority", r.getPriority());
        m.put("adminRole", r.isAdminRole());
        m.put("followsDefaults", r.isFollowsDefaults());
        m.put("assignToNewUsers", r.isAssignToNewUsers());
        m.put("grants", r.getGrants());
        m.put("limits", r.getLimits());
        // Changeable by the viewer, admin: all but the admin role, others: below their highest role
        m.put("editable", !r.isAdminRole() && (actor.admin() || r.getPriority() < actor.topPriority()));
        m.put("assignable", actor.admin() || (!r.isAdminRole() && r.getPriority() < actor.topPriority()));
        return m;
    }


    /**
     * Roles, personal adjustments and effective rights of a user
     * @param id: UUID of the user
     * @param request: HttpServletRequest of the admin
     * @return ResponseEntity rights, 404 unknown user
     */
    @GetMapping("/api/admin/users/{id}/rights")
    @RequiresPermission(CorePermissions.ADMIN_USERS_VIEW)
    public ResponseEntity<?> userRights(@PathVariable UUID id, HttpServletRequest request) {
        UserEntity user = users.findById(id).orElse(null);
        if (user == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "UNKNOWN_USER"));
        }
        PermissionService.Effective actor = permissions.effective(auth.getCurrentUserUUID(request));
        PermissionService.Effective target = permissions.effective(id);
        Map<UUID, RoleEntity> roleById = new LinkedHashMap<>();
        roleService.findAll().forEach(r -> roleById.put(r.getId(), r));
        List<Map<String, Object>> assignments = new ArrayList<>();
        for (RoleAssignment a : user.getRoleAssignments()) {
            RoleEntity role = roleById.get(a.roleId());
            if (role != null) {
                assignments.add(Map.of("roleId", a.roleId(), "name", role.getName(), "source", a.source(),
                        "priority", role.getPriority()));
            }
        }
        assignments.sort((x, y) -> Integer.compare((int) y.get("priority"), (int) x.get("priority")));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("userId", id);
        m.put("username", user.getUsername());
        m.put("ssoAccount", user.isSsoAccount());
        m.put("admin", target.admin());
        m.put("locked", target.locked());
        m.put("roles", assignments);
        m.put("personalGrants", user.getPersonalGrants());
        m.put("personalLimits", user.getPersonalLimits());
        m.put("effective", permissions.explain(id));
        Map<String, Long> limits = new LinkedHashMap<>();
        permissions.limitDefinitions().forEach(l -> limits.put(l.key(), target.limit(l.key())));
        m.put("limits", limits);
        boolean manageable = actor.admin() || (!target.admin() && target.topPriority() < actor.topPriority());
        m.put("manageable", manageable);
        return ResponseEntity.ok(m);
    }

    /**
     * Body of role assignment
     * @param roleIds: Set of manual roles
     */
    public record RolesForm(Set<UUID> roleIds) {
    }

    /**
     * Body of personal adjustments
     * @param grants: Map right to ALLOW or DENY
     * @param limits: Map limit to value
     */
    public record PersonalForm(Map<String, Grant> grants, Map<String, Long> limits) {
    }

    /**
     * Sets the manual roles of a user
     * @param id: UUID of the user
     * @param form: RolesForm
     * @param request: HttpServletRequest of the admin
     * @return ResponseEntity rights of the user
     */
    @PutMapping("/api/admin/users/{id}/roles")
    @RequiresPermission(CorePermissions.ADMIN_ROLES)
    public ResponseEntity<?> setRoles(@PathVariable UUID id, @RequestBody RolesForm form, HttpServletRequest request) {
        roleService.setUserRoles(auth.getCurrentUserUUID(request), id, form.roleIds());
        return userRights(id, request);
    }

    /**
     * Sets personal adjustments of a user
     * @param id: UUID of the user
     * @param form: PersonalForm
     * @param request: HttpServletRequest of the admin
     * @return ResponseEntity rights of the user
     */
    @PutMapping("/api/admin/users/{id}/personal")
    @RequiresPermission(CorePermissions.ADMIN_ROLES)
    public ResponseEntity<?> setPersonal(@PathVariable UUID id, @RequestBody PersonalForm form, HttpServletRequest request) {
        roleService.setPersonal(auth.getCurrentUserUUID(request), id, form.grants(), form.limits());
        return userRights(id, request);
    }

    /**
     * Lock / unlock, moderators with moderation.users.lock, or role managers
     */
    @PostMapping("/api/admin/users/{id}/lock")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> lock(@PathVariable UUID id, @RequestParam boolean value, HttpServletRequest request) {
        UserEntity user = roleService.setLocked(auth.getCurrentUserUUID(request), id, value);
        return ResponseEntity.ok(Map.of("userId", user.getId(), "locked", value));
    }
}
