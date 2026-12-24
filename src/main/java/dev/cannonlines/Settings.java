package dev.cannonlines;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

/** Saved options, written to config/cannonlines.properties whenever one changes. */
final class Settings {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("cannonlines.properties");
    private static final Properties VALUES = new Properties();

    static {
        if (Files.exists(FILE)) {
            try (InputStream in = Files.newInputStream(FILE)) {
                VALUES.load(in);
            } catch (IOException | IllegalArgumentException e) {
                System.err.println("[CannonLines] Could not load settings: " + e.getMessage());
            }
        }
    }

    private Settings() {}

    static boolean bool(String key, boolean fallback) {
        return Boolean.parseBoolean(VALUES.getProperty(key, Boolean.toString(fallback)));
    }

    static double number(String key, double fallback) {
        try {
            return Double.parseDouble(VALUES.getProperty(key, Double.toString(fallback)));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    static void set(String key, Object value) {
        String text = String.valueOf(value);
        if (text.equals(VALUES.put(key, text))) return;
        save();
    }

    static void remove(String... keys) {
        for (String key : keys) VALUES.remove(key);
        save();
    }

    private static void save() {
        try {
            Files.createDirectories(FILE.getParent());
            try (OutputStream out = Files.newOutputStream(FILE)) {
                VALUES.store(out, "CannonLines");
            }
        } catch (IOException e) {
            System.err.println("[CannonLines] Could not save settings: " + e.getMessage());
        }
    }
}
