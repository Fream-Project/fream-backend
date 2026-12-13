package org.fream.gamemanagement.database.executor.operators;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.fream.gamemanagement.database.executor.Operator;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Operator for compatibility layers, emulators and custom runtimes linked to one or more runtimes
 * Order in runtimeIds is the order of {RUNTIME_PATH_0}, {RUNTIME_PATH_1} and so on
 */
public class CompatibilityRuntimeOperator implements Operator {
    private List<UUID> runtimeIds = new ArrayList<>();
    private List<String> runtimeNames = new ArrayList<>();
    private OperatingSystem hostOs = OperatingSystem.LINUX;
    private String tag = "Compatibility Layer";

    public CompatibilityRuntimeOperator() {
    }

    /**
     * Constructor for creating a compatibility operator linked to multiple runtimes
     * @param runtimeIds: List of UUIDs of the installed runtimes, in placeholder order
     * @param runtimeNames: List of display names in the order of runtimeIds
     * @param hostOs: OperatingSystem of the client the executor runs on
     * @param tag: String UI Tag label
     */
    public CompatibilityRuntimeOperator(List<UUID> runtimeIds, List<String> runtimeNames,
                                        OperatingSystem hostOs, String tag) {
        this.runtimeIds = runtimeIds != null ? new ArrayList<>(runtimeIds) : new ArrayList<>();
        this.runtimeNames = runtimeNames != null ? new ArrayList<>(runtimeNames) : new ArrayList<>();
        this.hostOs = hostOs;
        this.tag = tag;
    }

    /**
     * Polymorphic type key for Jackson
     * @return String CompatibilityRuntimeOperator
     */
    @Override
    public String getType() {
        return "CompatibilityRuntimeOperator";
    }

    /**
     * Names of the runtimes joined with plus
     * @return String runtime names, tag without runtimes
     */
    @JsonIgnore
    @Override
    public String getInfoName() {
        return (this.runtimeNames != null && !this.runtimeNames.isEmpty())
                ? String.join(" + ", this.runtimeNames)
                : this.tag;
    }

    public List<UUID> getRuntimeIds() {
        return runtimeIds;
    }

    public void setRuntimeIds(List<UUID> runtimeIds) {
        this.runtimeIds = runtimeIds;
    }

    public List<String> getRuntimeNames() {
        return runtimeNames;
    }

    public void setRuntimeNames(List<String> runtimeNames) {
        this.runtimeNames = runtimeNames;
    }

    @Override
    public OperatingSystem getHostOs() {
        return hostOs;
    }

    public void setHostOs(OperatingSystem hostOs) {
        this.hostOs = hostOs;
    }

    @Override
    public String getTag() {
        return tag;
    }

    public void setTag(String tag) {
        this.tag = tag;
    }
}
