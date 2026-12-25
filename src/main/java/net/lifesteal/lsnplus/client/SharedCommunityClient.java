package net.lifesteal.lsnplus.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.cannonlines.Live;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Shared chat and the shared enemy list, over the live service in /backend/live. */
final class SharedCommunityClient {
    private static final Gson GSON = new GsonBuilder().create();
    private static final Path LAST_ID_FILE = net.fabricmc.loader.api.FabricLoader.getInstance()
            .getConfigDir().resolve("lsnplus-last-chat-id.txt");
    private static final Set<String> ENEMIES = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    /** A copy of the shared list and the changes not uploaded yet, so neither is lost on restart. */
    private static final Path CACHE_FILE = net.fabricmc.loader.api.FabricLoader.getInstance()
            .getConfigDir().resolve("lsnplus-shared-enemies.json");
    /** Name to "add" or "remove"; only the latest change to a name matters. Guarded by ENEMIES. */
    private static final Map<String, String> PENDING = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    /** One change is with the service and unanswered. Guarded by ENEMIES. */
    private static boolean uploading;
    private static long lastMessageId = loadLastId();

    static {
        loadCache();
    }
    private static boolean commandsRegistered;

    private SharedCommunityClient() { }

    static void initialize() {
        if (commandsRegistered) return;
        commandsRegistered = true;
        Live.chatSince(() -> lastMessageId);
        Live.on("hello", message -> {
            replaceEnemies(message);
            showChat(message);
            synchronized (ENEMIES) {
                uploading = false; // anything unanswered on the old connection is sent again
            }
            upload();
        });
        Live.on("enemies", SharedCommunityClient::replaceEnemies);
        Live.on("chat", SharedCommunityClient::showChat);
        Live.on("saved", SharedCommunityClient::saved);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommandManager.literal("lsnchat")
                    .then(ClientCommandManager.literal("history").executes(context -> {
                        lastMessageId = 0;
                        saveLastId();
                        Live.reconnect(); // the service sends recent chat on connecting
                        context.getSource().sendFeedback(Component.literal("Loading recent LSN+ global chat..."));
                        return 1;
                    }))
                    .then(ClientCommandManager.literal("reply")
                            .then(ClientCommandManager.argument("id", IntegerArgumentType.integer(1))
                                    .then(ClientCommandManager.argument("message", StringArgumentType.greedyString())
                                            .executes(context -> {
                                                sendChat(Minecraft.getInstance(),
                                                        StringArgumentType.getString(context, "message"),
                                                        IntegerArgumentType.getInteger(context, "id"));
                                                return 1;
                                            }))))
                    .then(ClientCommandManager.argument("message", StringArgumentType.greedyString()).executes(context -> {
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

    private static void sendChat(Minecraft client, String message, int replyTo) {
        if (client.player == null) return;
        String clean = message == null ? "" : message.trim();
        if (clean.isEmpty() || clean.length() > 500) {
            client.player.displayClientMessage(Component.literal("Global chat messages must be 1\u2013500 characters."), true);
            return;
        }
        JsonObject body = new JsonObject();
        body.addProperty("t", "chat");
        body.addProperty("uuid", client.player.getUUID().toString());
        body.addProperty("body", clean);
        if (replyTo > 0) body.addProperty("replyTo", replyTo);
        if (!Live.send(body)) {
            client.player.displayClientMessage(Component.literal("LSN+ online service unavailable. Message not sent."), true);
        }
    }

    static void updateEnemy(Minecraft client, String action, String name) {
        if (client.player == null) return;
        String clean = name == null ? "" : name.trim();
        if (!clean.matches("[A-Za-z0-9_]{1,16}")) {
            client.player.displayClientMessage(Component.literal("Enter a valid Minecraft player name."), true);
            return;
        }
        synchronized (ENEMIES) {
            PENDING.put(clean, action);
            applyPending();
            saveCache();
        }
        if (Live.isConnected()) {
            upload();
        } else {
            client.player.displayClientMessage(Component.literal(
                    "Service unavailable. " + clean + " is saved and will be shared later."), true);
        }
    }

    /** Sends the oldest waiting change; the service's answer sends the next. */
    private static void upload() {
        synchronized (ENEMIES) {
            if (uploading || PENDING.isEmpty()) return;
            Map.Entry<String, String> next = PENDING.entrySet().iterator().next();
            JsonObject body = new JsonObject();
            body.addProperty("t", "enemy");
            body.addProperty("action", next.getValue());
            body.addProperty("name", next.getKey());
            uploading = Live.send(body);
        }
    }

    private static void saved(JsonObject message) {
        String name = message.get("name").getAsString();
        String action = message.get("action").getAsString();
        synchronized (ENEMIES) {
            PENDING.remove(name, action);
            uploading = false;
            saveCache();
        }
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) {
            client.player.displayClientMessage(Component.literal(
                    (action.equals("add") ? "Shared: added " : "Shared: removed ") + name), true);
        }
        upload();
    }

    private static void replaceEnemies(JsonObject message) {
        synchronized (ENEMIES) {
            ENEMIES.clear();
            for (JsonElement value : message.getAsJsonArray("enemies")) ENEMIES.add(value.getAsString());
            applyPending();
            saveCache();
        }
    }

    private static void showChat(JsonObject message) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;
        for (JsonElement element : message.getAsJsonArray("chat")) {
            JsonObject item = element.getAsJsonObject();
            long id = item.get("id").getAsLong();
            if (id <= lastMessageId) continue;
            lastMessageId = id;
            int replyTo = item.has("replyTo") && !item.get("replyTo").isJsonNull() ? item.get("replyTo").getAsInt() : 0;
            String prefix = replyTo > 0 ? "[LSN Global \u21aa #" + replyTo + "] " : "[LSN Global] ";
            client.player.displayClientMessage(Component.literal(
                    prefix + item.get("player").getAsString() + ": " + item.get("body").getAsString()), false);
        }
        saveLastId();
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
