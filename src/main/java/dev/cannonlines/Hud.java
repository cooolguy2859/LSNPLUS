package dev.cannonlines;

import net.lifesteal.lsnplus.client.LSNPlusClient;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/** The two movable, resizable panels: the enemy list and the alerts. */
final class Hud {
    /** The one "LSN+" section under Options, Controls, Key Binds. */
    static final KeyMapping.Category KEY_CATEGORY =
        KeyMapping.Category.register(Identifier.fromNamespaceAndPath("lsnplus", "main"));
    static final int MIN_SCALE = 50;
    static final int MAX_SCALE = 300;
    private static final int ENEMY_WIDTH = 150;
    private static final int MAX_ROWS = 8;

    /** One line of the alerts panel. */
    record Row(String text, int color) {}

    /** Screen rectangle of a drawn panel, in GUI pixels. */
    record Bounds(int x, int y, int width, int height) {
        boolean contains(double px, double py) {
            return px >= x && px <= x + width && py >= y && py <= y + height;
        }
    }

    enum Panel {
        ENEMY("enemy", "Enemy list", 100),
        ALERTS("alert", "Alerts", 100);

        final String key;
        final String title;
        private final int defaultScale;

        Panel(String key, String title, int defaultScale) {
            this.key = key;
            this.title = title;
            this.defaultScale = defaultScale;
        }

        boolean on() { return Settings.bool(key + ".on", true); }
        void setOn(boolean on) { Settings.set(key + ".on", on); }
        int scale() { return (int) Settings.number(key + ".scale", defaultScale); }
        void setScale(int scale) { Settings.set(key + ".scale", Mth.clamp(scale, MIN_SCALE, MAX_SCALE)); }
        void reset() { Settings.remove(key + ".x", key + ".y", key + ".scale"); }

        /*
         * The saved point is the enemy list's top-left corner, or the alerts' bottom-right corner
         * so that new alerts stack upward. It is a fraction of the screen, so it survives resizing.
         */
        int anchorX(int screen) {
            double saved = Settings.number(key + ".x", -1);
            if (saved >= 0) return (int) Math.round(saved * screen);
            return this == ENEMY ? 8 : screen / 2 + 91;
        }

        int anchorY(int screen) {
            double saved = Settings.number(key + ".y", -1);
            if (saved >= 0) return (int) Math.round(saved * screen);
            return this == ENEMY ? 8 : screen - 51;
        }

        void moveTo(int x, int y, int screenWidth, int screenHeight) {
            Settings.set(key + ".x", Mth.clamp(x, 0, screenWidth) / (double) screenWidth);
            Settings.set(key + ".y", Mth.clamp(y, 0, screenHeight) / (double) screenHeight);
        }
    }

    private static Supplier<List<Row>> extraAlerts = List::of;
    private static boolean openEditor;
    private static BooleanSupplier detection = () -> false;
    /** When each kind of alert was last on screen, so that the bell only rings for a new one. */
    private static final Map<String, Long> SEEN = new HashMap<>();
    private static int ticks;
    /** When each alert now on screen appeared, for its slide-in. */
    private static final Map<String, Long> APPEARED = new HashMap<>();
    /** Enemies already announced as online. */
    private static final Set<String> HERE = new HashSet<>();

    private Hud() {}

    static void register(BooleanSupplier detectionAllowed, Supplier<List<Row>> extra) {
        extraAlerts = extra;
        detection = detectionAllowed;
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("cannonlines", "enemy_hud"), (graphics, delta) -> {
            Minecraft client = Minecraft.getInstance();
            if (!LSNPlusClient.isEnabled() || editing(client) || !Panel.ENEMY.on() || client.player == null || EnemyList.all().isEmpty()) return;
            drawEnemies(graphics, client, false);
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("cannonlines", "alerts"), (graphics, delta) -> {
            Minecraft client = Minecraft.getInstance();
            if (!LSNPlusClient.isEnabled() || editing(client) || !Panel.ALERTS.on() || client.player == null || client.level == null) return;
            List<Row> rows = alertRows(client, detectionAllowed);
            if (!rows.isEmpty()) drawAlerts(graphics, client.font, rows);
        });
    }

    static List<Row> alertRows(Minecraft client, BooleanSupplier detectionAllowed) {
        List<Row> rows = new ArrayList<>(extraAlerts.get());
        if (detectionAllowed.getAsBoolean()) rows.addAll(Detection.rows(client));
        return rows;
    }

