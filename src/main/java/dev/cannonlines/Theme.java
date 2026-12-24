package dev.cannonlines;

import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** The one look shared by every LSN+ screen and HUD panel. */
public final class Theme {
    public static final int ACCENT = 0xFF55D6B0;
    public static final int ACCENT_2 = 0xFF5B8CFF;
    public static final int DANGER = 0xFFFF5566;
    public static final int WARN = 0xFFFFB45C;
    public static final int TEXT = 0xFFEAF1FB;
    public static final int MUTED = 0xFF8FA0B8;
    public static final int EDGE = 0xFF2C3A50;

    private Theme() {}

    /** A rectangle with its corner pixels cut, which reads as rounded at GUI scale. */
    public static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x + 2, y, x + w - 2, y + 1, color);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, color);
        g.fill(x, y + 2, x + w, y + h - 2, color);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
    }

    /** Shadow, border, dark body and a two-colour accent line along the top. */
    public static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, int accent, int alpha) {
        round(g, x + 2, y + 3, w, h, 0x50000000);
        round(g, x, y, w, h, alpha << 24 | 0x2C3A50);
        g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, alpha << 24 | 0x152033, alpha << 24 | 0x0A0F1A);
        g.fill(x + 3, y + 1, x + w / 2, y + 3, accent);
        g.fill(x + w / 2, y + 1, x + w - 3, y + 3, ACCENT_2);
    }

    public static void backdrop(GuiGraphicsExtractor g, int w, int h) {
        g.fillGradient(0, 0, w, h, 0xB0060B16, 0xD0030509);
    }

    /** A small coloured tag; returns its width. */
    public static int pill(GuiGraphicsExtractor g, Font font, String text, int right, int y, int color) {
        int w = font.width(text) + 10;
        round(g, right - w, y, w, 12, 0x40000000 | color & 0xFFFFFF);
        g.text(font, text, right - w + 5, y + 2, color, false);
        return w;
    }

    /** A flat button with a hover highlight and an optional item icon. */
    public static class Button extends AbstractButton {
        private final Runnable action;
        private final ItemStack icon;
        private final BooleanSupplier selected;

        public Button(int x, int y, int w, int h, Component message, ItemStack icon, BooleanSupplier selected, Runnable action) {
            super(x, y, w, h, message);
            this.icon = icon;
            this.selected = selected;
            this.action = action;
        }

        public Button(int x, int y, int w, int h, String message, Runnable action) {
            this(x, y, w, h, Component.literal(message), ItemStack.EMPTY, () -> false, action);
        }

        @Override
        public void onPress(InputWithModifiers input) {
            action.run();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            Font font = Minecraft.getInstance().font;
            boolean on = selected.getAsBoolean();
            boolean hot = isHoveredOrFocused();
            round(g, getX(), getY(), getWidth(), getHeight(), hot ? ACCENT : on ? 0xFF3C6F78 : EDGE);
            round(g, getX() + 1, getY() + 1, getWidth() - 2, getHeight() - 2, on ? 0xFF1C3540 : hot ? 0xFF1D2A40 : 0xFF141D2D);
            if (on) g.fill(getX() + 1, getY() + 3, getX() + 3, getY() + getHeight() - 3, ACCENT);
            int color = on || hot ? TEXT : 0xFFC2CFE2;
            if (icon.isEmpty()) {
                g.centeredText(font, getMessage(), getX() + getWidth() / 2, getY() + (getHeight() - 8) / 2, color);
            } else {
                g.item(icon, getX() + 5, getY() + (getHeight() - 16) / 2);
                g.text(font, getMessage(), getX() + 24, getY() + (getHeight() - 8) / 2, color, false);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /** An on/off switch. */
    public static final class Switch extends Button {
        private final BooleanSupplier state;

        public Switch(int x, int y, String name, BooleanSupplier state, Runnable flip) {
            super(x, y, 40, 18, Component.literal(name), ItemStack.EMPTY, () -> false, flip);
            this.state = state;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            boolean on = state.getAsBoolean();
            round(g, getX(), getY(), getWidth(), getHeight(), isHoveredOrFocused() ? TEXT : on ? ACCENT : EDGE);
            round(g, getX() + 1, getY() + 1, getWidth() - 2, getHeight() - 2, on ? 0xFF1F5C50 : 0xFF182234);
            int knob = on ? getX() + getWidth() - 16 : getX() + 3;
            round(g, knob, getY() + 3, 13, 12, on ? ACCENT : MUTED);
        }
    }
}
