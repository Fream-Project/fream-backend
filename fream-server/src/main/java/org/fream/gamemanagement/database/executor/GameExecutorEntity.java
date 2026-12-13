package org.fream.gamemanagement.database.executor;

import org.fream.gamemanagement.database.runtime.execution.ExecutionPlanForm;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Implementation of Interface GameExecutor
 */
@Entity
@Table(name = "game_executor")
@Getter
@Setter
@NoArgsConstructor
public class GameExecutorEntity implements GameExecutor {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private String name;

    @JdbcTypeCode(SqlTypes.JSON)
    private Operator operator;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "execution_plan")
    private ExecutionPlanForm executionPlan;

    @ElementCollection
    @CollectionTable(name = "game_executor_games", joinColumns = @JoinColumn(name = "executor_id"))
    @Column(name = "game_uuid")
    private Set<UUID> gamesUUIDs = new HashSet<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "game_executor_platforms", joinColumns = @JoinColumn(name = "executor_id"))
    @Column(name = "platform_id")
    private Set<UUID> platformIds = new HashSet<>();

    /**
     * Constructor for creating a new GameExecutorEntity with an execution plan
     * @param name Display name of the executor
     * @param operator Operator defining OS and linked runtimes
     * @param executionPlan Blueprint for lifecycle steps and launch command
     */
    public GameExecutorEntity(String name, Operator operator, ExecutionPlanForm executionPlan) {
        this.name = name;
        this.operator = operator;
        this.executionPlan = executionPlan;
        this.gamesUUIDs = new HashSet<>();
    }

    public GameExecutorEntity(String name, Operator operator) {
        this(name, operator, null);
    }
}