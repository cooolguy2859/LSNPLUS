package net.lifesteal.lsnplus.client;

import com.mojang.blaze3d.platform.InputConstants;

import java.lang.reflect.Field;

/** Resolves the keyboard input constant name across Minecraft 26.x versions. */
final class InputTypeCompat {
    private InputTypeCompat() { }

    static InputConstants.Type keyboard() {
        for (String name : new String[]{"KEYBOARD", "KEYSYM"}) {
            try {
                Field field = InputConstants.Type.class.getField(name);
                return (InputConstants.Type) field.get(null);
            } catch (ReflectiveOperationException ignored) {
                // Try the alternate name used by the other supported game versions.
            }
        }
        throw new IllegalStateException("No keyboard input type is available in this Minecraft version.");
    }
}
