package dev.cannonlines;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Drag a panel to move it; drag its edges or corners to resize it. */
final class HudEditorScreen extends Screen {
    private final Map<Hud.Panel, Hud.Bounds> bounds = new EnumMap<>(Hud.Panel.class);
    private Hud.Panel selected = Hud.Panel.ENEMY;
    private boolean dragging;
    private boolean resizing;
    private int dragX;
    private int dragY;
    private double offsetX;
    private double offsetY;
    private double resizeStartX;
    private double resizeStartY;
    private int resizeStartScale;
    private Hud.Bounds resizeStartBounds;
    private ResizeEdge resizeEdge = ResizeEdge.NONE;

    private enum ResizeEdge {
        NONE, LEFT, RIGHT, TOP, BOTTOM, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT;
        boolean west() { return this == LEFT || this == TOP_LEFT || this == BOTTOM_LEFT; }
        boolean east() { return this == RIGHT || this == TOP_RIGHT || this == BOTTOM_RIGHT; }
        boolean north() { return this == TOP || this == TOP_LEFT || this == TOP_RIGHT; }
        boolean south() { return this == BOTTOM || this == BOTTOM_LEFT || this == BOTTOM_RIGHT; }
        boolean horizontal() { return west() || east(); }
        boolean vertical() { return north() || south(); }
    }

    HudEditorScreen() {
        super(Component.literal("HUD Editor"));
    }

    private long openedAt;

