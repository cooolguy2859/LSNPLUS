package dev.cannonlines;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Draws each ping as a white diamond with its distance above it. */
public final class PingMarkers {
    private static final Matrix4f CAMERA = new Matrix4f();
    private static Vec3 cameraPos;

    private PingMarkers() {}

    public static void setCamera(Matrix4f matrix, Vec3 position) {
        CAMERA.set(matrix);
        cameraPos = position;
    }

    static void render(GuiGraphicsExtractor graphics, Vec3 own, Sharing sharing) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || cameraPos == null) return;
        for (Sharing.Ping ping : sharing.visiblePings(client)) draw(graphics, client.font, ping.position(), ping.player() + " ");
        if (own != null) draw(graphics, client.font, own, "");
    }

    private static void draw(GuiGraphicsExtractor graphics, Font font, Vec3 position, String name) {
        Vec3 relative = position.subtract(cameraPos);
        Vector4f point = new Vector4f((float) relative.x, (float) relative.y, (float) relative.z, 1.0F);
        CAMERA.transform(point);
        if (point.w <= 0.0F) return; // behind the camera
        float x = (point.x / point.w * 0.5F + 0.5F) * graphics.guiWidth();
        float y = (0.5F - point.y / point.w * 0.5F) * graphics.guiHeight();

        double distance = relative.length();
        float scale = (float) Mth.clamp(1.7 - 0.3 * Math.log10(Math.max(distance, 1.0)), 0.9, 1.7);
        String label = name + String.format("%.1fm", distance);
        int width = font.width(label);

        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(scale, scale);
        graphics.fill(-width / 2 - 2, -20, width - width / 2 + 2, -9, 0x60000000);
        graphics.text(font, label, -width / 2, -18, 0xFFFFFFFF, true);
        graphics.pose().rotate((float) (Math.PI / 4));
        graphics.pose().scale(0.5F, 0.5F);
        graphics.fill(-5, -5, 5, 5, 0xFFFFFFFF);
        graphics.pose().popMatrix();
    }
}
