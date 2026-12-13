package org.fream.gamemanagement.database.executor;

import org.fream.events.CoreEvents;
import org.fream.events.FreamEvents;
import org.fream.gamemanagement.database.game.GameServiceInterface;
import org.fream.gamemanagement.database.runtime.execution.ExecutionPlanForm;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Service for GameExecutor
 */
@Service
@Slf4j
public class GameExecutorService implements GameExecutorServiceInterface {
    private final GameExecutorRepository gameExecutorRepository;
    private final GameServiceInterface gameService;
    private final FreamEvents events;

    public GameExecutorService(GameExecutorRepository gameExecutorRepository, GameServiceInterface gameService,
                               FreamEvents events) {
        this.gameExecutorRepository = gameExecutorRepository;
        this.gameService = gameService;
        this.events = events;
    }

    /**
     * All executors
     * @return List of executors
     */
    @Override
    public List<GameExecutorEntity> findAll() {
        return gameExecutorRepository.findAll();
    }

    /**
     * Executor by id
     * @param uuid: UUID of the executor
     * @return Optional executor
     */
    @Override
    public Optional<GameExecutorEntity> findById(UUID uuid) {
        return gameExecutorRepository.findById(uuid);
    }

    /**
     * Creates an executor, announces ExecutorChanged
     * @param name: String name
     * @param operator: Operator of the executor
     * @param executionPlan: ExecutionPlanForm plan
     * @return GameExecutorEntity created
     */
    @Override
    @Transactional
    public GameExecutorEntity createExecutor(String name, Operator operator, ExecutionPlanForm executionPlan) {
        log.info("[GameExecutorService] Creating new executor '{}'", name);
        GameExecutorEntity executor = gameExecutorRepository.save(new GameExecutorEntity(name, operator, executionPlan));
        events.publish(new CoreEvents.ExecutorChanged(executor.getId()));
        return executor;
    }

    /**
     * Updates name, operator and plan, announces ExecutorChanged
     * @param id: UUID of the executor
     * @param name: String new name
     * @param operator: Operator new operator
     * @param executionPlan: ExecutionPlanForm new plan
     * @return GameExecutorEntity updated
     */
    @Override
    @Transactional
    public GameExecutorEntity updateExecutor(UUID id, String name, Operator operator, ExecutionPlanForm executionPlan) {
        log.info("[GameExecutorService] Updating executor ID '{}'", id);
        GameExecutorEntity entity = gameExecutorRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Game executor not found for ID: " + id));
        entity.setName(name);
        entity.setOperator(operator);
        entity.setExecutionPlan(executionPlan);
        GameExecutorEntity saved = gameExecutorRepository.save(entity);
        events.publish(new CoreEvents.ExecutorChanged(id));
        return saved;
    }

    /**
     * Updates only the plan, announces ExecutorChanged
     * @param id: UUID of the executor
     * @param executionPlan: ExecutionPlanForm new plan
     * @return GameExecutorEntity updated
     */
    @Override
    @Transactional
    public GameExecutorEntity updateExecutionPlan(UUID id, ExecutionPlanForm executionPlan) {
        log.info("[GameExecutorService] Updating execution plan for executor ID '{}'", id);
        GameExecutorEntity entity = gameExecutorRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Game executor not found for ID: " + id));
        entity.setExecutionPlan(executionPlan);
        GameExecutorEntity saved = gameExecutorRepository.save(entity);
        events.publish(new CoreEvents.ExecutorChanged(id));
        return saved;
    }

    /**
     * Replaces the platforms the executor suits
     * @param id: UUID of the executor
     * @param platformIds: Set of platform ids
     * @return GameExecutorEntity updated
     */
    @Override
    @Transactional
    public GameExecutorEntity setPlatformIds(UUID id, java.util.Set<UUID> platformIds) {
        GameExecutorEntity entity = gameExecutorRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Game executor not found for ID: " + id));
        entity.getPlatformIds().clear();
        if (platformIds != null) entity.getPlatformIds().addAll(platformIds);
        GameExecutorEntity saved = gameExecutorRepository.save(entity);
        events.publish(new CoreEvents.ExecutorChanged(id));
        return saved;
    }

    /**
     * Saves an executor loaded by this service
     * @param gameExecutor: GameExecutor to save
     */
    @Override
    @Transactional
    public void save(GameExecutor gameExecutor) {
        this.gameExecutorRepository.save(entity(gameExecutor));
    }

    /**
     * Deletes an executor, announces ExecutorChanged
     * @param id: UUID of the executor
     */
    @Override
    @Transactional
    public void removeById(UUID id) {
        gameExecutorRepository.removeById(id);
        events.publish(new CoreEvents.ExecutorChanged(id));
    }

    /**
     * Drops games that no longer exist from the executor
     * @param gameExecutor: GameExecutor to refresh
     */
    @Override
    @Transactional
    public void refreshGameUUIDs(GameExecutor gameExecutor) {
        gameExecutor.getGamesUUIDs().removeIf(next -> !gameService.existsById(next));
        save(gameExecutor);
    }

    /**
     * The executors of this service are its entities, from findById etc., anything else is a programming error
     */
    private static GameExecutorEntity entity(GameExecutor gameExecutor) {
        if (gameExecutor instanceof GameExecutorEntity entity) {
            return entity;
        }
        throw new IllegalArgumentException("Game executor " + gameExecutor.getId() + " was not loaded by the GameExecutorService");
    }
}