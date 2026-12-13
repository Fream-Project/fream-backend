package org.fream.gamemanagement.dto;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The tag an operator gets from the form
 */
class ExecutorFormTest {

    /**
     * Helper Method: Executor form
     * @param type: String operator type
     * @param tag: String version tag
     * @return ExecutorForm form
     */
    private static ExecutorForm form(String type, String tag) {
        ExecutorForm form = new ExecutorForm();
        form.setOperatorType(type);
        form.setHostOs("LINUX");
        form.setRuntimeIds(List.of(UUID.randomUUID()));
        form.setTag(tag);
        return form;
    }

    /**
     * Compatibility takes the category of the first runtime
     */
    @Test
    void compatibilityTakesTheCategoryOfTheFirstRuntime() {
        assertEquals("Proton", form("CompatibilityRuntimeOperator", null).buildOperator(" Proton ").getTag());
        assertEquals("Proton", form("CompatibilityRuntimeOperator", " ").buildOperator("Proton").getTag());
    }

    /**
     * An own tag wins
     */
    @Test
    void anOwnTagWins() {
        assertEquals("Wine", form("CompatibilityRuntimeOperator", " Wine ").buildOperator("Proton").getTag());
    }

    /**
     * Without runtime category the fallback stays
     */
    @Test
    void withoutRuntimeCategoryTheFallbackStays() {
        assertEquals(ExecutorForm.FALLBACK_COMPATIBILITY_TAG, form("CompatibilityRuntimeOperator", null).buildOperator(null).getTag());
        assertEquals(ExecutorForm.FALLBACK_COMPATIBILITY_TAG, form("CompatibilityRuntimeOperator", null).buildOperator("").getTag());
    }

    /**
     * Native ignores runtimes
     */
    @Test
    void nativeIgnoresRuntimes() {
        assertEquals("Linux Native", form("NativeOperator", null).buildOperator("Proton").getTag());
    }
}
