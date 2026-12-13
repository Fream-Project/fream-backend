package org.fream.gamemanagement.database.executor;

import org.fream.gamemanagement.database.runtime.execution.ExecutionPlanForm;

import java.util.Set;
import java.util.UUID;

/**
 * Interface for GameExecutorEntity
 * Represents a runtime execution environment and execution plan used to execute a specific set of games
 */
public interface GameExecutor {
    UUID getId();
    String getName();
    Operator getOperator();
    ExecutionPlanForm getExecutionPlan();
    Set<UUID> getGamesUUIDs();

    /**
     * Game platforms the executor is suited for, e.g. an emulator for its platform
     * Only a hint for choosing executors, nothing depends on it
     * @return Set of platform ids, empty when not set
     */
    Set<UUID> getPlatformIds();
}