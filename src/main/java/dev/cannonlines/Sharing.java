package dev.cannonlines;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * Pings and player marks shared with everyone who has LSN+ on the same server. Both travel through
 * one room of the relay, so each player polls only once every two seconds. A mark is a ping whose
 * dimension field reads "mark|name", and "unmark|name" takes it back.
 */
public final class Sharing {
    private static final String API = "https://cannonlines-party.firewolfjm10.workers.dev";
    /** The party everyone is in unless they join another with /cannonparty. */
    private static final String EVERYONE = "lsnplus-global";
    private static final Path PARTY_FILE = FabricLoader.getInstance().getConfigDir().resolve("lsnplus-party.txt");
    private static final long LIFETIME_MS = 20_000L;
    private static final int POLL_TICKS = 40;
    private static final int MARK_REFRESH_TICKS = 160;

    record Ping(String player, String dimension, Vec3 position, long expires) {}
    private record Mark(String target, long created, long expires) {}

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final AtomicBoolean polling = new AtomicBoolean();
    private volatile Map<String, Ping> pings = Map.of();
    private static volatile Map<String, Mark> marks = Map.of();
    private String server = "";
    private String joined = "";
    private String marked;
    private int ticks;
    private int markTicks;

    private static String room = savedRoom();

    private static String savedRoom() {
        try {
            if (Files.exists(PARTY_FILE)) {
                String code = Files.readString(PARTY_FILE).trim();
                if (code.matches("[A-Za-z0-9_-]{3,24}")) return code;
            }
        } catch (IOException ignored) {
        }
        return EVERYONE;
    }

    /** Joins a private party, or the one for everyone when the code is null. False if the code is bad. */
    static boolean join(String code) {
        if (code != null && !code.matches("[A-Za-z0-9_-]{3,24}")) return false;
        room = code == null ? EVERYONE : code;
        try {
            if (code == null) {
                Files.deleteIfExists(PARTY_FILE);
            } else {
                Files.createDirectories(PARTY_FILE.getParent());
                Files.writeString(PARTY_FILE, code);
            }
        } catch (IOException ignored) {
        }
        return true;
    }

    static String status() {
        return room.equals(EVERYONE) ? "with everyone on LSN+" : "in private party " + room;
    }

    public static boolean isEnabled() { return Settings.bool("share.on", true); }
    public static void setEnabled(boolean value) {
        Settings.set("share.on", value);
        if (!value) marks = Map.of();
    }

    /** Whether another LSN+ user currently has this player marked. */
    static boolean isMarked(String name) {
        long now = System.currentTimeMillis();
        for (Mark mark : marks.values()) {
            if (mark.expires > now && mark.target.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    /** The server and, on a network such as Lifesteal, the sub-server named under the tab list. */
    private static String serverKey(Minecraft client) {
        if (client.getCurrentServer() == null) return null;
        String ip = client.getCurrentServer().ip.toLowerCase(Locale.ROOT);
        if (ip.contains("lifesteal")) ip = "lifesteal";
        String sub = HubJoin.serverName();
        return sub.isEmpty() ? ip : ip + "/" + sub;
    }

    void sendPing(Minecraft client, Vec3 position) {
        post(client, client.level.dimension().identifier().toString(), position);
    }

    void tick(Minecraft client, String markedName) {
        String current = serverKey(client);
        if (!isEnabled() || current == null) {
            pings = Map.of();
            marks = Map.of();
            marked = null;
            return;
        }
        // A change of server or of party both start afresh.
        if (!(room + "@" + current).equals(joined)) {
            joined = room + "@" + current;
            server = current;
            pings = Map.of();
            marks = Map.of();
            marked = null;
        }
        if (markedName != null && (!markedName.equals(marked) || ++markTicks >= MARK_REFRESH_TICKS)) {
            post(client, "mark|" + markedName, Vec3.ZERO);
            markTicks = 0;
        } else if (markedName == null && marked != null) {
            post(client, "unmark|" + marked, Vec3.ZERO);
        }
        marked = markedName;
        if (++ticks >= POLL_TICKS) {
            ticks = 0;
            poll(client);
        }
    }

    /** Other players' unexpired pings in the current dimension. */
    List<Ping> visiblePings(Minecraft client) {
        List<Ping> visible = new ArrayList<>();
        long now = System.currentTimeMillis();
        String dimension = client.level.dimension().identifier().toString();
        for (Ping ping : pings.values()) {
            if (ping.expires > now && ping.dimension.equals(dimension)) visible.add(ping);
        }
        return visible;
    }

    private void poll(Minecraft client) {
        if (!polling.compareAndSet(false, true)) return;
        String own = client.player.getName().getString();
        String asked = joined;
        HttpRequest request = HttpRequest.newBuilder(uri("/party/state", server)).timeout(Duration.ofSeconds(5)).GET().build();
        http.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((response, error) -> {
            polling.set(false);
            if (error != null || response == null || response.statusCode() != 200) return;
            try {
                String body = response.body();
                client.execute(() -> receive(client, own, asked, body));
            } catch (RuntimeException ignored) {
            }
        });
    }

    private void receive(Minecraft client, String own, String asked, String body) {
        if (!asked.equals(joined) || !isEnabled()) return;
        try {
            JsonObject root = JsonParser.parseString(body).getAsJsonObject();
            long serverTime = root.get("serverTime").getAsLong();
            Map<String, Ping> nextPings = new HashMap<>();
            Map<String, Mark> nextMarks = new HashMap<>();
            for (JsonElement element : root.getAsJsonArray("pings")) {
                JsonObject obj = element.getAsJsonObject();
                String player = obj.get("player").getAsString();
                if (player.equalsIgnoreCase(own)) continue;
                long created = obj.get("createdAt").getAsLong();
                // Timed by the relay's clock, so a wrong clock on this computer does not matter.
                long expires = System.currentTimeMillis() + LIFETIME_MS - (serverTime - created);
                String dimension = obj.get("dimension").getAsString();
                if (dimension.startsWith("mark|") || dimension.startsWith("unmark|")) {
                    Mark previous = nextMarks.get(player);
                    if (previous != null && previous.created > created) continue;
                    String target = dimension.startsWith("mark|") ? dimension.substring(5) : "";
                    nextMarks.put(player, new Mark(target, created, expires));
                    continue;
                }
                String id = obj.get("id").getAsString();
                Vec3 position = new Vec3(obj.get("x").getAsDouble(), obj.get("y").getAsDouble(), obj.get("z").getAsDouble());
                nextPings.put(id, new Ping(player, dimension, position, expires));
                if (!pings.containsKey(id) && client.player != null) {
                    client.player.sendOverlayMessage(Component.literal(player + " placed a ping."));
                }
            }
            pings = nextPings;
            marks = nextMarks;
        } catch (RuntimeException ignored) {
        }
    }

    private void post(Minecraft client, String dimension, Vec3 position) {
        String current = serverKey(client);
        if (!isEnabled() || current == null || client.player == null) return;
        JsonObject body = new JsonObject();
        body.addProperty("player", client.player.getName().getString());
        body.addProperty("dimension", dimension);
        body.addProperty("x", position.x);
        body.addProperty("y", position.y);
        body.addProperty("z", position.z);
        HttpRequest request = HttpRequest.newBuilder(uri("/party/ping", current))
            .timeout(Duration.ofSeconds(5))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build();
        http.sendAsync(request, HttpResponse.BodyHandlers.discarding());
    }

    private static URI uri(String path, String server) {
        return URI.create(API + path + "?code=" + room + "&server=" + URLEncoder.encode(server, StandardCharsets.UTF_8));
    }
}
