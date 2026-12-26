package net.lifesteal.lsnplus.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.cannonlines.CannonLinesClient;
import dev.cannonlines.EnemyList;
import dev.cannonlines.HubJoin;
import dev.cannonlines.Keys;
import dev.cannonlines.MendIq;
import dev.cannonlines.Sharing;
import dev.cannonlines.Sounds;
import dev.cannonlines.Theme;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** The LSN+ control center: tabs on the left, one row per setting, sized to fit small windows. */
public final class LSNPlusScreen extends Screen {
    private static final int ROW = 28;
    private static boolean openRequested;

    private enum Page {
        GENERAL("General", Items.COMPASS), HUD("HUD", Items.PAINTING), CANNON("Cannons", Items.FIRE_CHARGE), ONLINE("Enemies", Items.PLAYER_HEAD), SOUNDS("Sounds", Items.NOTE_BLOCK), KEYS("Keys", Items.TRIPWIRE_HOOK);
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

    private EditBox nameBox;
    private String typed = "";
    /** A clicked button takes the focus after its page is rebuilt, so the box gets it a tick later. */
    private boolean focusBox;
    /** The enemy whose remove button was clicked once. */
    private String removing;
    private List<String> listed = List.of();
    private int scroll;
    private int tried;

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
                    removing = null;
                    scroll = 0;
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
            case ONLINE -> enemies();
            case SOUNDS -> {
                toggle(Items.NOTE_BLOCK, "Menu sounds", "Clicks, switches, pings", Sounds::menuOn, Sounds::setMenuOn);
                toggle(Items.FEATHER, "Hover ticks", "When the mouse moves over", Sounds::hoverOn, Sounds::setHoverOn);
                toggle(Items.JUKEBOX, "Alert sounds", "One for each kind of alert", Sounds::alertsOn, Sounds::setAlertsOn);
                toggle(Items.BELL, "Enemy online", "Sound and message", Sounds::enemyOnlineOn, Sounds::setEnemyOnlineOn);
                action(Items.GOAT_HORN, "Volume", "Now " + Sounds.volume() + "%", "Change", () -> {
                    Sounds.nextVolume();
                    rebuildWidgets();
                });
                action(Items.TNT, "Try an alert", "Cannon, TNT, eye, vex", "Play", () -> {
                    String[] kinds = {"Cannon", "Raid TNT", "Eye of Ender", "Vex"};
                    String kind = kinds[tried++ % kinds.length];
                    Sounds.alert(kind);
                    notice = "Played: " + kind;
                });
            }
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

    private static final int ENEMY_ROW = 18;

    private int enemiesPerPage() {
        return Math.max(1, (shellHeight - 90) / ENEMY_ROW);
    }

    /** The shared enemy list: a box to add a name, then one row per enemy with a remove button. */
    private void enemies() {
        int x = left + 98;
        int w = shellWidth - 106;
        nameBox = new EditBox(font, x, top + 39, w - 56, 18, Component.literal("Player name"));
        nameBox.setMaxLength(16);
        nameBox.setHint(Component.literal("Player name..."));
        nameBox.setValue(typed);
        nameBox.setResponder(value -> typed = value);
        addRenderableWidget(nameBox);
        focusBox = true;
        addRenderableWidget(new Theme.Button(left + shellWidth - 58, top + 38, 50, 20, "Add", this::addEnemy));

        listed = EnemyList.sorted(EnemyList.online(minecraft));
        int per = enemiesPerPage();
        scroll = Math.max(0, Math.min(scroll, listed.size() - per));
        int y = top + 64;
        for (String name : listed.subList(scroll, Math.min(listed.size(), scroll + per))) {
            boolean sure = name.equals(removing);
            int buttonWidth = sure ? 40 : 18;
            addRenderableWidget(new Theme.Button(left + shellWidth - 10 - buttonWidth, y, buttonWidth, 16,
                sure ? "Sure?" : "\u00d7", () -> {
                    // The list is shared, so removing takes a second click.
                    if (name.equals(removing)) {
                        EnemyList.removeFromMenu(name);
                        Sounds.remove();
                        notice = "Removed " + name;
                        removing = null;
                    } else {
                        removing = name;
                        notice = "Click again: removes for everyone";
                    }
                    rebuildWidgets();
                }));
            y += ENEMY_ROW;
        }
        if (listed.size() > per) {
            addRenderableWidget(new Theme.Button(left + shellWidth - 50, top + shellHeight - 22, 20, 16, "\u25b2", () -> scrollBy(-per)));
            addRenderableWidget(new Theme.Button(left + shellWidth - 28, top + shellHeight - 22, 20, 16, "\u25bc", () -> scrollBy(per)));
        }
    }

