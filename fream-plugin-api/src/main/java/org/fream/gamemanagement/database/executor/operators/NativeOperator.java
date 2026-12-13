package org.fream.gamemanagement.database.executor.operators;

import org.fream.gamemanagement.database.executor.Operator;

/**
 * Operator for native executables running directly on the host operating system
 */
public class NativeOperator implements Operator {

    private OperatingSystem hostOs = OperatingSystem.LINUX;
    private String tag = "Native";

    public NativeOperator() {
    }

    /**
     * Constructor setting the target operating system and formatting the UI tag
     * @param hostOs: OperatingSystem of the client, e.g. LINUX
     */
    public NativeOperator(OperatingSystem hostOs) {
        this.hostOs = hostOs;
        this.tag = hostOs != null ? hostOs + " Native" : "Native";
    }

    /**
     * Polymorphic type key for Jackson
     * @return String NativeOperator
     */
    @Override
    public String getType() {
        return "NativeOperator";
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
