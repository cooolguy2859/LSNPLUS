package net.lifesteal.lsnplus.mixin;

import net.lifesteal.lsnplus.client.HotbarRepeat;
import net.lifesteal.lsnplus.client.HotbarRepeatConfig;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Iterator;

@Mixin(value = KeyboardHandler.class, remap = false)
abstract class KeyboardHandlerMixin {
    @Shadow @Final private Minecraft minecraft;

    @Unique private final ArrayList<KeyMapping> lsnplus$heldKeys = new ArrayList<>();
    @Unique private boolean lsnplus$spaceInterrupted;
    @Unique private int lsnplus$revision;

    @Inject(
            method = "keyPress",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/KeyMapping;click(Lcom/mojang/blaze3d/platform/InputConstants$Key;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void lsnplus$handlePress(long window, int action, KeyEvent event, CallbackInfo ci) {
        if (!HotbarRepeatConfig.isEnabled()) return;

        if (HotbarRepeatConfig.anyKeySwaps() && action == 1 && event.key() == 44) {
            lsnplus$heldKeys.removeIf(key -> !key.isDown());
            if (!lsnplus$heldKeys.isEmpty()) {
                lsnplus$spaceInterrupted = true;
                ((HotbarRepeat) lsnplus$heldKeys.getLast()).lsnplus$continueThroughSpace();
            }
        }

        KeyMapping[] hotbarKeys = minecraft.options.keyHotbarSlots;
        for (KeyMapping key : hotbarKeys) {
            if (!key.matches(event)) continue;

            if (action == -1 && HotbarRepeatConfig.fixBacklog()) {
                ((HotbarRepeat) key).lsnplus$coalesceRepeat();
                continue;
            }

            if (action == 1) {
                lsnplus$heldKeys.removeIf(previous -> !previous.isDown());
                if (lsnplus$heldKeys.isEmpty()) lsnplus$spaceInterrupted = false;

                for (KeyMapping previous : lsnplus$heldKeys) {
                    ((HotbarRepeat) previous).lsnplus$clearRepeat();
                }
                lsnplus$heldKeys.remove(key);
                lsnplus$heldKeys.add(key);
            }
        }
    }

    @Inject(method = "keyPress", at = @At("HEAD"))
    private void lsnplus$releaseRepeat(long window, int action, KeyEvent event, CallbackInfo ci) {
        if (lsnplus$revision != HotbarRepeatConfig.revision()) {
            lsnplus$revision = HotbarRepeatConfig.revision();
            lsnplus$heldKeys.clear();
            lsnplus$spaceInterrupted = false;
        }
        if (!HotbarRepeatConfig.isEnabled()) return;
        if (action != 0 || window != minecraft.getWindow().handle()) return;

        lsnplus$heldKeys.removeIf(key -> !key.isDown());
        boolean releasedLastHeldKey = !lsnplus$heldKeys.isEmpty()
                && lsnplus$heldKeys.getLast().matches(event);

        boolean hadPhysicalPress = false;
        for (KeyMapping key : minecraft.options.keyHotbarSlots) {
            if (!key.matches(event)) continue;
            HotbarRepeat repeat = (HotbarRepeat) key;
            hadPhysicalPress |= repeat.lsnplus$hasPhysicalPress();
            repeat.lsnplus$clearRepeat();
            lsnplus$heldKeys.remove(key);
        }

        if (!HotbarRepeatConfig.anyKeySwaps() || !releasedLastHeldKey
                || lsnplus$heldKeys.isEmpty() || minecraft.gui.screen() != null) {
            if (lsnplus$heldKeys.isEmpty()) lsnplus$spaceInterrupted = false;
            return;
        }

        LocalPlayer player = minecraft.player;
        if (player != null && (player.isSpectator()
                || (player.isCreative()
                && (minecraft.options.keySaveHotbarActivator.isDown()
                || minecraft.options.keyLoadHotbarActivator.isDown())))) {
            return;
        }

        HotbarRepeat held = (HotbarRepeat) lsnplus$heldKeys.getLast();
        if (lsnplus$spaceInterrupted) held.lsnplus$continueThroughSpace();
        held.lsnplus$returnAfterTap(hadPhysicalPress);
        if (lsnplus$heldKeys.isEmpty()) lsnplus$spaceInterrupted = false;
    }
}