    @Override
    protected void init() {
        if (openedAt == 0) {
            openedAt = System.nanoTime();
            Sounds.open();
        }
        int center = width / 2;
        int row = height / 2;
        addRenderableWidget(new Theme.Button(center - 102, row, 100, 20, "- Smaller", () -> selected.setScale(selected.scale() - 10)));
        addRenderableWidget(new Theme.Button(center + 2, row, 100, 20, "+ Bigger", () -> selected.setScale(selected.scale() + 10)));
        addRenderableWidget(new Theme.Button(center - 102, row + 24, 100, 20, "Reset", () -> selected.reset()));
        addRenderableWidget(new Theme.Button(center + 2, row + 24, 100, 20, "Done", this::onClose));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        Theme.backdrop(graphics, width, height);
        for (int x = width / 2 % 20; x < width; x += 20) graphics.fill(x, 0, x + 1, height, 0x14FFFFFF);
        for (int y = height / 2 % 20; y < height; y += 20) graphics.fill(0, y, width, y + 1, 0x14FFFFFF);
        Theme.glow(graphics, width / 2 - 170, height / 2 - 46, 340, 98);
        Theme.panel(graphics, width / 2 - 170, height / 2 - 46, 340, 98, Theme.ACCENT, 0xF4);
        graphics.centeredText(font, "HUD EDITOR", width / 2, height / 2 - 38, Theme.TEXT);
        graphics.centeredText(font, "Drag to move  \u2022  drag edges to resize  \u2022  scroll to scale", width / 2, height / 2 - 26, Theme.MUTED);
        graphics.centeredText(font, "Selected: " + selected.title + " (" + selected.scale() + "%)", width / 2, height / 2 - 13, Theme.ACCENT);
        bounds.clear();
        for (Hud.Panel panel : Hud.Panel.values()) {
            Hud.Bounds b = Hud.draw(panel, graphics, minecraft);
            bounds.put(panel, b);
            if (panel == selected) {
                graphics.outline(b.x() - 1, b.y() - 1, b.width() + 2, b.height() + 2, 0xFF70E0C0);
                drawResizeHandles(graphics, b);
            }
        }
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private static void drawResizeHandles(GuiGraphicsExtractor graphics, Hud.Bounds b) {
        int color = 0xFF70E0C0;
        int midX = b.x() + b.width() / 2;
        int midY = b.y() + b.height() / 2;
        graphics.fill(midX - 4, b.y() - 3, midX + 4, b.y() + 3, color);
        graphics.fill(midX - 4, b.y() + b.height() - 3, midX + 4, b.y() + b.height() + 3, color);
        graphics.fill(b.x() - 3, midY - 4, b.x() + 3, midY + 4, color);
        graphics.fill(b.x() + b.width() - 3, midY - 4, b.x() + b.width() + 3, midY + 4, color);
        graphics.fill(b.x() - 3, b.y() - 3, b.x() + 3, b.y() + 3, color);
        graphics.fill(b.x() + b.width() - 3, b.y() - 3, b.x() + b.width() + 3, b.y() + 3, color);
        graphics.fill(b.x() - 3, b.y() + b.height() - 3, b.x() + 3, b.y() + b.height() + 3, color);
        graphics.fill(b.x() + b.width() - 3, b.y() + b.height() - 3,
                b.x() + b.width() + 3, b.y() + b.height() + 3, color);
    }

    private static boolean grabbable(Hud.Bounds b, double x, double y) {
        return x >= b.x() - 5 && x <= b.x() + b.width() + 5 && y >= b.y() - 5 && y <= b.y() + b.height() + 5;
    }

    private Hud.Panel panelAt(double x, double y) {
        for (Map.Entry<Hud.Panel, Hud.Bounds> entry : bounds.entrySet()) {
            if (grabbable(entry.getValue(), x, y)) return entry.getKey();
        }
        return null;
    }

    /** Edges are grabbed from just outside the panel, leaving its inside free for moving. */
    private static ResizeEdge edgeAt(Hud.Bounds b, double x, double y) {
        if (!grabbable(b, x, y)) return ResizeEdge.NONE;
        int insideX = Math.min(3, b.width() / 6);
        int insideY = Math.min(3, b.height() / 6);
        boolean left = x <= b.x() + insideX;
        boolean right = x >= b.x() + b.width() - insideX;
        boolean top = y <= b.y() + insideY;
        boolean bottom = y >= b.y() + b.height() - insideY;
        if (top && left) return ResizeEdge.TOP_LEFT;
        if (top && right) return ResizeEdge.TOP_RIGHT;
        if (bottom && left) return ResizeEdge.BOTTOM_LEFT;
        if (bottom && right) return ResizeEdge.BOTTOM_RIGHT;
        if (left) return ResizeEdge.LEFT;
        if (right) return ResizeEdge.RIGHT;
        if (top) return ResizeEdge.TOP;
        if (bottom) return ResizeEdge.BOTTOM;
        return ResizeEdge.NONE;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubleClick) {
        Hud.Panel panel = panelAt(click.x(), click.y());
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT && panel != null) {
            selected = panel;
            Hud.Bounds b = bounds.get(panel);
            resizeEdge = edgeAt(b, click.x(), click.y());
            if (resizeEdge != ResizeEdge.NONE) {
                resizing = true;
                resizeStartX = click.x();
                resizeStartY = click.y();
                resizeStartScale = selected.scale();
                resizeStartBounds = b;
                Sounds.grab();
                return true;
            }
            // Alerts are anchored by their bottom-right corner.
            dragX = panel == Hud.Panel.ALERTS ? b.x() + b.width() : b.x();
            dragY = panel == Hud.Panel.ALERTS ? b.y() + b.height() : b.y();
            offsetX = click.x() - dragX;
            offsetY = click.y() - dragY;
            dragging = true;
            Sounds.grab();
            return true;
        }
        return super.mouseClicked(click, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        if (resizing && resizeStartBounds != null) {
            double dx = click.x() - resizeStartX;
            double dy = click.y() - resizeStartY;
            double horizontal = resizeEdge.east() ? dx : -dx;
            double vertical = resizeEdge.south() ? dy : -dy;
            double horizontalRatio = horizontal / Math.max(1, resizeStartBounds.width());
            double verticalRatio = vertical / Math.max(1, resizeStartBounds.height());
            double ratio = resizeEdge.horizontal() && resizeEdge.vertical()
                    ? (horizontalRatio + verticalRatio) / 2.0
                    : resizeEdge.horizontal() ? horizontalRatio : verticalRatio;
            int nextScale = Math.max(Hud.MIN_SCALE, Math.min(Hud.MAX_SCALE,
                    resizeStartScale + (int) Math.round(ratio * resizeStartScale)));
            int scaleChange = nextScale - resizeStartScale;
            int widthChange = (int) Math.round(resizeStartBounds.width() * scaleChange / (double) resizeStartScale);
            int heightChange = (int) Math.round(resizeStartBounds.height() * scaleChange / (double) resizeStartScale);

            int anchorX = selected == Hud.Panel.ALERTS
                    ? resizeStartBounds.x() + resizeStartBounds.width() : resizeStartBounds.x();
            int anchorY = selected == Hud.Panel.ALERTS
                    ? resizeStartBounds.y() + resizeStartBounds.height() : resizeStartBounds.y();
            if (selected == Hud.Panel.ENEMY) {
                if (resizeEdge.west()) anchorX -= widthChange;
                if (resizeEdge.north()) anchorY -= heightChange;
            } else {
                if (resizeEdge.east()) anchorX += widthChange;
                if (resizeEdge.south()) anchorY += heightChange;
            }
            selected.setScale(nextScale);
            selected.moveTo(anchorX, anchorY, width, height);
            return true;
        }
        if (!dragging) return super.mouseDragged(click, deltaX, deltaY);
        selected.moveTo((int) (click.x() - offsetX), (int) (click.y() - offsetY), width, height);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (dragging || resizing) Sounds.drop();
        dragging = false;
        resizing = false;
        resizeEdge = ResizeEdge.NONE;
        resizeStartBounds = null;
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        Hud.Panel panel = panelAt(x, y);
        if (panel == null) return super.mouseScrolled(x, y, scrollX, scrollY);
        selected = panel;
        panel.setScale(panel.scale() + (scrollY > 0 ? 10 : -10));
        Sounds.step();
        return true;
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
