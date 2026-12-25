package dev.cannonlines;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;

/**
 * The one connection to the LSN+ live service. Nothing is polled: the service pushes enemy list
 * changes, pings, marks and chat, and the mod sends a message only when something changes.
 */
public final class Live {
    private static final String ADDRESS = "wss://lsnplus-live.firewolfjm10.workers.dev/ws";
    private static final int PING_TICKS = 800;
    private static final int FIRST_RETRY = 100;
    private static final int MAX_RETRY = 6000;

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static final Map<String, Consumer<JsonObject>> HANDLERS = new HashMap<>();
    private static Supplier<Long> lastChatId = () -> 0L;

    private static volatile WebSocket socket;
    private static volatile int generation;
    private static boolean connecting;
    private static CompletableFuture<?> outgoing = CompletableFuture.completedFuture(null);
    private static String address = "";
    private static String room = "";
    private static int retryDelay = FIRST_RETRY;
    private static int wait;
    private static int ticks;

    private Live() {}

    /** Called on the client thread for each message of this type. */
    public static void on(String type, Consumer<JsonObject> handler) {
        HANDLERS.put(type, handler);
    }

    public static void chatSince(Supplier<Long> supplier) {
        lastChatId = supplier;
    }

    /** The system property is for tests, which must never reach the real service. */
    private static String configuredAddress() {
        return System.getProperty("lsnplus.live", ADDRESS);
    }

    public static boolean isConfigured() {
        return !configuredAddress().isBlank();
    }

    public static boolean isConnected() {
        return socket != null;
    }

    /** Sends now, or returns false when there is no connection. */
    public static synchronized boolean send(JsonObject message) {
        WebSocket target = socket;
        if (target == null) return false;
        String text = message.toString();
        // A WebSocket accepts one message at a time, so each waits for the one before it.
        outgoing = outgoing.handle((ignored, error) -> null)
            .thenCompose(ignored -> target.sendText(text, true));
        return true;
    }

    /** Drops the connection; the next tick opens a new one. */
    public static synchronized void reconnect() {
        generation++;
        connecting = false;
        WebSocket old = socket;
        socket = null;
        room = "";
        wait = 0;
        if (old != null) old.abort();
    }

    static void register(Supplier<Boolean> enabled) {
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick(client, enabled.get()));
    }

    private static void tick(Minecraft client, boolean enabled) {
        String wanted = enabled && client.player != null ? configuredAddress() : "";
        if (!wanted.equals(address)) {
            address = wanted;
            retryDelay = FIRST_RETRY;
            reconnect();
        }
        if (address.isBlank()) return;
        String here = Sharing.roomAndServer(client);
        if (socket == null) {
            if (!connecting && --wait <= 0) connect(client, here);
            return;
        }
        if (!here.equals(room)) {
            room = here;
            JsonObject join = new JsonObject();
            join.addProperty("t", "join");
            join.addProperty("party", Sharing.party());
            join.addProperty("server", Sharing.serverKey(client));
            send(join);
        }
        if (++ticks >= PING_TICKS) {
            ticks = 0;
            keepAlive();
        }
    }

    /** Protocol pings stop idle connections being dropped, and are not billed. */
    private static synchronized void keepAlive() {
        WebSocket target = socket;
        if (target == null) return;
        outgoing = outgoing.handle((ignored, error) -> null)
            .thenCompose(ignored -> target.sendPing(java.nio.ByteBuffer.allocate(0)));
    }

    private static synchronized void connect(Minecraft client, String here) {
        connecting = true;
        room = here;
        int mine = ++generation;
        String url = address + "?name=" + encode(client.player.getName().getString())
            + "&party=" + encode(Sharing.party()) + "&server=" + encode(Sharing.serverKey(client))
            + "&after=" + lastChatId.get();
        HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(8))
            .buildAsync(URI.create(url), new Listener(mine))
            .whenComplete((opened, error) -> {
                if (error != null) lost(mine);
            });
    }

    private static synchronized void opened(int mine, WebSocket opened) {
        if (mine != generation) {
            opened.abort();
            return;
        }
        socket = opened;
        connecting = false;
        retryDelay = FIRST_RETRY;
    }

    /** Waits longer after each failure, so an outage costs very few attempts. */
    private static synchronized void lost(int mine) {
        if (mine != generation) return;
        generation++;
        socket = null;
        connecting = false;
        wait = retryDelay;
        retryDelay = Math.min(MAX_RETRY, retryDelay * 2);
    }

    private static void receive(int mine, String text) {
        Minecraft client = Minecraft.getInstance();
        client.execute(() -> {
            if (mine != generation) return;
            try {
                JsonObject message = JsonParser.parseString(text).getAsJsonObject();
                Consumer<JsonObject> handler = HANDLERS.get(message.get("t").getAsString());
                if (handler != null) handler.accept(message);
            } catch (RuntimeException e) {
                System.err.println("[LSN+] Ignored a message from the live service: " + e.getMessage());
            }
        });
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static final class Listener implements WebSocket.Listener {
        private final int mine;
        private final StringBuilder text = new StringBuilder();

        Listener(int mine) {
            this.mine = mine;
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            opened(mine, webSocket);
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            text.append(data);
            if (last) {
                receive(mine, text.toString());
                text.setLength(0);
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int status, String reason) {
            lost(mine);
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            lost(mine);
        }
    }
}
