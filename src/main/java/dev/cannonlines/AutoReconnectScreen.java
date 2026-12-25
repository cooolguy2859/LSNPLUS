package dev.cannonlines;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Styled reconnect dashboard. */
public final class AutoReconnectScreen extends Screen {
    private final AutoReconnectManager manager;

    public AutoReconnectScreen(AutoReconnectManager manager) {
        super(Component.literal("LSN+ • Auto-Reconnect"));
        this.manager = manager;
    }

    private long openedAt;

    @Override
    protected void init() {
        if (openedAt == 0) {
            openedAt = System.nanoTime();
            Sounds.open();
        }
        int w = Math.min(320, width - 16);
        int left = (width - w) / 2;
        int bottom = (height + 200) / 2;
        int half = (w - 30) / 2;
        addRenderableWidget(new Theme.Button(left + 12, bottom - 32, half, 22,
            manager.isEnabled() ? "Turn off" : "Turn on", () -> {
                manager.toggle(minecraft);
                minecraft.gui.setScreen(new AutoReconnectScreen(manager));
            }));
        addRenderableWidget(new Theme.Button(left + w - 12 - half, bottom - 32, half, 22, "Close", this::onClose));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        int w = Math.min(320, width - 16);
        int left = (width - w) / 2;
        int top = (height - 200) / 2;
        int accent = manager.isEnabled() ? Theme.ACCENT : Theme.WARN;
        Theme.backdrop(graphics, width, height);
        graphics.pose().pushMatrix();
        graphics.pose().translate(0, (1 - Theme.opening(openedAt)) * 14);
        Theme.glow(graphics, left, top, w, 200);
        Theme.panel(graphics, left, top, w, 200, accent, 0xF4);
        Theme.shimmer(graphics, left, top, w);
        graphics.text(font, "AUTO-RECONNECT", left + 12, top + 14, Theme.TEXT, true);
        Theme.pill(graphics, font, manager.isEnabled() ? "ENABLED" : "DISABLED", left + w - 12, top + 12, accent);
        tile(graphics, left + 12, top + 32, w - 24, "STATUS", manager.getStatus(), accent);
        tile(graphics, left + 12, top + 70, w - 24, "LAST SERVER", manager.getServerName(), Theme.TEXT);
        tile(graphics, left + 12, top + 108, w - 24, "RECONNECT ATTEMPTS", Integer.toString(manager.getAttempts()), Theme.TEXT);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        graphics.pose().popMatrix();
    }

    private void tile(GuiGraphicsExtractor graphics, int x, int y, int w, String title, String value, int color) {
        Theme.round(graphics, x, y, w, 32, 0xFF151F31);
        graphics.fill(x + 1, y + 4, x + 3, y + 28, color);
        graphics.text(font, title, x + 9, y + 6, Theme.MUTED, false);
        graphics.text(font, font.plainSubstrByWidth(value, w - 16), x + 9, y + 19, color, false);
    }

    @Override
    public void onClose() {
        Sounds.close();
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
