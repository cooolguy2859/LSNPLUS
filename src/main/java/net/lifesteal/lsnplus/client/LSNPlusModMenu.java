package net.lifesteal.lsnplus.client;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.cannonlines.CannonLinesClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Advanced, tabbed LSN+ control center. */
public final class LSNPlusModMenu implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return LSNPlusConfigScreen::new;
    }

    private enum Page {
        OVERVIEW("Overview", "Your client at a glance"),
        HUD("HUD & Layout", "Control your on-screen panels"),
        CANNON("CannonLines", "Detection, trails and reconnect"),
        ONLINE("Online", "Shared tools and commands");

        final String title;
        final String subtitle;
        Page(String title, String subtitle) {
            this.title = title;
            this.subtitle = subtitle;
        }
    }

    private static final class LSNPlusConfigScreen extends Screen {
        private static final int BG = 0xF10C111B;
        private static final int PANEL = 0xFF151D2B;
        private static final int PANEL_ALT = 0xFF1B2637;
        private static final int EDGE = 0xFF334358;
        private static final int ACCENT = 0xFF55D6B0;
        private static final int MUTED = 0xFF9AABBF;
        private final Screen parent;
        private Page page = Page.OVERVIEW;
        private int shellX, shellY, shellW, shellH, contentX, contentY, contentW;

        private LSNPlusConfigScreen(Screen parent) {
            super(Component.literal("LSN+ Control Center"));
            this.parent = parent;
        }

        @Override
        protected void init() {
            clearWidgets();
            shellW = Math.min(700, width - 24);
            shellH = Math.min(500, height - 24);
            shellX = (width - shellW) / 2;
            shellY = (height - shellH) / 2;
            int sideW = Math.min(142, shellW / 4);
            contentX = shellX + sideW + 16;
            contentY = shellY + 92;
            contentW = shellW - sideW - 30;

            int tabY = shellY + 112;
            for (Page tab : Page.values()) {
                final Page selected = tab;
                addRenderableWidget(Button.builder(
                        Component.literal((page == tab ? "◆  " : "   ") + tab.title),
                        button -> {
                            page = selected;
                            init();
                        })
                    .bounds(shellX + 12, tabY, sideW - 22, 25).build());
                tabY += 33;
            }

            addRenderableWidget(Button.builder(Component.literal("Close"),
                    button -> minecraft.gui.setScreen(parent))
                .bounds(shellX + 12, shellY + shellH - 42, sideW - 22, 24).build());

            layoutPage();
        }

        private void layoutPage() {
            int x = contentX + 10;
            int w = contentW - 20;
            int y = contentY;

            switch (page) {
                case OVERVIEW -> {
                    card(y, 78, "CORE SYSTEM", "One switch controls the complete LSN+ client.");
                    addToggle("LSN+ master switch", LSNPlusClient::isEnabled, LSNPlusClient::setEnabled,
                            x + 12, y + 42, w - 24);
                    y += 92;
                    card(y, 82, "FEATURE SNAPSHOT", "Live state of the modules in this build.");
                    labelButton("HUD panels", "Configure enemy list and alert placement",
                            () -> page = Page.HUD, x + 12, y + 39, (w - 30) / 2);
                    labelButton("CannonLines", "Open detection and trail settings",
                            () -> page = Page.CANNON, x + 18 + (w - 30) / 2, y + 39, (w - 30) / 2);
                    y += 96;
                    card(y, 72, "CONTROLS", "Change keybinds in Options → Controls → Key Binds → CannonLines.");
                    smallText("Ping: 1     Mark / Unmark: J     Auto-Reconnect menu: Right Shift",
                            x + 12, y + 46);
                }
                case HUD -> {
                    card(y, 70, "ENEMY LIST", "Shows saved names and whether they are present in the tab list.");
                    addToggle("Enemy list panel", CannonLinesClient::isEnemyHudEnabled,
                            CannonLinesClient::setEnemyHudEnabled, x + 12, y + 39, w - 24);
                    y += 82;
                    card(y, 70, "ALERTS PANEL", "Shows nearby cannon and raid-TNT alerts.");
                    addToggle("Alerts panel", CannonLinesClient::isAlertsHudEnabled,
                            CannonLinesClient::setAlertsHudEnabled, x + 12, y + 39, w - 24);
                    y += 82;
                    card(y, 88, "HUD WORKSPACE", "Move panels freely and resize from any edge or corner.");
                    addAction("Open visual HUD editor", "Drag to move • grab an edge to resize",
                            CannonLinesClient::openHudEditor, x + 12, y + 42, w - 24);
                }
                case CANNON -> {
                    card(y, 70, "CANNON LINES", "Master control for the CannonLines module.");
                    addToggle("CannonLines enabled", CannonLinesClient::isLinesEnabled,
                            CannonLinesClient::setLinesEnabled, x + 12, y + 39, w - 24);
                    y += 82;
                    card(y, 70, "MARKER TRAILS", "Draw one trail per detected cannon.");
                    addToggle("Cannon marker trails", CannonLinesModule::isTrailsEnabled,
                            CannonLinesModule::setTrailsEnabled, x + 12, y + 39, w - 24);
                    y += 82;
                    card(y, 70, "TARGET GUIDE", "Toggle the block marker used for cannon placement.");
                    addToggle("Hit-block guide", CannonLinesModule::isHitBlockEnabled,
                            CannonLinesModule::setHitBlockEnabled, x + 12, y + 39, w - 24);
                    y += 82;
                    card(y, 82, "AUTO-RECONNECT", "View status, last server and reconnect attempts.");
                    addAction("Open reconnect control panel", "Manage reconnect behavior",
                            CannonLinesClient::openAutoReconnectScreen, x + 12, y + 42, w - 24);
                }
                case ONLINE -> {
                    card(y, 112, "GLOBAL CHAT", "Share messages with other LSN+ users.");
                    smallText("/lsnchat <message>       /lsnchat history",
                            x + 12, y + 48);
                    smallText("/lsnchat reply <id> <message>",
                            x + 12, y + 68);
                    y += 124;
                    card(y, 112, "SHARED ENEMY LIST", "Add or remove names from the connected shared list.");
                    smallText("/lsnenemy add <player>       /lsnenemy remove <player>",
                            x + 12, y + 48);
                    smallText("/lsnenemy list",
                            x + 12, y + 68);
                    y += 124;
                    card(y, 70, "LOCAL CONFIG", "Your personal settings and keybinds stay on this device.");
                    smallText("Online features require a working connection to the LSN+ service.",
                            x + 12, y + 46);
                }
            }
        }

        private void card(int y, int h, String title, String subtitle) {
            int x = contentX + 10;
            int w = contentW - 20;
            // Cards are drawn in extractRenderState; this method only records layout bounds.
            cards.add(new Card(x, y, w, h, title, subtitle));
        }

        private void addToggle(String title, BooleanSupplier getter, Consumer<Boolean> setter,
                               int x, int y, int w) {
            Button button = Button.builder(toggleLabel(title, getter.getAsBoolean()), b -> {
                setter.accept(!getter.getAsBoolean());
                b.setMessage(toggleLabel(title, getter.getAsBoolean()));
            }).bounds(x, y, w, 24).build();
            addRenderableWidget(button);
        }

        private Component toggleLabel(String title, boolean enabled) {
            return Component.literal(title + "     " + (enabled ? "● ON" : "○ OFF"));
        }

        private void addAction(String title, String sub, Runnable action, int x, int y, int w) {
            addRenderableWidget(Button.builder(Component.literal(title + "  ›"), button -> action.run())
                    .bounds(x, y, w, 24).build());
        }

        private void labelButton(String title, String sub, Runnable action, int x, int y, int w) {
            addRenderableWidget(Button.builder(Component.literal(title + "  ›"), button -> {
                action.run();
                init();
            }).bounds(x, y, w, 24).build());
        }

        private void smallText(String value, int x, int y) {
            infoLines.add(new InfoLine(value, x, y));
        }

        private final java.util.List<Card> cards = new java.util.ArrayList<>();
        private final java.util.List<InfoLine> infoLines = new java.util.ArrayList<>();
        private record Card(int x, int y, int width, int height, String title, String subtitle) {}
        private record InfoLine(String text, int x, int y) {}

        @Override
        public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
            cards.clear();
            infoLines.clear();
            // Rebuild the page's metadata in the same order as its widgets.
            buildPageMetadata();

            graphics.fill(0, 0, width, height, 0x99050A12);
            graphics.fill(shellX, shellY, shellX + shellW, shellY + shellH, BG);
            graphics.outline(shellX, shellY, shellW, shellH, EDGE);
            graphics.fill(shellX, shellY, shellX + shellW, shellY + 3, ACCENT);
            graphics.fill(shellX + 1, shellY + 1, shellX + Math.min(145, shellW / 4), shellY + shellH - 1, 0xFF101826);
            graphics.text(font, "LSN+", shellX + 16, shellY + 22, 0xFFFFFFFF, true);
            graphics.text(font, "CONTROL CENTER", shellX + 16, shellY + 39, ACCENT, true);
            graphics.fill(shellX + 12, shellY + 64, shellX + shellW - 12, shellY + 65, EDGE);
            graphics.text(font, "BUILD 0.4.0  •  MINECRAFT 26.3", shellX + 16, shellY + 76, MUTED, true);
            graphics.text(font, LSNPlusClient.isEnabled() ? "● SYSTEM ACTIVE" : "○ SYSTEM PAUSED",
                    shellX + shellW - 150, shellY + 22, LSNPlusClient.isEnabled() ? ACCENT : 0xFFFFB45C, true);

            graphics.text(font, page.title.toUpperCase(), contentX + 10, shellY + 25, 0xFFFFFFFF, true);
            graphics.text(font, page.subtitle, contentX + 10, shellY + 42, MUTED, false);

            for (Card item : cards) {
                graphics.fill(item.x(), item.y(), item.x() + item.width(), item.y() + item.height(), PANEL);
                graphics.outline(item.x(), item.y(), item.width(), item.height(), EDGE);
                graphics.fill(item.x(), item.y(), item.x() + 2, item.y() + item.height(), ACCENT);
                graphics.text(font, item.title(), item.x() + 12, item.y() + 10, 0xFFE8F0FA, true);
                graphics.text(font, item.subtitle(), item.x() + 12, item.y() + 24, MUTED, false);
            }
            for (InfoLine line : infoLines) graphics.text(font, line.text(), line.x(), line.y(), 0xFFD7E2F0, false);
            super.extractRenderState(graphics, mouseX, mouseY, delta);
        }

        private void buildPageMetadata() {
            // The cards are registered from the same deterministic layout as init().
            int x = contentX + 10;
            int w = contentW - 20;
            int y = contentY;
            switch (page) {
                case OVERVIEW -> {
                    card(y, 78, "CORE SYSTEM", "One switch controls the complete LSN+ client.");
                    y += 92;
                    card(y, 82, "FEATURE SNAPSHOT", "Live state of the modules in this build.");
                    y += 96;
                    card(y, 72, "CONTROLS", "Change keybinds in Options → Controls → Key Binds → CannonLines.");
                    smallText("Ping: 1     Mark / Unmark: J     Auto-Reconnect menu: Right Shift", x + 12, y + 46);
                }
                case HUD -> {
                    card(y, 70, "ENEMY LIST", "Shows saved names and whether they are present in the tab list.");
                    y += 82;
                    card(y, 70, "ALERTS PANEL", "Shows nearby cannon and raid-TNT alerts.");
                    y += 82;
                    card(y, 88, "HUD WORKSPACE", "Move panels freely and resize from any edge or corner.");
                }
                case CANNON -> {
                    card(y, 70, "CANNON LINES", "Master control for the CannonLines module.");
                    y += 82;
                    card(y, 70, "MARKER TRAILS", "Draw one trail per detected cannon.");
                    y += 82;
                    card(y, 70, "TARGET GUIDE", "Toggle the block marker used for cannon placement.");
                    y += 82;
                    card(y, 82, "AUTO-RECONNECT", "View status, last server and reconnect attempts.");
                }
                case ONLINE -> {
                    card(y, 112, "GLOBAL CHAT", "Share messages with other LSN+ users.");
                    smallText("/lsnchat <message>       /lsnchat history", x + 12, y + 48);
                    smallText("/lsnchat reply <id> <message>", x + 12, y + 68);
                    y += 124;
                    card(y, 112, "SHARED ENEMY LIST", "Add or remove names from the connected shared list.");
                    smallText("/lsnenemy add <player>       /lsnenemy remove <player>", x + 12, y + 48);
                    smallText("/lsnenemy list", x + 12, y + 68);
                    y += 124;
                    card(y, 70, "LOCAL CONFIG", "Your personal settings and keybinds stay on this device.");
                    smallText("Online features require a working connection to the LSN+ service.", x + 12, y + 46);
                }
            }
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }
}
