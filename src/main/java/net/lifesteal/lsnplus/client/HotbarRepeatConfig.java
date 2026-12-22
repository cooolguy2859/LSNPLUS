package net.lifesteal.lsnplus.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.lifesteal.lsnplus.mixin.HotbarRepeat;

/** Hotbar behavior follows the one master LSN+ switch. */
public final class HotbarRepeatConfig {
    private static int revision;

    private HotbarRepeatConfig() { }

    public static boolean isEnabled() {
        return LSNPlusClient.isEnabled();
    }

    public static boolean fixBacklog() {
        return isEnabled();
    }

    public static boolean anyKeySwaps() {
        return isEnabled();
    }

    public static int revision() {
        return revision;
    }

    public static void onMasterToggle() {
        revision++;
        clearHeld(Minecraft.getInstance());
    }

    public static void clearHeld(Minecraft client) {
        if (client == null || client.options == null || client.options.keyHotbarSlots == null) return;
        for (KeyMapping key : client.options.keyHotbarSlots) {
            if (key instanceof HotbarRepeat repeat) repeat.lsnplus$clearRepeat();
        }
    }
}
