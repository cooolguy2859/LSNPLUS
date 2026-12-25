package dev.cannonlines;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import dev.cannonlines.mixin.OptionsAccessor;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * The keys of LSN+ and the bundled Ping Wheel are set on the LSN+ screen, not in Minecraft's
 * Controls list. They stay ordinary key mappings, so they work as before, but they are taken out of
 * the options and saved in their own file.
 */
public final class Keys {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("lsnplus-keys.json");
    private static final List<KeyMapping> MANAGED = new ArrayList<>();

    private Keys() {}

    public static KeyMapping.Category category() {
        return Hud.KEY_CATEGORY;
    }

    public static List<KeyMapping> managed() {
        return List.copyOf(MANAGED);
    }

    private static boolean ours(KeyMapping key) {
        String id = (key.getName() + " " + key.getCategory().id()).toLowerCase(Locale.ROOT);
        return key.getCategory() == Hud.KEY_CATEGORY || id.contains("ping-wheel") || id.contains("pingwheel")
            || id.contains("ping_wheel");
    }

    /** Runs once the game has started, after options.txt has been read. */
    static void takeOver(Minecraft client) {
        List<KeyMapping> others = new ArrayList<>();
        for (KeyMapping key : client.options.keyMappings) (ours(key) ? MANAGED : others).add(key);
        ((OptionsAccessor) client.options).lsnplus$setKeyMappings(others.toArray(KeyMapping[]::new));
        load();
        // Keeps keys that were bound in Controls before this version.
        save();
    }

    public static void set(KeyMapping key, InputConstants.Key bound) {
        key.setKey(bound);
        KeyMapping.resetMapping();
        save();
    }

    /** The name of another action on the same key, or null. */
    public static String clash(KeyMapping key) {
        if (key.isUnbound()) return null;
        return Stream.concat(Stream.of(Minecraft.getInstance().options.keyMappings), MANAGED.stream())
            .filter(other -> other != key && other.saveString().equals(key.saveString()))
            .map(KeyMapping::getName)
            .findFirst().orElse(null);
    }

    private static void load() {
        try {
            if (!Files.exists(FILE)) return;
            JsonObject saved = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject();
            for (KeyMapping key : MANAGED) {
                if (saved.has(key.getName())) key.setKey(InputConstants.getKey(saved.get(key.getName()).getAsString()));
            }
            KeyMapping.resetMapping();
        } catch (IOException | RuntimeException e) {
            System.err.println("[LSN+] Could not load keys: " + e.getMessage());
        }
    }

    private static void save() {
        JsonObject saved = new JsonObject();
        for (KeyMapping key : MANAGED) saved.addProperty(key.getName(), key.saveString());
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, saved.toString());
        } catch (IOException e) {
            System.err.println("[LSN+] Could not save keys: " + e.getMessage());
        }
    }
}
