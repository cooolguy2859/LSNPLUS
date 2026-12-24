package dev.cannonlines.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cannonlines.PingMarkers;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Captures the camera each frame so ping markers can be placed on the HUD. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Shadow @Final private GameRenderState gameRenderState;
    @Shadow private void bobHurt(CameraRenderState camera, PoseStack pose) {}
    @Shadow private void bobView(CameraRenderState camera, PoseStack pose) {}

    @Inject(method = "extract", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/Gui;extractRenderState(Lnet/minecraft/client/DeltaTracker;ZZ)V"))
    private void cannonlines$captureCamera(DeltaTracker delta, boolean advanceGameTime, CallbackInfo ci) {
        if (!advanceGameTime) return;
        CameraRenderState camera = gameRenderState.levelRenderState.cameraRenderState;
        PoseStack bob = new PoseStack();
        bobHurt(camera, bob);
        if (gameRenderState.optionsRenderState.bobView) bobView(camera, bob);
        Matrix4f matrix = new Matrix4f(camera.projectionMatrix).mul(bob.last().pose()).mul(camera.viewRotationMatrix);
        PingMarkers.setCamera(matrix, camera.pos);
    }
}
