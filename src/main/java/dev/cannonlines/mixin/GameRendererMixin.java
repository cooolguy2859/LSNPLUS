package dev.cannonlines.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cannonlines.PingMarkers;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Captures the camera each frame so ping markers can be placed on the HUD. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Shadow @Final private Camera mainCamera;
    @Shadow private float getFov(Camera camera, float partialTick, boolean useSettings) { return 0; }
    @Shadow private void bobHurt(PoseStack pose, float partialTick) {}
    @Shadow private void bobView(PoseStack pose, float partialTick) {}
    @Shadow public abstract Matrix4f getProjectionMatrix(float fov);

    @Inject(method = "render", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/Gui;render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V"))
    private void cannonlines$captureCamera(DeltaTracker delta, boolean advanceGameTime, CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        if (!advanceGameTime || client.level == null) return;
        float partial = delta.getGameTimeDeltaPartialTick(true);
        PoseStack bob = new PoseStack();
        bobHurt(bob, partial);
        if (client.options.bobView().get()) bobView(bob, partial);
        Matrix4f matrix = new Matrix4f(getProjectionMatrix(getFov(mainCamera, partial, true)))
            .mul(bob.last().pose())
            .rotate(mainCamera.rotation().conjugate(new Quaternionf()));
        PingMarkers.setCamera(matrix, mainCamera.position());
    }
}
