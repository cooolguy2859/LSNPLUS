package dev.cannonlines;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Switches the bundled Mend IQ (smart mending) on and off and opens its settings. It is a separate
 * mod with no public API, so its own classes are reached by reflection.
 */
public final class MendIq {
    private static final String CLIENT = "dev.mendinginfo.MendingInfoClient";

    private MendIq() {}

    public static boolean isPresent() {
        return FabricLoader.getInstance().isModLoaded("mending_info");
    }

    public static boolean isEnabled() {
        try {
            Object config = config();
            Field enabled = config.getClass().getDeclaredField("enabled");
            enabled.setAccessible(true);
            return enabled.getBoolean(config);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    public static void setEnabled(boolean value) {
        try {
            Method set = Class.forName(CLIENT).getDeclaredMethod("setEnabled", boolean.class);
            set.setAccessible(true);
            set.invoke(null, value);
            Object config = config();
            Method save = config.getClass().getDeclaredMethod("save");
            save.setAccessible(true);
            save.invoke(config);
        } catch (ReflectiveOperationException | RuntimeException e) {
            System.err.println("[LSN+] Could not switch Mend IQ: " + e);
        }
    }

    public static void openSettings(Screen parent) {
        try {
            var constructor = Class.forName("dev.mendinginfo.MendingSettingsScreen").getDeclaredConstructor(Screen.class);
            constructor.setAccessible(true);
            Minecraft.getInstance().gui.setScreen((Screen) constructor.newInstance(parent));
        } catch (ReflectiveOperationException | RuntimeException e) {
            System.err.println("[LSN+] Could not open Mend IQ settings: " + e);
        }
    }

    private static Object config() throws ReflectiveOperationException {
        Field field = Class.forName(CLIENT).getDeclaredField("config");
        field.setAccessible(true);
        return field.get(null);
    }
}
