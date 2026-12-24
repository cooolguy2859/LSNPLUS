package dev.cannonlines;

import java.util.ArrayList;
import java.util.List;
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

    static void render(GuiGraphicsExtractor graphics, Vec3 own, PartyClient party) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || cameraPos == null) return;
        List<Vec3> positions = new ArrayList<>(party.visiblePings(client));
        if (own != null) positions.add(own);
        for (Vec3 position : positions) draw(graphics, client.font, position);
    }

    private static void draw(GuiGraphicsExtractor graphics, Font font, Vec3 position) {
        Vec3 relative = position.subtract(cameraPos);
        Vector4f point = new Vector4f((float) relative.x, (float) relative.y, (float) relative.z, 1.0F);
        CAMERA.transform(point);
        if (point.w <= 0.0F) return; // behind the camera
        float x = (point.x / point.w * 0.5F + 0.5F) * graphics.guiWidth();
        float y = (0.5F - point.y / point.w * 0.5F) * graphics.guiHeight();

        double distance = relative.length();
        float scale = (float) Mth.clamp(1.7 - 0.3 * Math.log10(Math.max(distance, 1.0)), 0.9, 1.7);
        String label = String.format("%.1fm", distance);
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
