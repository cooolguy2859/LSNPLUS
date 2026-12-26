package dev.cannonlines;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/** Pings and player marks shared with everyone in the same party on the same server. */
public final class Sharing {
    /** The party everyone is in unless they join another with /cannonparty. */
    private static final String EVERYONE = "lsnplus-global";
    private static final Path PARTY_FILE = FabricLoader.getInstance().getConfigDir().resolve("lsnplus-party.txt");
    private static final long LIFETIME_MS = 20_000L;

    record Ping(String player, String dimension, Vec3 position, long expires) {}

    private static final List<Ping> PINGS = new ArrayList<>();
    /** Who marked whom. */
    private static final Map<String, String> MARKS = new ConcurrentHashMap<>();
    private static String party = savedParty();
    /** The mark the service has been told about. */
    private static String sentMark;
    private static String sentWhere = "";

    Sharing() {}

    static void register() {
        Live.on("ping", Sharing::receivePing);
        Live.on("mark", message -> {
            String player = message.get("player").getAsString();
            String target = message.get("target").getAsString();
            if (target.isEmpty() || !isEnabled()) MARKS.remove(player);
            else MARKS.put(player, target);
        });
    }

    private static String savedParty() {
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
        party = code == null ? EVERYONE : code;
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
        return party.equals(EVERYONE) ? "with everyone on LSN+" : "in private party " + party;
    }

    static String party() {
        return party;
    }

    public static boolean isEnabled() { return Settings.bool("share.on", true); }
    public static void setEnabled(boolean value) {
        Settings.set("share.on", value);
        if (!value) {
            MARKS.clear();
            PINGS.clear();
        }
    }

    /** Whether another LSN+ user currently has this player marked. */
    static boolean isMarked(String name) {
        for (String target : MARKS.values()) {
            if (target.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    /** The server and, on a network such as Lifesteal, the sub-server named under the tab list. */
    static String serverKey(Minecraft client) {
        if (client.getCurrentServer() == null) return System.getProperty("lsnplus.server", "singleplayer");
        String ip = client.getCurrentServer().ip.toLowerCase(Locale.ROOT);
        if (ip.contains("lifesteal")) ip = "lifesteal";
        String sub = HubJoin.serverName();
        return sub.isEmpty() ? ip : ip + "/" + sub;
    }

    static String roomAndServer(Minecraft client) {
        return party + "@" + serverKey(client);
    }

    /** There is nobody to share with in singleplayer, so nothing is sent from there. */
    private static boolean shares(Minecraft client) {
        return isEnabled() && !serverKey(client).equals("singleplayer");
    }

    void sendPing(Minecraft client, Vec3 position) {
        if (!shares(client)) return;
        JsonObject message = new JsonObject();
        message.addProperty("t", "ping");
        message.addProperty("dim", client.level.dimension().identifier().toString());
        message.addProperty("x", position.x);
        message.addProperty("y", position.y);
        message.addProperty("z", position.z);
        if (!Live.send(message)) client.player.displayClientMessage(Component.literal("Ping not shared: LSN+ is offline."), true);
    }

    /** Forgets what belonged to the last server or party, then tells the service of a changed mark. */
    void tick(Minecraft client, String markedName) {
        String where = Live.isConnected() ? roomAndServer(client) : "";
        if (!where.equals(sentWhere)) {
            sentWhere = where;
            sentMark = null;
            MARKS.clear();
            PINGS.clear();
            return; // the join message goes first, and the new room's marks follow it
        }
        String mark = shares(client) ? markedName : null;
        if (where.isEmpty() || java.util.Objects.equals(mark, sentMark)) return;
        JsonObject message = new JsonObject();
        message.addProperty("t", "mark");
        message.addProperty("target", mark == null ? "" : mark);
        if (Live.send(message)) sentMark = mark;
    }

    private static void receivePing(JsonObject message) {
        Minecraft client = Minecraft.getInstance();
        if (!isEnabled() || client.player == null) return;
        String player = message.get("player").getAsString();
        Vec3 position = new Vec3(message.get("x").getAsDouble(), message.get("y").getAsDouble(), message.get("z").getAsDouble());
        PINGS.removeIf(ping -> ping.player.equals(player));
        PINGS.add(new Ping(player, message.get("dim").getAsString(), position, System.currentTimeMillis() + LIFETIME_MS));
        client.player.displayClientMessage(Component.literal(player + " placed a ping."), true);
        Sounds.ping();
    }

    /** Other players' unexpired pings in the current dimension. */
    List<Ping> visiblePings(Minecraft client) {
        long now = System.currentTimeMillis();
        PINGS.removeIf(ping -> ping.expires <= now);
        String dimension = client.level.dimension().identifier().toString();
        return PINGS.stream().filter(ping -> ping.dimension.equals(dimension)).toList();
    }
}
