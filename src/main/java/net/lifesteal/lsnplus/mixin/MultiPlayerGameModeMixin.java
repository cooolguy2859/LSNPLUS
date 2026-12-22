package net.lifesteal.lsnplus.mixin;

import net.lifesteal.lsnplus.client.DoubleClickModule;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MultiPlayerGameMode.class, remap = false)
abstract class MultiPlayerGameModeMixin {
    @Inject(method = "attack", at = @At("HEAD"))
    private void lsnplus$detectShieldAxeHit(Player player, Entity target, CallbackInfo ci) {
        DoubleClickModule.onAttack(player, target);
    }
}
