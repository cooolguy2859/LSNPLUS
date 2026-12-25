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
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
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
    /** A copy of the shared list and the changes not uploaded yet, so neither is lost on restart. */
    private static final Path CACHE_FILE = net.fabricmc.loader.api.FabricLoader.getInstance()
            .getConfigDir().resolve("lsnplus-shared-enemies.json");
    /** Name to "add" or "remove"; only the latest change to a name matters. Guarded by ENEMIES. */
    private static final Map<String, String> PENDING = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private static final AtomicBoolean UPLOADING = new AtomicBoolean();
    private static long lastMessageId = loadLastId();

    static {
        loadCache();
    }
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

        });
    }

    /** Names on the online list, for red outlines. */
    static boolean isSharedEnemy(String name) {
        synchronized (ENEMIES) {
            return ENEMIES.contains(name);
        }
    }

    static Set<String> enemies() {
        synchronized (ENEMIES) {
            return new TreeSet<>(ENEMIES);
        }
    }

    static void tick(Minecraft client, int tick) {
        if (client.player == null || LSNPlusClient.getApiBaseUrl().isBlank()) return;
        // Kept slow on purpose: every request counts against the service's daily limit.
        if (tick % 200 == 0) pollChat(client);
        if (tick % 600 == 0) {
            upload(client);
            pollEnemies(client);
        }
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

        post(client, "/api/v1/chat", body, "Global message sent.");
    }

    static void updateEnemy(Minecraft client, String action, String name) {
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
        synchronized (ENEMIES) {
            PENDING.put(clean, action);
            applyPending();
            saveCache();
        }
        client.player.sendOverlayMessage(Component.literal(action.equals("add")
                ? "Adding " + clean + " to the shared enemy list..."
                : "Removing " + clean + " from the shared enemy list..."));
        upload(client);
    }

    /** Sends the oldest waiting change, then the next. A failure leaves it for a later try. */
    private static void upload(Minecraft client) {
        if (client.player == null || baseUrl().isBlank()) return;
        String name;
        String action;
        synchronized (ENEMIES) {
            if (PENDING.isEmpty() || !UPLOADING.compareAndSet(false, true)) return;
            Map.Entry<String, String> next = PENDING.entrySet().iterator().next();
            name = next.getKey();
            action = next.getValue();
        }
        JsonObject body = new JsonObject();
        body.addProperty("action", action);
        body.addProperty("playerName", name);
        body.addProperty("actor", client.player.getName().getString());
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl() + "/api/v1/enemies"))
                .timeout(Duration.ofSeconds(8))
                .header("Content-Type", "application/json")
                .header("X-LSN-Client", clientId(client))
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body))).build();
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((response, error) -> {
            int status = error == null && response != null ? response.statusCode() : 0;
            boolean sent = status >= 200 && status < 300;
            // A rejected request (not a rate limit) would be rejected forever.
            boolean rejected = status == 400;
            synchronized (ENEMIES) {
                if (sent || rejected) {
                    PENDING.remove(name, action);
                    saveCache();
                }
            }
            UPLOADING.set(false);
            client.execute(() -> {
                if (client.player == null) return;
                if (sent) {
                    client.player.sendOverlayMessage(Component.literal(
                            (action.equals("add") ? "Shared: added " : "Shared: removed ") + name));
                    upload(client);
                } else if (!rejected) {
                    client.player.sendOverlayMessage(Component.literal(
                            "Service unavailable. " + name + " is saved and will be shared later."));
                }
            });
        });
    }

    /** Shows waiting changes on this computer before the service has them. Caller holds ENEMIES. */
    private static void applyPending() {
        PENDING.forEach((name, action) -> {
            if (action.equals("add")) ENEMIES.add(name);
            else ENEMIES.remove(name);
        });
    }

    private static void loadCache() {
        try {
            if (!Files.exists(CACHE_FILE)) return;
            JsonObject root = JsonParser.parseString(Files.readString(CACHE_FILE)).getAsJsonObject();
            synchronized (ENEMIES) {
                for (JsonElement name : root.getAsJsonArray("names")) ENEMIES.add(name.getAsString());
                root.getAsJsonObject("pending").entrySet()
                        .forEach(entry -> PENDING.put(entry.getKey(), entry.getValue().getAsString()));
                applyPending();
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("[LSN+] Could not load the shared enemy copy: " + e.getMessage());
        }
    }

    /** Caller holds ENEMIES. */
    private static void saveCache() {
        JsonObject root = new JsonObject();
        JsonArray names = new JsonArray();
        ENEMIES.forEach(names::add);
        JsonObject pending = new JsonObject();
        PENDING.forEach(pending::addProperty);
        root.add("names", names);
        root.add("pending", pending);
        try {
            Files.createDirectories(CACHE_FILE.getParent());
            Files.writeString(CACHE_FILE, GSON.toJson(root));
        } catch (IOException e) {
            System.err.println("[LSN+] Could not save the shared enemy copy: " + e.getMessage());
        }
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
                    applyPending();
                    saveCache();
                }
            } catch (RuntimeException ignored) { }
        });
    }

    private static void post(Minecraft client, String path, JsonObject body, String success) {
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
