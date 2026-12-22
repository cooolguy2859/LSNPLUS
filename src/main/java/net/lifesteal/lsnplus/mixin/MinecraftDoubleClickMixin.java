package net.lifesteal.lsnplus.mixin;

import net.lifesteal.lsnplus.client.LSNPlusClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Ports DoubleClick 1.0.1 into LSN+:
 * when an axe attack targets a living entity blocking with its offhand shield,
 * queue one normal follow-up attack two client ticks later.
 */
@Mixin(value = Minecraft.class, remap = false)
abstract class MinecraftDoubleClickMixin {
    @Unique
    private final List<QueuedAttack> lsnplus$queuedAttacks = new ArrayList<>();

    @Unique
    private boolean lsnplus$executingQueuedAttack;

    @Inject(method = "startAttack", at = @At("HEAD"))
    private void lsnplus$queueFollowUp(CallbackInfoReturnable<Boolean> cir) {
        Minecraft client = (Minecraft) (Object) this;
        if (lsnplus$executingQueuedAttack || !LSNPlusClient.isEnabled()
                || client.player == null || client.gui.screen() != null) {
            return;
        }

        if (!String.valueOf(client.player.getMainHandItem().getItem())
                .toLowerCase().contains("axe")) {
            return;
        }

        if (!(client.hitResult instanceof EntityHitResult entityHit)) {
            return;
        }

        Entity target = entityHit.getEntity();
        if (!(target instanceof LivingEntity livingTarget) || !livingTarget.isAlive()) {
            return;
        }

        if (livingTarget.isBlocking() && livingTarget.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD)) {
            lsnplus$queuedAttacks.add(new QueuedAttack(target.getId(), 2));
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void lsnplus$processQueuedAttacks(CallbackInfo ci) {
        Minecraft client = (Minecraft) (Object) this;
        if (!LSNPlusClient.isEnabled() || client.player == null
                || client.level == null || client.gui.screen() != null) {
            lsnplus$queuedAttacks.clear();
            return;
        }

        if (lsnplus$queuedAttacks.isEmpty()) return;

        Iterator<QueuedAttack> iterator = lsnplus$queuedAttacks.iterator();
        while (iterator.hasNext()) {
            QueuedAttack queued = iterator.next();
            queued.ticksRemaining--;
            if (queued.ticksRemaining > 0) continue;

            iterator.remove();
            lsnplus$performFollowUp(client, queued.targetEntityId);
        }
    }

    @Unique
    private void lsnplus$performFollowUp(Minecraft client, int targetEntityId) {
        if (client.player == null || client.level == null || client.gui.screen() != null
                || !String.valueOf(client.player.getMainHandItem().getItem())
                        .toLowerCase().contains("axe")
                || !(client.hitResult instanceof EntityHitResult entityHit)) {
            return;
        }

        Entity target = client.level.getEntity(targetEntityId);
        if (!(target instanceof LivingEntity livingTarget) || !livingTarget.isAlive()
                || entityHit.getEntity().getId() != targetEntityId) {
            return;
        }

        lsnplus$executingQueuedAttack = true;
        try {
            ((MinecraftAttackInvoker) (Object) this).lsnplus$invokeStartAttack();
        } finally {
            lsnplus$executingQueuedAttack = false;
        }
    }

    @Unique
    private static final class QueuedAttack {
        private final int targetEntityId;
        private int ticksRemaining;

        private QueuedAttack(int targetEntityId, int ticksRemaining) {
            this.targetEntityId = targetEntityId;
            this.ticksRemaining = ticksRemaining;
        }
    }
}
