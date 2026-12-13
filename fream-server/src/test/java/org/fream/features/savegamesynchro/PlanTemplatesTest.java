package org.fream.features.savegamesynchro;

import org.fream.features.savegamesynchro.entry.SaveConfigValidator;
import org.fream.gamemanagement.database.runtime.execution.ExecutionPlanForm;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Manual: the execution plans in FREAM_TEST_PLAN_DIR, e.g. the example plans of fream-doc, pass the checks the
 * backend runs when a plan is saved, skipped without the variable, in fream-backend:
 * FREAM_TEST_PLAN_DIR=$PWD/../fream-doc/examples/execution-plans ./mvnw test -pl fream-server -Dtest=PlanTemplatesTest -Dsurefire.failIfNoSpecifiedTests=false
 */
class PlanTemplatesTest {

    /**
     * Templates pass the save checks
     */
    @Test
    void templatesPassTheSaveChecks() throws Exception {
        String dir = System.getenv("FREAM_TEST_PLAN_DIR");
        assumeTrue(dir != null && !dir.isBlank(), "FREAM_TEST_PLAN_DIR not set");
        ObjectMapper mapper = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
        List<Path> plans;
        try (Stream<Path> files = Files.list(Path.of(dir))) {
            plans = files.filter(p -> p.toString().endsWith(".json")).toList();
        }
        assertFalse(plans.isEmpty());
        for (Path file : plans) {
            ExecutionPlanForm plan = mapper.readValue(Files.readString(file), ExecutionPlanForm.class);
            assertDoesNotThrow(() -> {
                SaveConfigValidator.validatePathVariables(plan.pathVariables());
                SaveConfigValidator.validateEntries(plan.saveEntries(), plan.pathVariables().keySet(), true);
            }, file.toString());
            System.out.println("ok: " + file.getFileName() + " (" + plan.saveEntries().size() + " save entries, "
                    + plan.pathVariables().size() + " path variables)");
        }
    }
}
