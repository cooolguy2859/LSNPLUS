package net.lifesteal.lsnplus.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/** Main LSN+ initializer and the single master enable switch. */
public final class LSNPlusClient implements ClientModInitializer {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("lsnplus.json");
    private static Config config = new Config();
    private static int tickCount;

    @Override
    public void onInitializeClient() {
        loadConfig();
        PhoneGameModule.initialize();
        SharedCommunityClient.initialize();
        CannonLinesModule.initialize();
        new dev.cannonlines.CannonLinesClient().onInitializeClient();
        LSNPlusScreen.register();

        ClientTickEvents.START_CLIENT_TICK.register(PhoneGameModule::tickStart);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            tickCount++;
            if (!config.enabled) {
                setMendIqEnabled(false);
                return;
            }
            CannonLinesModule.tick(client, tickCount);
            PhoneGameModule.tickEnd(client);
        });
    }

    public static java.util.Set<String> sharedEnemies() {
        return SharedCommunityClient.enemies();
    }

    /** Adds or removes a name for everyone. False when no online service is configured. */
    public static boolean changeSharedEnemy(String action, String name) {
        if (!dev.cannonlines.Live.isConfigured()) return false;
        SharedCommunityClient.updateEnemy(net.minecraft.client.Minecraft.getInstance(), action, name);
        return true;
    }

    public static boolean isSharedEnemy(String name) {
        return SharedCommunityClient.isSharedEnemy(name);
    }

    public static boolean isEnabled() {
        return config.enabled;
    }

    public static void setEnabled(boolean enabled) {
        if (config.enabled != enabled) {
            // The master switch turns Mend IQ off; turning it back on keeps the Smart mend choice.
            if (!enabled && dev.cannonlines.MendIq.isPresent()) config.mendWasOn = dev.cannonlines.MendIq.isEnabled();
            config.enabled = enabled;
            HotbarRepeatConfig.onMasterToggle();
            setMendIqEnabled(enabled && config.mendWasOn);
        }
        saveConfig();
    }

    private static void setMendIqEnabled(boolean enabled) {
        try {
            Class<?> type = Class.forName("dev.mendinginfo.MendingInfoClient");
            var method = type.getDeclaredMethod("setEnabled", boolean.class);
            method.setAccessible(true);
            method.invoke(null, enabled);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // Mend IQ is nested into release builds. Keep LSN+ usable if it is unavailable.
        }
    }

    public static String getApiBaseUrl() {
        return config.apiBaseUrl == null ? "" : config.apiBaseUrl.trim();
    }

    private static void loadConfig() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            if (Files.exists(CONFIG_PATH)) {
                try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
                    Config loaded = GSON.fromJson(reader, Config.class);
                    if (loaded != null) config = loaded;
                }
            }
        } catch (Exception ignored) {
            config = new Config();
        }
    }

    private static void saveConfig() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            try (Writer writer = Files.newBufferedWriter(CONFIG_PATH)) {
                GSON.toJson(config, writer);
            }
        } catch (Exception ignored) {
        }
    }

    private static final class Config {
        boolean enabled = true;
        boolean mendWasOn = true;
        String apiBaseUrl = "https://lsnplus-community.firewolfjm10.workers.dev";
    }
}
