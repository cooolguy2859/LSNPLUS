package dev.cannonlines;

import java.util.Locale;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Sends /joinlifesteal when Lifesteal has put the player back in a hub. The hub is recognised by
 * the server name under the tab list, for example "Online: 1062 | hub-gkh4h".
 */
public final class HubJoin {
    private static final Pattern HUB = Pattern.compile("\\bhub-[a-z0-9]+\\b");
    private static final int FIRST_DELAY = 60;
    private static final int RETRY_DELAY = 300;
    private static final int MAX_TRIES = 5;

    private static String footer = "";
    private static int wait = FIRST_DELAY;
    private static int tries;

    private HubJoin() {}

    /** The text under the tab list changed, or a new server was joined (null). */
    public static void footer(Component text) {
        footer = text == null ? "" : text.getString();
    }

    private static final Pattern SERVER = Pattern.compile("\\|\\s*([a-z0-9_-]+)\\s*$", Pattern.MULTILINE);

    /** The sub-server under the tab list, such as "alcatraz", or an empty string. */
    static String serverName() {
        var match = SERVER.matcher(footer.replaceAll("\\u00a7.", "").toLowerCase(Locale.ROOT));
        return match.find() ? match.group(1) : "";
    }

    static boolean isHub(String text) {
        return HUB.matcher(text.replaceAll("\u00a7.", "").toLowerCase(Locale.ROOT)).find();
    }

    public static boolean isEnabled() { return Settings.bool("hub.autojoin", true); }
    public static void setEnabled(boolean value) { Settings.set("hub.autojoin", value); }

    static void tick(Minecraft client) {
        if (!isEnabled() || client.player == null || client.getCurrentServer() == null
                || !client.getCurrentServer().ip.toLowerCase(Locale.ROOT).contains("lifesteal") || !isHub(footer)) {
            wait = FIRST_DELAY;
            if (!isHub(footer)) tries = 0;
            return;
        }
        if (tries >= MAX_TRIES || --wait > 0) return;
        tries++;
        wait = RETRY_DELAY;
        client.player.connection.sendCommand("joinlifesteal");
        client.player.displayClientMessage(Component.literal("LSN+: in a hub, sent /joinlifesteal"), true);
    }
}