    private static boolean editing(Minecraft client) {
        return client.gui.screen() instanceof HudEditorScreen;
    }

    /** Commands run while chat is open, so the editor opens on a later tick. */
    static void openEditorSoon() { openEditor = true; }

    private static void ring(Minecraft client) {
        ticks++;
        if (!LSNPlusClient.isEnabled() || !Panel.ALERTS.on() || client.player == null || client.level == null) return;
        for (Row row : alertRows(client, detection)) {
            String kind = kind(row.text());
            Long last = SEEN.put(kind, (long) ticks);
            if (last == null || ticks - last > 200) {
                APPEARED.put(kind, System.nanoTime());
                Sounds.alert(kind);
            }
        }
    }

    /** "Cannon x2 \u2022 6 blocks" and "Cannon \u2022 9 blocks" are the same kind. */
    private static String kind(String text) {
        return text.split(" \u2022 ")[0].replaceAll(" x\\d+$", "").replaceAll(" \u00d7\\d+$", "");
    }

    /** Says so, with a sound, when someone on the enemy list comes online. */
    private static void announce(Minecraft client) {
        if (client.getConnection() == null || client.player == null) {
            HERE.clear();
            return;
        }
        if (ticks % 20 != 0 || !LSNPlusClient.isEnabled() || !Sounds.enemyOnlineOn()) return;
        Set<String> online = EnemyList.online(client);
        List<String> arrived = new ArrayList<>();
        for (String name : EnemyList.all()) {
            String lower = name.toLowerCase(Locale.ROOT);
            if (!online.contains(lower)) HERE.remove(lower);
            else if (HERE.add(lower)) arrived.add(name);
        }
        if (arrived.isEmpty()) return;
        client.player.sendOverlayMessage(Component.literal("\u26a0 Enemy online: " + String.join(", ", arrived)));
        Sounds.enemyOnline();
    }

    static void tick(Minecraft client) {
        ring(client);
        announce(client);
        if (openEditor && client.gui.screen() == null) {
            openEditor = false;
            client.gui.setScreen(new HudEditorScreen());
        }
    }

    static Bounds draw(Panel panel, GuiGraphicsExtractor graphics, Minecraft client) {
        if (panel == Panel.ENEMY) return drawEnemies(graphics, client, true);
        return drawAlerts(graphics, client.font, List.of(
            new Row("Cannon \u2022 24 blocks", 0xFFFFFFFF), new Row("Raid TNT \u2022 12 blocks", 0xFFFF5555)));
    }

    private static Bounds drawEnemies(GuiGraphicsExtractor graphics, Minecraft client, boolean preview) {
        Set<String> online = EnemyList.online(client);
        List<String> names = EnemyList.sorted(online);
        if (preview && names.isEmpty()) names = List.of("EnemyPlayer1", "EnemyPlayer2");
        int onlineCount = 0;
        for (String name : names) if (online.contains(name.toLowerCase(Locale.ROOT))) onlineCount++;
        int shown = Math.min(MAX_ROWS, names.size());
        int extra = names.size() - shown;
        int height = 25 + shown * 14 + (extra > 0 ? 12 : 0);

        Panel panel = Panel.ENEMY;
        float scale = panel.scale() / 100.0F;
        int width = Math.round(ENEMY_WIDTH * scale);
        int scaledHeight = Math.round(height * scale);
        int x = Mth.clamp(panel.anchorX(graphics.guiWidth()), 0, Math.max(0, graphics.guiWidth() - width));
        int y = Mth.clamp(panel.anchorY(graphics.guiHeight()), 0, Math.max(0, graphics.guiHeight() - scaledHeight));

        Font font = client.font;
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(scale, scale);
        Theme.panel(graphics, 0, 0, ENEMY_WIDTH, height, Theme.DANGER, 0xD8);
        graphics.text(font, "ENEMIES", 7, 8, Theme.TEXT, true);
        Theme.pill(graphics, font, onlineCount + "/" + names.size() + " online", ENEMY_WIDTH - 5, 6,
            onlineCount > 0 ? Theme.DANGER : Theme.MUTED);
        graphics.fill(6, 21, ENEMY_WIDTH - 6, 22, Theme.EDGE);
        int rowY = 25;
        for (int i = 0; i < shown; i++) {
            String name = names.get(i);
            boolean isOnline = online.contains(name.toLowerCase(Locale.ROOT));
            if (isOnline) Theme.round(graphics, 4, rowY - 2, ENEMY_WIDTH - 8, 13, 0x30FF5566);
            PlayerInfo info = client.getConnection() == null ? null : client.getConnection().getPlayerInfo(name);
            if (info != null) {
                PlayerFaceExtractor.extractRenderState(graphics, info.getSkin(), 7, rowY, 9);
            } else {
                graphics.fill(7, rowY, 16, rowY + 9, 0xFF2A364A);
                graphics.centeredText(font, name.substring(0, 1).toUpperCase(Locale.ROOT), 12, rowY + 1, Theme.MUTED);
            }
            String status = isOnline ? "ONLINE" : "OFF";
            int color = isOnline ? Theme.TEXT : Theme.MUTED;
            graphics.text(font, font.plainSubstrByWidth(name, ENEMY_WIDTH - font.width(status) - 40), 20, rowY + 1, color, true);
            graphics.text(font, status, ENEMY_WIDTH - font.width(status) - 8, rowY + 1, isOnline ? 0xFF55FF88 : Theme.MUTED, false);
            graphics.fill(ENEMY_WIDTH - font.width(status) - 14, rowY + 3, ENEMY_WIDTH - font.width(status) - 11, rowY + 6,
                isOnline ? 0xFF55FF88 : 0xFF56647A);
            rowY += 14;
        }
        if (extra > 0) graphics.text(font, "+ " + extra + " more (/enemy list)", 7, rowY + 1, Theme.MUTED, false);
        graphics.pose().popMatrix();
        return new Bounds(x, y, width, scaledHeight);
    }

