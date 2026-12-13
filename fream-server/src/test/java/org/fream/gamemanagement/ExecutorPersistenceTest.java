package org.fream.gamemanagement;

import org.fream.gamemanagement.database.executor.GameExecutor;
import org.fream.gamemanagement.database.executor.GameExecutorServiceInterface;
import org.fream.gamemanagement.database.executor.Operator;
import org.fream.gamemanagement.database.executor.operators.CompatibilityRuntimeOperator;
import org.fream.gamemanagement.database.executor.operators.NativeOperator;
import org.fream.gamemanagement.database.runtime.execution.ExecutionPlanForm;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Operators, now without Lombok, in the plugin API are stored as JSON with their type and read back
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ExecutorPersistenceTest {

    @Autowired private GameExecutorServiceInterface executorService;
    @Autowired private EntityManager entityManager;

    /**
     * Helper Method: Plan with one variable
     * @return ExecutionPlanForm plan
     */
    private static ExecutionPlanForm plan() {
        return new ExecutionPlanForm(Map.of(), List.of(), true, null, null, null);
    }

    /**
     * Helper Method: Executor read again from the database
     * @param executor: GameExecutor saved one
     * @return GameExecutor reloaded
     */
    private GameExecutor reload(GameExecutor executor) {
        entityManager.flush();
        entityManager.clear();
        return executorService.findById(executor.getId()).orElseThrow();
    }

    /**
     * Compatibility operator keeps runtimes OS and tag
     */
    @Test
    void compatibilityOperatorKeepsRuntimesOsAndTag() {
        UUID runtime = UUID.randomUUID();
        GameExecutor created = executorService.createExecutor("Proton", new CompatibilityRuntimeOperator(
                List.of(runtime), List.of("GE-Proton10-6"), Operator.OperatingSystem.WINDOWS, "Proton"), plan());

        CompatibilityRuntimeOperator operator = assertInstanceOf(CompatibilityRuntimeOperator.class, reload(created).getOperator());
        assertEquals(List.of(runtime), operator.getRuntimeIds());
        assertEquals(List.of("GE-Proton10-6"), operator.getRuntimeNames());
        assertEquals(Operator.OperatingSystem.WINDOWS, operator.getHostOs());
        assertEquals("Proton", operator.getTag());
        assertEquals("GE-Proton10-6", operator.getInfoName());
    }

    /**
     * Native operator keeps OS
     */
    @Test
    void nativeOperatorKeepsOs() {
        GameExecutor created = executorService.createExecutor("Mac", new NativeOperator(Operator.OperatingSystem.MAC_OS), plan());
        NativeOperator operator = assertInstanceOf(NativeOperator.class, reload(created).getOperator());
        assertEquals(Operator.OperatingSystem.MAC_OS, operator.getHostOs());
        assertEquals("MacOS Native", operator.getTag());
    }

    /**
     * Operator can be replaced by the other kind
     */
    @Test
    void operatorCanBeReplacedByTheOtherKind() {
        GameExecutor created = executorService.createExecutor("x", new NativeOperator(), plan());
        executorService.updateExecutor(created.getId(), "x", new CompatibilityRuntimeOperator(null, null, null, "t"), plan());
        assertInstanceOf(CompatibilityRuntimeOperator.class, reload(created).getOperator());
    }

    /**
     * Updating an unknown executor fails
     */
    @Test
    void updatingAnUnknownExecutorFails() {
        assertThrows(IllegalArgumentException.class,
                () -> executorService.updateExecutor(UUID.randomUUID(), "x", new NativeOperator(), plan()));
        assertThrows(IllegalArgumentException.class,
                () -> executorService.updateExecutionPlan(UUID.randomUUID(), plan()));
    }

    /**
     * A plan without environment variables and steps is stored and sent with empty ones, never null: the client
     * cannot read null there
     */
    @Test
    void missingVariablesAndStepsBecomeEmpty() {
        ExecutionPlanForm sparse = new ExecutionPlanForm(null, null, null, null, null, null);
        assertEquals(Map.of(), sparse.environmentVariables());
        assertEquals(List.of(), sparse.steps());

        GameExecutor created = executorService.createExecutor("Bare", new NativeOperator(), sparse);
        ExecutionPlanForm stored = reload(created).getExecutionPlan();
        assertEquals(Map.of(), stored.environmentVariables());
        assertEquals(List.of(), stored.steps());
    }
}
