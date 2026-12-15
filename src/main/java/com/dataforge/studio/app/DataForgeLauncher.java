package com.dataforge.studio.app;

/**
 * Non-Application launcher class required for classpath-based execution and jpackage bundling.
 */
public final class DataForgeLauncher {

    private DataForgeLauncher() {
    }

    public static void main(String[] args) {
        String customHome = System.getProperty("dataforge.home");
        if (customHome != null && !customHome.isBlank() && System.getProperty("dataforge.log.dir") == null) {
            System.setProperty("dataforge.log.dir", customHome + java.io.File.separator + "logs");
        }
        DataForgeApp.main(args);
    }
}
