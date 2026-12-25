package dev.cannonlines;

import dev.cannonlines.mixin.KeyMappingAccessor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** Keybinds for the rest of the client, including moving the bundled mods' keys into "LSN+". */
public final class Keys {
    private Keys() {}

    public static KeyMapping.Category category() {
        return Hud.KEY_CATEGORY;
    }

    static void adoptBundled(Minecraft client) {
        for (KeyMapping key : client.options.keyMappings) {
            String id = (key.getName() + " " + key.getCategory().id()).toLowerCase(java.util.Locale.ROOT);
            if (id.contains("ping-wheel") || id.contains("pingwheel") || id.contains("ping_wheel")
                    || id.contains("mendiq") || id.contains("mend-iq") || id.contains("mend_iq")) {
                ((KeyMappingAccessor) key).lsnplus$setCategory(Hud.KEY_CATEGORY);
            }
        }
    }
}
