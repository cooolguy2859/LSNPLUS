package net.lifesteal.lsnplus.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.cannonlines.CannonLinesClient;
import dev.cannonlines.HubJoin;
import dev.cannonlines.Keys;
import dev.cannonlines.MendIq;
import dev.cannonlines.Sharing;
import dev.cannonlines.Sounds;
import dev.cannonlines.Theme;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** The LSN+ control center: tabs on the left, one row per setting, sized to fit small windows. */
public final class LSNPlusScreen extends Screen {
    private static final int ROW = 28;
    private static boolean openRequested;

    private enum Page {
        GENERAL("General", Items.COMPASS), HUD("HUD", Items.PAINTING), CANNON("Cannons", Items.FIRE_CHARGE), ONLINE("Online", Items.PAPER), KEYS("Keys", Items.TRIPWIRE_HOOK);
        final String title;
        final Item icon;
        Page(String title, Item icon) {
            this.title = title;
            this.icon = icon;
        }
    }

    private record Label(String title, String detail, ItemStack icon, int y) {}

    private long openedAt;
    private long lastFrame;
    /** Where the marker beside the tabs is; it slides to the open tab. */
    private float marker = -1;

    private static final int KEY_ROW = 22;
    /** The key waiting for a press on the Keys tab. */
    private KeyMapping binding;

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
        KeyMapping.Category category = dev.cannonlines.Keys.category();
        KeyMapping key = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.lsnplus.menu",
            InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), category));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
            ClientCommandManager.literal("lsn").executes(context -> {
                openSoon();
                return 1;
            })));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.consumeClick()) openRequested = true;
            if (openRequested && client.screen == null) {
                openRequested = false;
                client.setScreen(new LSNPlusScreen(null));
            }
        });
    }

    @Override
    protected void init() {
        if (openedAt == 0) {
            openedAt = System.nanoTime();
            Sounds.open();
        }
        shellWidth = Math.min(440, width - 16);
        shellHeight = Math.min(232, height - 8);
        left = (width - shellWidth) / 2;
        top = (height - shellHeight) / 2;
        labels.clear();
        rowY = top + 40;

        int tabY = top + 40;
        for (Page tab : Page.values()) {
            addRenderableWidget(new Theme.Tab(left + 8, tabY, 80, 20, Component.literal(tab.title),
                new ItemStack(tab.icon), () -> tab == page, () -> {
                    page = tab;
                    binding = null;
                    notice = "";
                    rebuildWidgets();
                }));
            tabY += 24;
        }
        addRenderableWidget(new Theme.Button(left + 8, top + shellHeight - 28, 80, 20, "Close", this::onClose));

        switch (page) {
            case GENERAL -> {
                toggle(Items.NETHER_STAR, "LSN+", "Master switch", LSNPlusClient::isEnabled, LSNPlusClient::setEnabled);
                toggle(Items.OAK_DOOR, "Auto-join Lifesteal", "Leaves the hub for you", HubJoin::isEnabled, HubJoin::setEnabled);
                toggle(Items.ENDER_PEARL, "Shared pings", "Send and see pings, marks", Sharing::isEnabled, Sharing::setEnabled);
                action(Items.CLOCK, "Auto-Reconnect", "Status and controls", "Open", CannonLinesClient::openAutoReconnectScreen);
                if (MendIq.isPresent()) {
                    toggle(Items.EXPERIENCE_BOTTLE, "Smart mend", "Mend IQ bottle counts", MendIq::isEnabled, MendIq::setEnabled);
                    action(Items.ANVIL, "Mend IQ settings", "HUD, colors, its key", "Open", () -> MendIq.openSettings(this));
                }
            }
            case HUD -> {
                toggle(Items.PLAYER_HEAD, "Enemy list", "Who is online", CannonLinesClient::isEnemyHudEnabled, CannonLinesClient::setEnemyHudEnabled);
                toggle(Items.BELL, "Alerts", "Cannon, TNT, eye, vex", CannonLinesClient::isAlertsHudEnabled, CannonLinesClient::setAlertsHudEnabled);
                action(Items.ITEM_FRAME, "Layout", "Move and resize panels", "Edit", CannonLinesClient::openHudEditor);
                toggle(Items.NOTE_BLOCK, "Menu sounds", "Clicks and switches", Sounds::menuOn, Sounds::setMenuOn);
                toggle(Items.JUKEBOX, "Alert sounds", "Bell for a new alert", Sounds::alertsOn, Sounds::setAlertsOn);
            }
            case CANNON -> {
                toggle(Items.TNT, "CannonLines", "All cannon visuals", CannonLinesClient::isLinesEnabled, CannonLinesClient::setLinesEnabled);
                toggle(Items.STRING, "Lines", "Hitboxes and trails", CannonLinesModule::isTrailsEnabled, CannonLinesModule::setTrailsEnabled);
                toggle(Items.TARGET, "Hit-block guide", "Dot on the aimed block", CannonLinesModule::isHitBlockEnabled, CannonLinesModule::setHitBlockEnabled);
                action(Items.COMPASS, "Turn line", "Now " + CannonLinesClient.lineTurn() + "\u00b0 extra", "+45\u00b0", () -> {
                    CannonLinesClient.turnLine();
                    rebuildWidgets();
                });
                action(Items.SPYGLASS, "Scan", "Record entities near you", "Scan", () -> notice = CannonLinesClient.scanNearby());
            }
            case ONLINE -> { }
            case KEYS -> {
                for (KeyMapping key : Keys.managed()) {
                    Component shown = key == binding ? Component.literal("> ... <")
                        : key.isUnbound() ? Component.literal("None") : key.getTranslatedKeyMessage();
                    addRenderableWidget(new Theme.Button(left + shellWidth - 94, rowY, 80, 18, shown, ItemStack.EMPTY,
                        () -> key == binding, () -> {
                            binding = key;
                            notice = "Press a key or mouse button. Esc clears it.";
                            rebuildWidgets();
                        }));
                    rowY += KEY_ROW;
                }
            }
        }
    }

    private void bind(InputConstants.Key pressed) {
        KeyMapping key = binding;
        binding = null;
        Keys.set(key, pressed);
        String other = Keys.clash(key);
        if (other == null) Sounds.bound();
        else Sounds.clash();
        notice = other == null ? "" : "Also used by: " + Component.translatable(other).getString();
        rebuildWidgets();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (binding == null) return super.keyPressed(event);
        bind(event.isEscape() ? InputConstants.UNKNOWN : InputConstants.getKey(event));
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (binding == null) return super.mouseClicked(event, doubled);
        bind(InputConstants.Type.MOUSE.getOrCreate(event.button()));
        return true;
    }

    private void toggle(Item icon, String title, String detail, BooleanSupplier get, Consumer<Boolean> set) {
        labels.add(new Label(title, detail, new ItemStack(icon), rowY));
        addRenderableWidget(new Theme.Switch(left + shellWidth - 54, rowY + 3, title, get, () -> set.accept(!get.getAsBoolean())));
        rowY += ROW;
    }

    private void action(Item icon, String title, String detail, String button, Runnable run) {
        labels.add(new Label(title, detail, new ItemStack(icon), rowY));
        addRenderableWidget(new Theme.Button(left + shellWidth - 74, rowY + 2, 60, 20, button, run));
        rowY += ROW;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        Theme.backdrop(graphics, width, height);
        float opened = Theme.opening(openedAt);
        graphics.pose().pushMatrix();
        graphics.pose().translate(0, (1 - opened) * 14);
        Theme.glow(graphics, left, top, shellWidth, shellHeight);
        Theme.panel(graphics, left, top, shellWidth, shellHeight, Theme.ACCENT, 0xF4);
        graphics.drawString(font, "LSN+", left + 10, top + 14, Theme.TEXT, true);
        Theme.shimmer(graphics, left, top, shellWidth);
        graphics.drawString(font, "Control Center  \u203a  " + page.title, left + 40, top + 14, Theme.MUTED, false);
        String version = FabricLoader.getInstance().getModContainer("lsnplus")
            .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("?");
        Theme.pill(graphics, font, "v" + version, left + shellWidth - 8, top + 12, Theme.ACCENT);
        graphics.fill(left + 8, top + 30, left + shellWidth - 8, top + 31, Theme.EDGE);
        graphics.fill(left + 93, top + 38, left + 94, top + shellHeight - 8, Theme.EDGE);

        int x = left + 98;
        for (Label label : labels) {
            boolean hot = mouseX >= x && mouseX < left + shellWidth - 8 && mouseY >= label.y() && mouseY < label.y() + 24;
            Theme.round(graphics, x, label.y(), shellWidth - 106, 24, hot ? 0xFF1E2B43 : 0xFF151F31);
            graphics.fill(x + 1, label.y() + 4, x + 3, label.y() + 20, hot ? Theme.ACCENT_2 : Theme.ACCENT);
            graphics.renderItem(label.icon(), x + 7, label.y() + 4);
            graphics.drawString(font, label.title(), x + 28, label.y() + 4, Theme.TEXT, true);
            graphics.drawString(font, label.detail(), x + 28, label.y() + 14, Theme.MUTED, false);
        }
        if (page == Page.KEYS) {
            int y = top + 40;
            for (KeyMapping key : Keys.managed()) {
                Theme.round(graphics, x, y - 1, shellWidth - 204, 20, 0xFF151F31);
                graphics.drawString(font, font.plainSubstrByWidth(Component.translatable(key.getName()).getString(), shellWidth - 214),
                    x + 7, y + 5, Theme.TEXT, false);
                y += KEY_ROW;
            }
        }
        if (page == Page.ONLINE) {
            String[] help = {"Global chat", "/lsnchat <message>", "/lsnchat history", "",
                "Enemy list, shared by everyone", "/enemy add <player>", "/enemy remove <player>", "/enemy list"};
            for (int i = 0; i < help.length; i++) graphics.drawString(font, help[i], x + 4, top + 42 + i * 12, 0xFFD7E2F0, false);
        }
        if (!notice.isEmpty()) {
            graphics.drawString(font, font.plainSubstrByWidth(notice, shellWidth - 108), x, top + shellHeight - 18, Theme.ACCENT, false);
        }
        super.render(graphics, mouseX, mouseY, delta);
        float target = top + 40 + page.ordinal() * 24;
        marker = marker < 0 ? target : Theme.approach(marker, target, lastFrame);
        lastFrame = System.nanoTime();
        graphics.fill(left + 4, Math.round(marker) + 3, left + 6, Math.round(marker) + 17, Theme.ACCENT);
        graphics.pose().popMatrix();
    }

    @Override
    public void onClose() {
        Sounds.close();
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
