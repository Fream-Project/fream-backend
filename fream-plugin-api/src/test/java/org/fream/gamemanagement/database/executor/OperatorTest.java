package org.fream.gamemanagement.database.executor;

import org.fream.gamemanagement.database.executor.operators.CompatibilityRuntimeOperator;
import org.fream.gamemanagement.database.executor.operators.NativeOperator;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of the executor operators
 */
class OperatorTest {

    /**
     * Native operator defaults and its tag
     */
    @Test
    void nativeOperatorDefaultsAndTag() {
        assertEquals(Operator.OperatingSystem.LINUX, new NativeOperator().getHostOs());
        assertEquals("Native", new NativeOperator().getTag());
        assertEquals("Windows Native", new NativeOperator(Operator.OperatingSystem.WINDOWS).getTag());
        assertEquals("Native", new NativeOperator(null).getTag());
        assertEquals("NativeOperator", new NativeOperator().getType());
    }

    /**
     * Compatibility operator copies its lists and shows the runtime names
     */
    @Test
    void compatibilityOperatorCopiesListsAndNamesItsRuntimes() {
        List<UUID> ids = new ArrayList<>(List.of(UUID.randomUUID()));
        CompatibilityRuntimeOperator operator = new CompatibilityRuntimeOperator(ids, List.of("GE-Proton10-6", "DXVK"),
                Operator.OperatingSystem.WINDOWS, "Proton");
        ids.clear();

        assertEquals(1, operator.getRuntimeIds().size(), "the list is copied");
        assertEquals("GE-Proton10-6 + DXVK", operator.getInfoName());
        assertEquals("CompatibilityRuntimeOperator", operator.getType());
    }

    /**
     * Compatibility operator without runtimes shows its tag
     */
    @Test
    void compatibilityOperatorWithoutRuntimesFallsBackToTag() {
        CompatibilityRuntimeOperator operator = new CompatibilityRuntimeOperator(null, null, null, "Proton");
        assertTrue(operator.getRuntimeIds().isEmpty());
        assertEquals("Proton", operator.getInfoName());

        operator.setRuntimeNames(null);
        assertEquals("Proton", operator.getInfoName(), "null list from JSON");
    }
}
