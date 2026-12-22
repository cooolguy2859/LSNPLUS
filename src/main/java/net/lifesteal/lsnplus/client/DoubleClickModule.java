package net.lifesteal.lsnplus.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** Adds one follow-up axe hit one client tick after hitting an actively raised shield. */
public final class DoubleClickModule {
    private static Entity pendingTarget;
    private static int ticksUntilFollowUp;
    private static boolean sendingFollowUp;

    private DoubleClickModule() { }

    public static void initialize() {
        ClientTickEvents.START_CLIENT_TICK.register(DoubleClickModule::tick);
    }

    /** Called by the client attack mixin before the original attack is sent. */
    public static void onAttack(Player player, Entity target) {
        Minecraft client = Minecraft.getInstance();
        if (!LSNPlusClient.isEnabled() || sendingFollowUp
                || player != client.player
                || !String.valueOf(player.getMainHandItem().getItem()).toLowerCase().contains("axe")
                || !(target instanceof LivingEntity livingTarget)
                || !livingTarget.isBlocking()) {
            return;
        }

        pendingTarget = target;
        ticksUntilFollowUp = 1;
    }

    private static void tick(Minecraft client) {
        if (!LSNPlusClient.isEnabled() || client.player == null
                || client.level == null || client.gameMode == null) {
            pendingTarget = null;
            ticksUntilFollowUp = 0;
            return;
        }

        if (pendingTarget == null) return;
        if (ticksUntilFollowUp > 0) {
            ticksUntilFollowUp--;
            if (ticksUntilFollowUp > 0) return;
        }

        Entity target = pendingTarget;
        pendingTarget = null;
        ticksUntilFollowUp = 0;

        if (!target.isAlive() || target.level() != client.level
                || !String.valueOf(client.player.getMainHandItem().getItem()).toLowerCase().contains("axe")) {
            return;
        }

        // Use the normal client attack path once; do not re-queue from this follow-up.
        sendingFollowUp = true;
        try {
            client.gameMode.attack(client.player, target);
            client.player.swing(InteractionHand.MAIN_HAND,
                    client.player.getItemInHand(InteractionHand.MAIN_HAND).getAttackAnimation(), true);
        } finally {
            sendingFollowUp = false;
        }
    }
}