    private void drawEnemies(GuiGraphicsExtractor graphics, int x) {
        Set<String> online = EnemyList.online(minecraft);
        if (listed.isEmpty()) {
            graphics.text(font, "No enemies yet. Type a name and press Enter.", x + 4, top + 68, Theme.MUTED, false);
        }
        int y = top + 64;
        for (String name : listed.subList(scroll, Math.min(listed.size(), scroll + enemiesPerPage()))) {
            boolean here = online.contains(name.toLowerCase(Locale.ROOT));
            Theme.round(graphics, x, y, shellWidth - 106, 16, here ? 0xFF2A2030 : 0xFF151F31);
            PlayerInfo info = minecraft.getConnection() == null ? null : minecraft.getConnection().getPlayerInfo(name);
            if (info != null) {
                PlayerFaceExtractor.extractRenderState(graphics, info.getSkin(), x + 4, y + 3, 10);
            } else {
                graphics.fill(x + 4, y + 3, x + 14, y + 13, 0xFF2A364A);
                graphics.centeredText(font, name.substring(0, 1).toUpperCase(Locale.ROOT), x + 9, y + 4, Theme.MUTED);
            }
            graphics.text(font, name, x + 20, y + 4, here ? Theme.TEXT : Theme.MUTED, true);
            graphics.text(font, here ? "\u25cf ONLINE" : "\u25cb offline", x + 128, y + 4, here ? 0xFF55FF88 : 0xFF56647A, false);
            y += ENEMY_ROW;
        }
    }

    private void addEnemy() {
        String name = typed.trim();
        if (EnemyList.addFromMenu(name)) {
            typed = "";
            removing = null;
            Sounds.add();
            notice = "Added " + name;
        } else {
            Sounds.error();
            notice = name.matches("[A-Za-z0-9_]{1,16}") ? name + " is already listed" : "Enter a player name";
        }
        rebuildWidgets();
    }

    private void scrollBy(int rows) {
        int before = scroll;
        scroll = Math.max(0, Math.min(scroll + rows, listed.size() - enemiesPerPage()));
        if (scroll != before) rebuildWidgets();
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (page != Page.ONLINE || scrollY == 0) return super.mouseScrolled(x, y, scrollX, scrollY);
        scrollBy(scrollY > 0 ? -1 : 1);
        return true;
    }

    /** Names shared by someone else show up while the list is open. */
    @Override
    public void tick() {
        if (page == Page.ONLINE && focusBox) {
            focusBox = false;
            setFocused(nameBox);
        }
        if (page == Page.ONLINE && !listed.equals(EnemyList.sorted(EnemyList.online(minecraft)))) rebuildWidgets();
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
        if (binding == null && page == Page.ONLINE && event.isConfirmation() && nameBox.isFocused()) {
            addEnemy();
            return true;
        }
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
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        Theme.backdrop(graphics, width, height);
        float opened = Theme.opening(openedAt);
        graphics.pose().pushMatrix();
        graphics.pose().translate(0, (1 - opened) * 14);
        Theme.glow(graphics, left, top, shellWidth, shellHeight);
        Theme.panel(graphics, left, top, shellWidth, shellHeight, Theme.ACCENT, 0xF4);
        graphics.text(font, "LSN+", left + 10, top + 14, Theme.TEXT, true);
        Theme.shimmer(graphics, left, top, shellWidth);
        graphics.text(font, "Control Center  \u203a  " + page.title, left + 40, top + 14, Theme.MUTED, false);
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
            graphics.item(label.icon(), x + 7, label.y() + 4);
            graphics.text(font, label.title(), x + 28, label.y() + 4, Theme.TEXT, true);
            graphics.text(font, label.detail(), x + 28, label.y() + 14, Theme.MUTED, false);
        }
        if (page == Page.KEYS) {
            int y = top + 40;
            for (KeyMapping key : Keys.managed()) {
                Theme.round(graphics, x, y - 1, shellWidth - 204, 20, 0xFF151F31);
                graphics.text(font, font.plainSubstrByWidth(Component.translatable(key.getName()).getString(), shellWidth - 214),
                    x + 7, y + 5, Theme.TEXT, false);
                y += KEY_ROW;
            }
        }
        if (page == Page.ONLINE) drawEnemies(graphics, x);
        if (!notice.isEmpty()) {
            graphics.text(font, font.plainSubstrByWidth(notice, shellWidth - (page == Page.ONLINE ? 170 : 108)), x, top + shellHeight - 18, Theme.ACCENT, false);
        }
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        float target = top + 40 + page.ordinal() * 24;
        marker = marker < 0 ? target : Theme.approach(marker, target, lastFrame);
        lastFrame = System.nanoTime();
        graphics.fill(left + 4, Math.round(marker) + 3, left + 6, Math.round(marker) + 17, Theme.ACCENT);
        graphics.pose().popMatrix();
    }

    @Override
    public void onClose() {
        Sounds.close();
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
