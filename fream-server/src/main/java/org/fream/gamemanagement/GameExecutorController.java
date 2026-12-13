package org.fream.gamemanagement;

import org.fream.gamemanagement.database.platform.PlatformServiceInterface;
import org.fream.features.savegamesynchro.entry.SaveConfigException;
import org.fream.features.savegamesynchro.entry.SaveConfigValidator;
import org.fream.features.savegamesynchro.entry.SaveEntriesMode;
import org.fream.gamemanagement.database.executor.GameExecutor;
import org.fream.gamemanagement.database.executor.GameExecutorServiceInterface;
import org.fream.gamemanagement.database.executor.Operator;
import org.fream.gamemanagement.database.game.GameServiceInterface;
import org.fream.gamemanagement.database.runtime.GameRuntime;
import org.fream.gamemanagement.database.runtime.GameRuntimeServiceInterface;
import org.fream.gamemanagement.database.runtime.execution.ExecutionPlanForm;
import org.fream.gamemanagement.dto.ExecutorForm;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * REST Controller for managing game executors, launch strategies, execution plans, and game assignments
 */
@RestController
@RequestMapping("/api/gm")
@RequiredArgsConstructor
public class GameExecutorController {

    private final GameExecutorServiceInterface gameExecutorService;
    private final GameServiceInterface gameService;
    private final GameRuntimeServiceInterface gameRuntimeService;
    private final GameAdminServiceInterface gameAdminService;
    private final PlatformServiceInterface platformService;

