package net.lifesteal.lsnplus.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;

/** Online shared chat and shared enemy list. Requires the Worker in /backend to be deployed. */
final class SharedCommunityClient {
    private static final Gson GSON = new GsonBuilder().create();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).build();
    private static final Path LAST_ID_FILE = net.fabricmc.loader.api.FabricLoader.getInstance()
            .getConfigDir().resolve("lsnplus-last-chat-id.txt");
    private static final AtomicBoolean CHAT_POLLING = new AtomicBoolean();
    private static final AtomicBoolean ENEMY_POLLING = new AtomicBoolean();
    private static final Set<String> ENEMIES = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private static long lastMessageId = loadLastId();
    private static boolean commandsRegistered;

    private SharedCommunityClient() { }

    static void initialize() {
        if (commandsRegistered) return;
        commandsRegistered = true;
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommands.literal("lsnchat")
                    .then(ClientCommands.literal("history").executes(context -> {
                        lastMessageId = 0;
                        saveLastId();
                        pollChat(Minecraft.getInstance());
                        context.getSource().sendFeedback(Component.literal("Loading recent LSN+ global chat..."));
                        return 1;
                    }))
                    .then(ClientCommands.literal("reply")
                            .then(ClientCommands.argument("id", IntegerArgumentType.integer(1))
                                    .then(ClientCommands.argument("message", StringArgumentType.greedyString())
                                            .executes(context -> {
                                                sendChat(Minecraft.getInstance(),
                                                        StringArgumentType.getString(context, "message"),
                                                        IntegerArgumentType.getInteger(context, "id"));
                                                return 1;
                                            }))))
                    .then(ClientCommands.argument("message", StringArgumentType.greedyString()).executes(context -> {
                        sendChat(Minecraft.getInstance(),
                                StringArgumentType.getString(context, "message"), 0);
                        return 1;
                    })));

            dispatcher.register(ClientCommands.literal("lsnenemy")
                    .then(ClientCommands.literal("list").executes(context -> {
                        context.getSource().sendFeedback(Component.literal(ENEMIES.isEmpty()
                                ? "The shared LSN+ enemy list is empty."
                                : "Shared enemies: " + String.join(", ", ENEMIES)));
                        return 1;
                    }))
                    .then(ClientCommands.literal("add")
                            .then(ClientCommands.argument("player", StringArgumentType.word()).executes(context -> {
                                updateEnemy(Minecraft.getInstance(), "add",
                                        StringArgumentType.getString(context, "player"));
                                return 1;
                            })))
                    .then(ClientCommands.literal("remove")
                            .then(ClientCommands.argument("player", StringArgumentType.word()).executes(context -> {
                                updateEnemy(Minecraft.getInstance(), "remove",
                                        StringArgumentType.getString(context, "player"));
                                return 1;
                            }))));
        });
    }

    /** Names on the online list, for red outlines. */
    static boolean isSharedEnemy(String name) {
        synchronized (ENEMIES) {
            return ENEMIES.contains(name);
        }
    }

    static void tick(Minecraft client, int tick) {
        if (client.player == null || LSNPlusClient.getApiBaseUrl().isBlank()) return;
        if (tick % 40 == 0) pollChat(client);
        if (tick % 200 == 0) pollEnemies(client);
    }

    private static String baseUrl() {
        String value = LSNPlusClient.getApiBaseUrl();
        while (value.endsWith("/")) value = value.substring(0, value.length() - 1);
        return value;
    }

    private static String clientId(Minecraft client) {
        return client.player == null ? "unknown" : client.player.getUUID().toString();
    }

    private static void sendChat(Minecraft client, String message, int replyTo) {
        if (client.player == null) return;
        String clean = message == null ? "" : message.trim();
        if (clean.isEmpty() || clean.length() > 500) {
            client.player.sendOverlayMessage(Component.literal("Global chat messages must be 1–500 characters."));
            return;
        }
        if (baseUrl().isBlank()) {
            client.player.sendOverlayMessage(Component.literal(
                    "Global chat is not configured yet. Add your Worker URL to config/lsnplus.json."));
            return;
        }

        JsonObject body = new JsonObject();
        body.addProperty("playerUuid", client.player.getUUID().toString());
        body.addProperty("playerName", client.player.getName().getString());
        body.addProperty("body", clean);
        if (replyTo > 0) body.addProperty("replyTo", replyTo);

        post(client, "/api/v1/chat", body, "Global message sent.", true);
    }

    private static void updateEnemy(Minecraft client, String action, String name) {
        if (client.player == null) return;
        String clean = name == null ? "" : name.trim();
        if (!clean.matches("[A-Za-z0-9_]{1,16}")) {
            client.player.sendOverlayMessage(Component.literal("Enter a valid Minecraft player name."));
            return;
        }
        if (baseUrl().isBlank()) {
            client.player.sendOverlayMessage(Component.literal(
                    "Shared enemies are not configured. Add the Worker URL to config/lsnplus.json."));
            return;
        }
        JsonObject body = new JsonObject();
        body.addProperty("action", action);
        body.addProperty("playerName", clean);
        body.addProperty("actor", client.player.getName().getString());
        post(client, "/api/v1/enemies", body,
                action.equals("add") ? "Added " + clean + " to the global enemy list."
                        : "Removed " + clean + " from the global enemy list.", false);
    }

    private static void pollChat(Minecraft client) {
        if (client.player == null || baseUrl().isBlank() || !CHAT_POLLING.compareAndSet(false, true)) return;
        String url = baseUrl() + "/api/v1/chat?after=" + lastMessageId + "&limit=30";
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(8)).header("X-LSN-Client", clientId(client)).GET().build();
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((response, error) -> {
            CHAT_POLLING.set(false);
            if (error != null || response == null || response.statusCode() != 200) return;
            try {
                JsonArray messages = JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonArray("messages");
                for (JsonElement element : messages) {
                    JsonObject item = element.getAsJsonObject();
                    long id = item.get("id").getAsLong();
                    String name = item.get("playerName").getAsString();
                    String body = item.get("body").getAsString();
                    int replyTo = item.has("replyTo") && !item.get("replyTo").isJsonNull()
                            ? item.get("replyTo").getAsInt() : 0;
                    if (id <= lastMessageId) continue;
                    lastMessageId = Math.max(lastMessageId, id);
                    String prefix = replyTo > 0 ? "[LSN Global ↪ #" + replyTo + "] " : "[LSN Global] ";
                    client.execute(() -> {
                        if (client.player != null) client.player.sendSystemMessage(
                                Component.literal(prefix + name + ": " + body));
                    });
                }
                saveLastId();
            } catch (RuntimeException ignored) {
                // Malformed or incompatible service responses are ignored safely.
            }
        });
    }

    private static void pollEnemies(Minecraft client) {
        if (client.player == null || baseUrl().isBlank() || !ENEMY_POLLING.compareAndSet(false, true)) return;
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl() + "/api/v1/enemies"))
                .timeout(Duration.ofSeconds(8)).header("X-LSN-Client", clientId(client)).GET().build();
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((response, error) -> {
            ENEMY_POLLING.set(false);
            if (error != null || response == null || response.statusCode() != 200) return;
            try {
                JsonArray names = JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonArray("enemies");
                synchronized (ENEMIES) {
                    ENEMIES.clear();
                    for (JsonElement value : names) ENEMIES.add(value.getAsString());
                }
            } catch (RuntimeException ignored) { }
        });
    }

    private static void post(Minecraft client, String path, JsonObject body, String success, boolean isChat) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl() + path))
                .timeout(Duration.ofSeconds(8))
                .header("Content-Type", "application/json")
                .header("X-LSN-Client", clientId(client))
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body))).build();
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((response, error) -> {
            client.execute(() -> {
                if (client.player == null) return;
                if (error == null && response != null && response.statusCode() >= 200 && response.statusCode() < 300) {
                    client.player.sendOverlayMessage(Component.literal(success));
                    if (!isChat) pollEnemies(client);
                } else {
                    String reason = response == null ? "network error" : "service returned HTTP " + response.statusCode();
                    client.player.sendOverlayMessage(Component.literal("LSN+ online service unavailable (" + reason + ")."));
                }
            });
        });
    }

    private static long loadLastId() {
        try {
            if (Files.exists(LAST_ID_FILE)) return Long.parseLong(Files.readString(LAST_ID_FILE).trim());
        } catch (Exception ignored) { }
        return 0L;
    }

    private static void saveLastId() {
        try {
            Files.createDirectories(LAST_ID_FILE.getParent());
            Files.writeString(LAST_ID_FILE, Long.toString(lastMessageId));
        } catch (IOException ignored) { }
    }
}
