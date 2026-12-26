package dev.cannonlines;

import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.sounds.SoundManager;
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

    /** 0 to 1 over the first moments of a screen, slowing as it arrives. */
    public static float opening(long openedNanos) {
        float t = Math.min(1.0F, (System.nanoTime() - openedNanos) / 180_000_000.0F);
        return 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
    }

    /** Moves a value towards its target at the same speed at any frame rate. */
    public static float approach(float value, float target, long sinceNanos) {
        float step = Math.min(1.0F, (System.nanoTime() - sinceNanos) / 1_000_000_000.0F * 16.0F);
        return value + (target - value) * step;
    }

    public static int mix(int from, int to, float t) {
        int mixed = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int a = from >>> shift & 0xFF;
            int b = to >>> shift & 0xFF;
            mixed |= Math.round(a + (b - a) * t) << shift;
        }
        return mixed;
    }

    /** A soft halo around a screen's panel and a light that runs along its top line. */
    public static void glow(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        for (int i = 1; i <= 3; i++) {
            round(g, x - i, y - i, w + i * 2, h + i * 2, (0x1C - i * 6) << 24 | ACCENT_2 & 0xFFFFFF);
        }
    }

    public static void shimmer(GuiGraphicsExtractor g, int x, int y, int w) {
        int travel = w - 46;
        int at = x + 3 + (int) (System.nanoTime() / 8_000_000L % (travel * 2L));
        if (at < x + 3 + travel) g.fillGradient(at, y + 1, at + 40, y + 3, 0x90FFFFFF, 0x50FFFFFF);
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
        private float hover;
        /** Null until first drawn, so a screen that opens under the mouse stays quiet. */
        private Boolean wasUnderMouse;
        private long lastFrame = System.nanoTime();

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
        public void playDownSound(SoundManager sounds) {
            Sounds.click();
        }

        /** How far the hover highlight has faded in. */
        float hover() {
            if (wasUnderMouse != null && !wasUnderMouse && isHovered() && active) Sounds.hover();
            wasUnderMouse = isHovered();
            hover = approach(hover, isHoveredOrFocused() ? 1.0F : 0.0F, lastFrame);
            lastFrame = System.nanoTime();
            return hover;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            Font font = Minecraft.getInstance().font;
            boolean on = selected.getAsBoolean();
            boolean hot = isHoveredOrFocused();
            float fade = hover();
            round(g, getX(), getY(), getWidth(), getHeight(), mix(on ? 0xFF3C6F78 : EDGE, ACCENT, fade));
            g.fillGradient(getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + getHeight() - 1,
                mix(on ? 0xFF22424D : 0xFF192438, 0xFF263857, fade), mix(on ? 0xFF172C36 : 0xFF111929, 0xFF18243A, fade));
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

    /** A button of the tab list, which turns a page. */
    public static final class Tab extends Button {
        public Tab(int x, int y, int w, int h, Component message, ItemStack icon, BooleanSupplier selected, Runnable action) {
            super(x, y, w, h, message, icon, selected, action);
        }

        @Override
        public void playDownSound(SoundManager sounds) {
            Sounds.tab();
        }
    }

    /** An on/off switch. */
    public static final class Switch extends Button {
        private final BooleanSupplier state;
        /** Where the knob is, from off (0) to on (1). */
        private float knob = -1.0F;
        private long moved = System.nanoTime();

        public Switch(int x, int y, String name, BooleanSupplier state, Runnable flip) {
            super(x, y, 40, 18, Component.literal(name), ItemStack.EMPTY, () -> false, flip);
            this.state = state;
        }

        @Override
        public void playDownSound(SoundManager sounds) {
            Sounds.switched(!state.getAsBoolean());
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            boolean on = state.getAsBoolean();
            knob = knob < 0 ? on ? 1.0F : 0.0F : approach(knob, on ? 1.0F : 0.0F, moved);
            moved = System.nanoTime();
            round(g, getX(), getY(), getWidth(), getHeight(), mix(mix(EDGE, ACCENT, knob), TEXT, hover()));
            round(g, getX() + 1, getY() + 1, getWidth() - 2, getHeight() - 2, mix(0xFF182234, 0xFF1F5C50, knob));
            int at = getX() + 3 + Math.round(knob * (getWidth() - 19));
            round(g, at, getY() + 3, 13, 12, mix(MUTED, ACCENT, knob));
        }
    }
}
