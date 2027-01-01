package dev.upshift.gpu;

import java.util.Locale;

public final class NativeLibraries {
    private static final String OS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);

    private NativeLibraries() {
    }

    public static boolean isWindows() {
        return OS.contains("win");
    }

    public static boolean isLinux() {
        return OS.contains("linux");
    }

}