    private static Bounds drawAlerts(GuiGraphicsExtractor graphics, Font font, List<Row> rows) {
        int contentWidth = 0;
        for (Row row : rows) contentWidth = Math.max(contentWidth, font.width(row.text().replace(" \u2022 ", "")) + 46);
        int contentHeight = rows.size() * 23 - 3;

        Panel panel = Panel.ALERTS;
        float scale = panel.scale() / 100.0F;
        int width = Math.round(contentWidth * scale);
        int height = Math.round(contentHeight * scale);
        int x = Mth.clamp(panel.anchorX(graphics.guiWidth()) - width, 0, Math.max(0, graphics.guiWidth() - width));
        int y = Mth.clamp(panel.anchorY(graphics.guiHeight()) - height, 0, Math.max(0, graphics.guiHeight() - height));

        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(scale, scale);
        int rowY = 0;
        for (Row row : rows) {
            // "Cannon x2 \u2022 6 blocks" is drawn as a name on the left and a distance on the right.
            int split = row.text().indexOf(" \u2022 ");
            String name = split < 0 ? row.text() : row.text().substring(0, split);
            String distance = split < 0 ? "" : row.text().substring(split + 3);
            boolean tnt = name.startsWith("Raid TNT");
            Item icon = tnt ? Items.TNT : name.startsWith("Eye") ? Items.ENDER_EYE
                : name.startsWith("Vex") ? Items.IRON_SWORD : Items.FIRE_CHARGE;
            int accent = tnt ? Theme.DANGER : name.startsWith("Cannon") ? Theme.ACCENT : Theme.ACCENT_2;
            Long appeared = APPEARED.get(kind(row.text()));
            float in = appeared == null ? 1.0F : Theme.opening(appeared);
            // A new alert slides in from the right and its border flashes for two seconds.
            boolean flash = appeared != null && System.nanoTime() - appeared < 2_000_000_000L
                && System.nanoTime() / 200_000_000L % 2 == 0;
            graphics.pose().pushMatrix();
            graphics.pose().translate((1.0F - in) * 24.0F, 0.0F);
            Theme.round(graphics, 0, rowY, contentWidth, 20, flash ? accent : Theme.EDGE);
            graphics.fillGradient(1, rowY + 1, contentWidth - 1, rowY + 19, 0xE8162236, 0xE80A0F1A);
            graphics.fill(1, rowY + 3, 3, rowY + 17, accent);
            graphics.item(new ItemStack(icon), 5, rowY + 2);
            graphics.text(font, name, 25, rowY + 6, row.color(), true);
            graphics.text(font, distance, contentWidth - font.width(distance) - 6, rowY + 6, accent, false);
            graphics.pose().popMatrix();
            rowY += 23;
        }
        graphics.pose().popMatrix();
        return new Bounds(x, y, width, height);
    }
}
