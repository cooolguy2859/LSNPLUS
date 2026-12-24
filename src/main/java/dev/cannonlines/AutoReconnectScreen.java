package dev.cannonlines;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Styled reconnect dashboard. */
public final class AutoReconnectScreen extends Screen {
    private final AutoReconnectManager manager;

    public AutoReconnectScreen(AutoReconnectManager manager) {
        super(Component.literal("LSN+ • Auto-Reconnect"));
        this.manager = manager;
    }

    @Override
    protected void init() {
        int center = width / 2;
        int top = height / 2;
        addRenderableWidget(Button.builder(
                Component.literal(manager.isEnabled() ? "Disable Auto-Reconnect" : "Enable Auto-Reconnect"),
                button -> {
                    manager.toggle(minecraft);
                    this.minecraft.gui.setScreen(new AutoReconnectScreen(manager));
                })
            .bounds(center - 112, top + 30, 224, 24).build());
        addRenderableWidget(Button.builder(Component.literal("Close"), button -> onClose())
            .bounds(center - 112, top + 62, 224, 22).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        int cardWidth = Math.min(460, width - 32);
        int cardHeight = 218;
        int left = (width - cardWidth) / 2;
        int top = (height - cardHeight) / 2;
        int accent = manager.isEnabled() ? 0xFF55D6B0 : 0xFFFFB45C;
        graphics.fill(0, 0, width, height, 0x99050A12);
        graphics.fill(left, top, left + cardWidth, top + cardHeight, 0xF10C111B);
        graphics.outline(left, top, cardWidth, cardHeight, 0xFF334358);
        graphics.fill(left, top, left + cardWidth, top + 3, accent);
        graphics.text(font, "LSN+ / NETWORK", left + 20, top + 18, 0xFF9AABBF, true);
        graphics.text(font, "AUTO-RECONNECT", left + 20, top + 38, 0xFFFFFFFF, true);
        graphics.fill(left + 18, top + 61, left + cardWidth - 18, top + 62, 0xFF334358);
        graphics.text(font, "STATUS", left + 20, top + 78, 0xFF9AABBF, true);
        graphics.text(font, manager.getStatus(), left + 20, top + 94, accent, true);
        graphics.text(font, "LAST SERVER", left + 20, top + 121, 0xFF9AABBF, true);
        graphics.text(font, manager.getServerName(), left + 20, top + 137, 0xFFE8F0FA, false);
        graphics.text(font, "RECONNECT ATTEMPTS", left + 20, top + 162, 0xFF9AABBF, true);
        graphics.text(font, Integer.toString(manager.getAttempts()), left + 20, top + 178, 0xFFE8F0FA, true);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
