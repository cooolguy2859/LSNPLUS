package net.lifesteal.lsnplus.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;

import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;

/** Main LSN+ initializer and its single master enable switch. */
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

        ClientTickEvents.START_CLIENT_TICK.register(PhoneGameModule::tickStart);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            tickCount++;
            if (!config.enabled) {
                applyNestedModuleSwitches(false);
                return;
            }
            PhoneGameModule.tickEnd(client);
            SharedCommunityClient.tick(client, tickCount);
            CannonLinesModule.tick(client, tickCount);
        });
    }

    public static boolean isEnabled() {
        return config.enabled;
    }

    public static void setEnabled(boolean enabled) {
        if (config.enabled != enabled) {
            config.enabled = enabled;
            saveConfig();
        }
        applyNestedModuleSwitches(enabled);
    }

    private static void applyNestedModuleSwitches(boolean enabled) {
        invokeStatic("dev.mendinginfo.MendingInfoClient", "setEnabled", boolean.class, enabled);
        invokeStatic("dev.hotbarrepeatfix.RepeatConfig", "setBacklog", boolean.class, enabled);
        invokeStatic("dev.hotbarrepeatfix.RepeatConfig", "setSwaps", boolean.class, enabled);
    }

    private static void invokeStatic(String className, String methodName, Class<?> parameter, boolean value) {
        try {
            Class<?> type = Class.forName(className);
            Method method = type.getDeclaredMethod(methodName, parameter);
            method.setAccessible(true);
            method.invoke(null, value);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // Nested component is optional at development time; the packaged release contains it.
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
        String apiBaseUrl = "";
    }
}
