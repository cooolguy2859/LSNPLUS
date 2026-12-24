package net.lifesteal.lsnplus.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.cannonlines.CannonLinesClient;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** The LSN+ control center: tabs on the left, one row per setting, sized to fit small windows. */
public final class LSNPlusScreen extends Screen {
    private static final int EDGE = 0xFF334358;
    private static final int ACCENT = 0xFF55D6B0;
    private static final int MUTED = 0xFF9AABBF;
    private static final int ROW = 28;
    private static boolean openRequested;

    private enum Page {
        GENERAL("General"), HUD("HUD"), CANNON("Cannons"), ONLINE("Online");
        final String title;
        Page(String title) { this.title = title; }
    }

    private record Label(String title, String detail, int y) {}

    private final Screen parent;
    private final List<Label> labels = new ArrayList<>();
    private Page page = Page.GENERAL;
    private String notice = "";
    private int left, top, shellWidth, shellHeight, rowY;

    public LSNPlusScreen(Screen parent) {
        super(Component.literal("LSN+ Control Center"));
        this.parent = parent;
    }

    /** Commands run while chat is open, so the screen opens on a later tick. */
    public static void openSoon() {
        openRequested = true;
    }

    static void register() {
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("lsnplus", "menu"));
        KeyMapping key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.lsnplus.menu",
            InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
            ClientCommands.literal("lsn").executes(context -> {
                openSoon();
                return 1;
            })));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.consumeClick()) openRequested = true;
            if (openRequested && client.gui.screen() == null) {
                openRequested = false;
                client.gui.setScreen(new LSNPlusScreen(null));
            }
        });
    }

    @Override
    protected void init() {
        shellWidth = Math.min(440, width - 16);
        shellHeight = Math.min(232, height - 8);
        left = (width - shellWidth) / 2;
        top = (height - shellHeight) / 2;
        labels.clear();
        rowY = top + 40;

        int tabY = top + 40;
        for (Page tab : Page.values()) {
            addRenderableWidget(Button.builder(Component.literal(tab == page ? "\u25b6 " + tab.title : tab.title), b -> {
                page = tab;
                notice = "";
                rebuildWidgets();
            }).bounds(left + 8, tabY, 80, 20).build());
            tabY += 24;
        }
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose())
            .bounds(left + 8, top + shellHeight - 28, 80, 20).build());

        switch (page) {
            case GENERAL -> {
                toggle("LSN+", "Master switch", LSNPlusClient::isEnabled, LSNPlusClient::setEnabled);
                action("Auto-Reconnect", "Status and controls", "Open", CannonLinesClient::openAutoReconnectScreen);
            }
            case HUD -> {
                toggle("Enemy list", "Who is online", CannonLinesClient::isEnemyHudEnabled, CannonLinesClient::setEnemyHudEnabled);
                toggle("Alerts", "Cannon and raid TNT", CannonLinesClient::isAlertsHudEnabled, CannonLinesClient::setAlertsHudEnabled);
                action("Layout", "Move and resize panels", "Edit", CannonLinesClient::openHudEditor);
            }
            case CANNON -> {
                toggle("CannonLines", "All cannon visuals", CannonLinesClient::isLinesEnabled, CannonLinesClient::setLinesEnabled);
                toggle("Lines", "Hitboxes and trails", CannonLinesModule::isTrailsEnabled, CannonLinesModule::setTrailsEnabled);
                toggle("Hit-block guide", "Dot on the aimed block", CannonLinesModule::isHitBlockEnabled, CannonLinesModule::setHitBlockEnabled);
                action("Scan", "Record entities near you", "Scan", () -> notice = CannonLinesClient.scanNearby());
            }
            case ONLINE -> { }
        }
    }

    private void toggle(String title, String detail, BooleanSupplier get, Consumer<Boolean> set) {
        labels.add(new Label(title, detail, rowY));
        addRenderableWidget(Button.builder(state(get.getAsBoolean()), b -> {
            set.accept(!get.getAsBoolean());
            b.setMessage(state(get.getAsBoolean()));
        }).bounds(left + shellWidth - 74, rowY + 2, 64, 20).build());
        rowY += ROW;
    }

    private void action(String title, String detail, String button, Runnable run) {
        labels.add(new Label(title, detail, rowY));
        addRenderableWidget(Button.builder(Component.literal(button), b -> run.run())
            .bounds(left + shellWidth - 74, rowY + 2, 64, 20).build());
        rowY += ROW;
    }

    private static Component state(boolean on) {
        return Component.literal(on ? "\u25cf ON" : "\u25cb OFF");
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0x99050A12);
        graphics.fill(left, top, left + shellWidth, top + shellHeight, 0xF10C111B);
        graphics.outline(left, top, shellWidth, shellHeight, EDGE);
        graphics.fill(left, top, left + shellWidth, top + 3, ACCENT);
        graphics.text(font, "LSN+", left + 10, top + 14, 0xFFFFFFFF, true);
        String version = FabricLoader.getInstance().getModContainer("lsnplus")
            .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("?");
        graphics.text(font, "v" + version, left + 42, top + 14, MUTED, false);
        graphics.fill(left + 8, top + 30, left + shellWidth - 8, top + 31, EDGE);

        int x = left + 98;
        for (Label label : labels) {
            graphics.fill(x, label.y(), left + shellWidth - 8, label.y() + 24, 0xFF151D2B);
            graphics.fill(x, label.y(), x + 2, label.y() + 24, ACCENT);
            graphics.text(font, label.title(), x + 8, label.y() + 3, 0xFFE8F0FA, true);
            graphics.text(font, label.detail(), x + 8, label.y() + 13, MUTED, false);
        }
        if (page == Page.ONLINE) {
            String[] help = {"Global chat", "/lsnchat <message>", "/lsnchat history", "",
                "Shared enemy list (outlined red)", "/lsnenemy add <player>", "/lsnenemy remove <player>", "/lsnenemy list"};
            for (int i = 0; i < help.length; i++) graphics.text(font, help[i], x + 4, top + 42 + i * 12, 0xFFD7E2F0, false);
        }
        if (!notice.isEmpty()) {
            graphics.text(font, font.plainSubstrByWidth(notice, shellWidth - 108), x, top + shellHeight - 18, ACCENT, false);
        }
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
