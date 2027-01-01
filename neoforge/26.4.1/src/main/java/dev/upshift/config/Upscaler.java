package dev.upshift.config;

public enum Upscaler {
    OFF("off", false, false),
    FSR1("fsr1", true, false),
    NIS("nis", true, false),
    TAA("taa", false, true),
    TAAU("taau", true, true),
    SHARPENING("sharpening", true, false),
    FSR2("fsr2", true, true),
    FSR31("fsr31", true, true),
    SGSR1("sgsr1", true, false),
    SGSR2("sgsr2", true, true),
    FSR4("fsr4", true, true),
    XESS("xess", true, true),
    DLSS("dlss", true, true);

    private final String id;
    private final boolean needsVulkan;
    private final boolean temporal;

    private Upscaler(String id, boolean needsVulkan, boolean temporal) {
        this.id = id;
        this.needsVulkan = needsVulkan;
        this.temporal = temporal;
    }

    public String id() {
        return this.id;
    }

    public boolean needsVulkan() {
        return this.needsVulkan;
    }

    public boolean temporal() {
        return this.temporal;
    }

    public boolean compute() {
        return this == FSR2 || this == FSR31 || this == SGSR1 || this == SGSR2;
    }

    public boolean isSpatial() {
        return isImplementedHere() && !temporal;
    }

    public boolean isImplementedHere() {
        return compute() || this == FSR1 || this == NIS || this == TAA || this == TAAU || this == SHARPENING;
    }

    public static Upscaler byId(String id) {
        for (Upscaler value : Upscaler.values()) {
            if (!value.id.equals(id)) continue;
            return value;
        }
        return OFF;
    }
}
