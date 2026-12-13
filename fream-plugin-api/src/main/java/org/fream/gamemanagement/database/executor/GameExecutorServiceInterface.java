package org.fream.gamemanagement.database.executor;

import org.fream.gamemanagement.database.runtime.execution.ExecutionPlanForm;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Interface for the GameExecutorService
 */
public interface GameExecutorServiceInterface {
    /**
     * Find all GameExecutors
     * @return List of GameExecutor
     */
    List<? extends GameExecutor> findAll();

    /**
     * Find GameExecutor by its UUID
     * @param uuid: UUID of the GameExecutor
     * @return Optional with GameExecutor, Empty -> not Found
     */
    Optional<? extends GameExecutor> findById(UUID uuid);

    /**
     * Create a new Game Executor with an execution plan
     * @param name: String Name of the Executor
     * @param operator: Operator Operator of the Executor
     * @param executionPlan: ExecutionPlanForm Execution plan associated with the Executor
     * @return Created GameExecutorEntity
     */
    GameExecutor createExecutor(String name, Operator operator, ExecutionPlanForm executionPlan);

    /**
     * Updates an existing GameExecutor including its operator and execution plan
     * @param id: UUID UUID of the GameExecutor
     * @param name: String Updated name
     * @param operator: Operator Updated operator
     * @param executionPlan: ExecutionPlanForm Updated execution plan
     * @return Updated GameExecutorEntity
     */
    GameExecutor updateExecutor(UUID id, String name, Operator operator, ExecutionPlanForm executionPlan);

    /**
     * Updates only the execution plan for a specific GameExecutor
     * @param id: UUID UUID of the GameExecutor
     * @param executionPlan: ExecutionPlanForm Updated execution plan
     * @return Updated GameExecutorEntity
     */
    GameExecutor updateExecutionPlan(UUID id, ExecutionPlanForm executionPlan);

    /**
     * Sets the game platforms the executor is suited for, a hint for choosing executors
     * @param id: UUID UUID of the GameExecutor
     * @param platformIds: Set<UUID> ids of the platforms, replaces the old ones
     * @return Updated GameExecutor
     */
    GameExecutor setPlatformIds(UUID id, java.util.Set<UUID> platformIds);

    /**
     * Save/Edit a GameExecutorEntity
     * @param gameExecutor: GameExecutor Object for Saving
     */
    void save(GameExecutor gameExecutor);

    /**
     * Delete a GameExecutor by its UUID
     * @param id: UUID of the GameExecutor
     */
    void removeById(UUID id);

    /**
     * Refresh the GameUUIDs of a GameExecutor
     * Check if all Games are still present in DB
     * @param gameExecutor: GameExecutor for refreshing Games
     */
    void refreshGameUUIDs(GameExecutor gameExecutor);
}