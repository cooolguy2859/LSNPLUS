package dev.cannonlines;

import net.lifesteal.lsnplus.client.LSNPlusClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/** The two movable, resizable panels: the enemy list and the alerts. */
final class Hud {
    /** The "CannonLines" section under Options, Controls, Key Binds. */
    static final KeyMapping.Category KEY_CATEGORY =
        KeyMapping.Category.register(Identifier.fromNamespaceAndPath("cannonlines", "main"));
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

    private Hud() {}

    static void register(BooleanSupplier detectionAllowed, Supplier<List<Row>> extra) {
        extraAlerts = extra;
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("cannonlines", "enemy_hud"), (graphics, delta) -> {
            Minecraft client = Minecraft.getInstance();
            if (!LSNPlusClient.isEnabled() || editing(client) || !Panel.ENEMY.on() || client.player == null || EnemyList.NAMES.isEmpty()) return;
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

    static void tick(Minecraft client) {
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
        int height = 19 + shown * 11 + (extra > 0 ? 11 : 0);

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
        graphics.fill(0, 0, ENEMY_WIDTH, height, 0xB8000000);
        graphics.fill(0, 0, ENEMY_WIDTH, 2, 0xFFFF3333);
        graphics.text(font, "ENEMY LIST", 5, 6, 0xFFFF5555, true);
        String count = onlineCount + "/" + names.size();
        graphics.text(font, count, ENEMY_WIDTH - font.width(count) - 5, 6, 0xFFBBBBBB, true);
        int rowY = 19;
        for (int i = 0; i < shown; i++) {
            String name = names.get(i);
            boolean isOnline = online.contains(name.toLowerCase(Locale.ROOT));
            String status = isOnline ? "ONLINE" : "OFF";
            int color = isOnline ? 0xFF55FF77 : 0xFF888888;
            graphics.text(font, font.plainSubstrByWidth(name, ENEMY_WIDTH - font.width(status) - 16), 5, rowY, color, true);
            graphics.text(font, status, ENEMY_WIDTH - font.width(status) - 5, rowY, color, true);
            rowY += 11;
        }
        if (extra > 0) graphics.text(font, "+ " + extra + " more (/enemy list)", 5, rowY, 0xFFBBBBBB, true);
        graphics.pose().popMatrix();
        return new Bounds(x, y, width, scaledHeight);
    }

    private static Bounds drawAlerts(GuiGraphicsExtractor graphics, Font font, List<Row> rows) {
        int contentWidth = 0;
        for (Row row : rows) contentWidth = Math.max(contentWidth, font.width(row.text()) + 6);
        int contentHeight = rows.size() * 13 - 1;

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
            int left = contentWidth - font.width(row.text()) - 6;
            graphics.fill(left, rowY, contentWidth, rowY + 12, 0x90000000);
            graphics.text(font, row.text(), left + 3, rowY + 2, row.color(), true);
            rowY += 13;
        }
        graphics.pose().popMatrix();
        return new Bounds(x, y, width, height);
    }
}