    @GetMapping("/executor")
    @PreAuthorize("isAuthenticated()")
    @Transactional(readOnly = true)
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_EXECUTORS)
    public ResponseEntity<?> getAllGameExecutors() {
        return ResponseEntity.ok(gameAdminService.buildAllExecutorsMap());
    }

    /**
     * One executor
     * @param id: UUID of the executor
     * @return ResponseEntity executor data or 404
     */
    @GetMapping("/executor/{id}")
    @PreAuthorize("isAuthenticated()")
    @Transactional(readOnly = true)
    public ResponseEntity<?> getExecutorById(@PathVariable UUID id) {
        return gameExecutorService.findById(id)
                .map(gameAdminService::mapExecutorData)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /**
     * Creates an executor with operator and plan
     * @param executorForm: ExecutorForm from the admin UI
     * @return ResponseEntity executor data, 400 on invalid plan
     */
    @PostMapping("/executor/add")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_EXECUTORS)
    public ResponseEntity<?> createExecutor(@RequestBody ExecutorForm executorForm) {
        populateRuntimeNames(executorForm);
        Operator operator = executorForm.buildOperator(firstRuntimeCategory(executorForm));
        ExecutionPlanForm plan = executorForm.getExecutionPlan() != null
                ? executorForm.getExecutionPlan()
                : buildDefaultExecutionPlan();

        try {
            validatePlan(plan);
        } catch (SaveConfigException e) {
            return ResponseEntity.badRequest().body(e.toBody());
        }
        Set<UUID> platforms;
        try {
            platforms = knownPlatforms(executorForm.getPlatformIds());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "UNKNOWN_PLATFORM"));
        }
        GameExecutor created = gameExecutorService.createExecutor(executorForm.getName(), operator, plan);
        if (!platforms.isEmpty()) {
            created = gameExecutorService.setPlatformIds(created.getId(), platforms);
        }
        return ResponseEntity.ok(gameAdminService.mapExecutorData(created));
    }

    /**
     * Updates an executor
     * @param id: UUID of the executor
     * @param executorForm: ExecutorForm from the admin UI
     * @return ResponseEntity executor data, 400 on invalid plan
     */
    @PutMapping("/executor/{id}")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_EXECUTORS)
    public ResponseEntity<?> updateExecutor(@PathVariable UUID id, @RequestBody ExecutorForm executorForm) {
        try {
            GameExecutor existing = gameExecutorService.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Game Executor not found for ID: " + id));

            populateRuntimeNames(executorForm);
            Operator operator = executorForm.buildOperator(firstRuntimeCategory(executorForm));
            ExecutionPlanForm plan = executorForm.getExecutionPlan() != null
                    ? executorForm.getExecutionPlan()
                    : existing.getExecutionPlan();

            validatePlan(plan);
            Set<UUID> platforms;
            try {
                platforms = knownPlatforms(executorForm.getPlatformIds());
            } catch (IllegalArgumentException e) {
                return ResponseEntity.badRequest().body(Map.of("error", "UNKNOWN_PLATFORM"));
            }
            gameExecutorService.updateExecutor(id, executorForm.getName(), operator, plan);
            GameExecutor updated = gameExecutorService.setPlatformIds(id, platforms);
            return ResponseEntity.ok(gameAdminService.mapExecutorData(updated));
        } catch (SaveConfigException e) {
            return ResponseEntity.badRequest().body(e.toBody());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(404).body(e.getMessage());
        }
    }

    /**
     * Updates only the plan of an executor
     * @param id: UUID of the executor
     * @param plan: ExecutionPlanForm new plan
     * @return ResponseEntity executor data, 400 on invalid plan
     */
    @PutMapping("/executor/{id}/execution-plan")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_EXECUTORS)
    public ResponseEntity<?> updateExecutionPlan(@PathVariable UUID id, @RequestBody ExecutionPlanForm plan) {
        try {
            validatePlan(plan);
            GameExecutor updated = gameExecutorService.updateExecutionPlan(id, plan);
            return ResponseEntity.ok(gameAdminService.mapExecutorData(updated));
        } catch (SaveConfigException e) {
            return ResponseEntity.badRequest().body(e.toBody());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(404).body(e.getMessage());
        }
    }

    /**
     * Deletes an executor and unlinks it from its games
     * @param executerUUID: String id of the executor
     * @return ResponseEntity ok, 400 for an invalid id
     */
    @PostMapping("/executor/remove")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_EXECUTORS)
    public ResponseEntity<?> removeExecutor(@RequestParam String executerUUID) {
        UUID targetUUID;
        try {
            targetUUID = UUID.fromString(executerUUID);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body("Invalid executor UUID format!");
        }

        Optional<? extends GameExecutor> gameExecutorOpt = gameExecutorService.findById(targetUUID);

        if (gameExecutorOpt.isPresent()) {
            GameExecutor gameExecutor = gameExecutorOpt.get();
            Set<UUID> games = gameExecutor.getGamesUUIDs();

            if (games != null) {
                for (UUID gameUUID : new HashSet<>(games)) {
                    gameService.findById(gameUUID).ifPresent(game -> {
                        game.getGameExecuterUUIDs().remove(targetUUID);
                        gameService.save(game);
                    });
                }
            }

            gameExecutorService.removeById(targetUUID);
            return ResponseEntity.ok("Game Executor removed!");
        } else {
            return ResponseEntity.status(404).body("Game Executor not found!");
        }
    }

    /**
     * Helper Method: Fills the runtime names of the form from its runtime ids
     * @param form: ExecutorForm to fill
     */
    private void populateRuntimeNames(ExecutorForm form) {
        if (form.getRuntimeIds() == null || form.getRuntimeIds().isEmpty()) {
            form.setRuntimeNames(List.of());
            return;
        }
        List<String> resolvedNames = new ArrayList<>();
        List<String> providedNames = form.getRuntimeNames() != null ? form.getRuntimeNames() : List.of();

        for (int i = 0; i < form.getRuntimeIds().size(); i++) {
            UUID rId = form.getRuntimeIds().get(i);
            Optional<? extends GameRuntime> rtOpt = gameRuntimeService.getRuntimeById(rId);
            if (rtOpt.isPresent()) {
                GameRuntime rt = rtOpt.get();
                resolvedNames.add(rt.getName() + " " + rt.getVersionTag());
            } else if (i < providedNames.size() && providedNames.get(i) != null) {
                resolvedNames.add(providedNames.get(i));
            } else {
                resolvedNames.add(rId.toString());
            }
        }
        form.setRuntimeNames(resolvedNames);
    }

    /**
     * The platform ids of a form, each an existing platform, IllegalArgumentException otherwise
     */
    private Set<UUID> knownPlatforms(List<UUID> ids) {
        Set<UUID> out = new java.util.LinkedHashSet<>();
        if (ids == null) return out;
        for (UUID id : ids) {
            if (id == null || platformService.findById(id).isEmpty()) throw new IllegalArgumentException("Unknown platform");
            out.add(id);
        }
        return out;
    }

    /**
     * Category of the first linked runtime that exists, the default tag of a compatibility operator, or null
     */
    private String firstRuntimeCategory(ExecutorForm form) {
        if (form.getRuntimeIds() == null || form.getRuntimeIds().isEmpty()) return null;
        return gameRuntimeService.getRuntimeById(form.getRuntimeIds().get(0)).map(GameRuntime::getCategory).orElse(null);
    }

    /**
     * Helper Method: Empty plan with prefix
     * @return ExecutionPlanForm
     */
    private ExecutionPlanForm buildDefaultExecutionPlan() {
        return new ExecutionPlanForm(Map.of(), List.of(), true, Map.of(), List.of(), SaveEntriesMode.MERGE);
    }

    /**
     * Path variables and save entries of a plan, throws {@link SaveConfigException}.
     */
    private static void validatePlan(ExecutionPlanForm plan) {
        if (plan == null) {
            return;
        }
        SaveConfigValidator.validatePathVariables(plan.pathVariables());
        SaveConfigValidator.validateEntries(plan.saveEntries(), plan.pathVariables().keySet(), true);
    }
}