package org.fream.gamemanagement.dto;

import org.fream.gamemanagement.database.executor.Operator;
import org.fream.gamemanagement.database.executor.operators.CompatibilityRuntimeOperator;
import org.fream.gamemanagement.database.executor.operators.NativeOperator;
import org.fream.gamemanagement.database.runtime.execution.ExecutionPlanForm;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * DTO form for creating and updating a GameExecutor and its Operator
 */
@Getter
@Setter
@NoArgsConstructor
public class ExecutorForm {
    private String name;
    private String operatorType;
    private String hostOs;
    private List<UUID> runtimeIds = new ArrayList<>();
    private List<String> runtimeNames = new ArrayList<>();
    private String tag;
    /**
     * Game platforms the executor is suited for, a hint, see GameExecutor#getPlatformIds
     */
    private List<UUID> platformIds = new ArrayList<>();
    private ExecutionPlanForm executionPlan;

    /**
     * Tag of a compatibility operator when neither the form nor its first runtime gives one
     */
    public static final String FALLBACK_COMPATIBILITY_TAG = "Compatibility Layer";

    /**
     * Builds the polymorphic Operator instance from the form fields
     * @param firstRuntimeCategory: String category of the first linked runtime, e.g. "Proton", the tag of a
     * compatibility operator when the form sets none, null when there is no such runtime
     * @return Configured Operator instance
     */
    public Operator buildOperator(String firstRuntimeCategory) {
        Operator.OperatingSystem targetOs = Operator.OperatingSystem.LINUX;
        if (this.hostOs != null && !this.hostOs.isBlank()) {
            try {
                targetOs = Operator.OperatingSystem.valueOf(this.hostOs.trim().toUpperCase());
            } catch (IllegalArgumentException ignored) {}
        }

        if ("CompatibilityRuntimeOperator".equalsIgnoreCase(this.operatorType)) {
            String resolvedTag = (this.tag != null && !this.tag.isBlank()) ? this.tag.trim()
                    : (firstRuntimeCategory != null && !firstRuntimeCategory.isBlank()) ? firstRuntimeCategory.trim()
                    : FALLBACK_COMPATIBILITY_TAG;
            return new CompatibilityRuntimeOperator(
                    this.runtimeIds != null ? this.runtimeIds : List.of(),
                    this.runtimeNames != null ? this.runtimeNames : List.of(),
                    targetOs,
                    resolvedTag
            );
        } else {
            NativeOperator nativeOperator = new NativeOperator(targetOs);
            if (this.tag != null && !this.tag.isBlank()) {
                nativeOperator.setTag(this.tag.trim());
            }
            return nativeOperator;
        }
    }
}