package net.lifesteal.lsnplus.mixin;

import net.lifesteal.lsnplus.client.HotbarRepeat;
import net.lifesteal.lsnplus.client.HotbarRepeatConfig;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = KeyMapping.class, remap = false)
abstract class KeyMappingMixin implements HotbarRepeat {
    @Shadow private int clickCount;
    @Shadow private boolean isDown;

    @Unique private boolean lsnplus$pendingRepeat;
    @Unique private boolean lsnplus$deferredReturn;
    @Unique private boolean lsnplus$spaceRepeat;
    @Unique private long lsnplus$lastNativeRepeat;
    @Unique private long lsnplus$repeatInterval = 33_333_333L;
    @Unique private long lsnplus$nextRepeat;

    @Override
    public void lsnplus$continueThroughSpace() {
        lsnplus$spaceRepeat = true;
        lsnplus$nextRepeat = System.nanoTime() + lsnplus$repeatInterval;
    }

    @Override
    public void lsnplus$coalesceRepeat() {
        if (clickCount <= 0) return;
        clickCount--;
        lsnplus$pendingRepeat = !lsnplus$deferredReturn;

        long now = System.nanoTime();
        long interval = now - lsnplus$lastNativeRepeat;
        if (lsnplus$lastNativeRepeat != 0L && interval >= 5_000_000L && interval <= 200_000_000L) {
            lsnplus$repeatInterval = interval;
        }
        lsnplus$lastNativeRepeat = now;
        lsnplus$nextRepeat = now + lsnplus$repeatInterval;
    }

    @Override
    public void lsnplus$clearRepeat() {
        lsnplus$pendingRepeat = false;
        lsnplus$deferredReturn = false;
        lsnplus$spaceRepeat = false;
        lsnplus$lastNativeRepeat = 0L;
    }

    @Override
    public boolean lsnplus$hasPhysicalPress() {
        return clickCount > 0;
    }

    @Override
    public void lsnplus$returnAfterTap(boolean alreadyPressed) {
        lsnplus$pendingRepeat = !alreadyPressed;
        lsnplus$deferredReturn = alreadyPressed;
    }

    @Inject(method = "consumeClick", at = @At("RETURN"), cancellable = true)
    private void lsnplus$consumeRepeat(CallbackInfoReturnable<Boolean> cir) {
        if (!HotbarRepeatConfig.isEnabled()) {
            lsnplus$clearRepeat();
            return;
        }

        if (lsnplus$deferredReturn) {
            lsnplus$deferredReturn = false;
            lsnplus$pendingRepeat = true;
            return;
        }

        if (lsnplus$pendingRepeat) {
            lsnplus$pendingRepeat = false;
            cir.setReturnValue(true);
        }

        if (lsnplus$spaceRepeat && isDown) {
            long now = System.nanoTime();
            if (!cir.getReturnValueZ() && now < lsnplus$nextRepeat) return;
            lsnplus$nextRepeat = now + lsnplus$repeatInterval;
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "release", at = @At("HEAD"))
    private void lsnplus$resetRepeat(CallbackInfo ci) {
        lsnplus$clearRepeat();
    }
}
