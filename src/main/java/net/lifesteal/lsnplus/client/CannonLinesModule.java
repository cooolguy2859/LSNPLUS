package net.lifesteal.lsnplus.client;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import dev.cannonlines.CannonLinesClient;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.network.chat.Component;

import java.util.Set;

/** LSN+ CannonLines client features. */
final class CannonLinesModule {
    private static final Set<String> DEVELOPERS = Set.of("vyteisgay", "_______R________");
    private static boolean trailsEnabled = true;
    private static boolean hitBlockEnabled = true;
    private static int tick;

    private CannonLinesModule() { }

    static void initialize() {
        trailsEnabled = CannonLinesClient.getSavedBoolean("module.trails", true);
        hitBlockEnabled = CannonLinesClient.getSavedBoolean("module.hit_block", true);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommandManager.literal("cannondev").executes(context -> {
                if (!isDeveloper()) {
                    context.getSource().sendFeedback(Component.literal("You are not on the LSN+ developer list."));
                    return 0;
                }
                context.getSource().sendFeedback(Component.literal("LSN+ developer tools: trails="
                        + (CannonLinesClient.isLinesEnabled() ? "ON" : "OFF") + ", hit-block=" + (hitBlockEnabled ? "ON" : "OFF")));
                return Command.SINGLE_SUCCESS;
            }).then(ClientCommandManager.literal("trails").then(ClientCommandManager.argument("state", StringArgumentType.word())
                    .executes(context -> {
                        if (!isDeveloper()) return 0;
                        String state = StringArgumentType.getString(context, "state");
                        if (!state.equalsIgnoreCase("on") && !state.equalsIgnoreCase("off")) return 0;
                        trailsEnabled = state.equalsIgnoreCase("on");
                        CannonLinesClient.setLinesEnabled(trailsEnabled);
                        context.getSource().sendFeedback(Component.literal("Cannon trails " + state.toUpperCase()));
                        return Command.SINGLE_SUCCESS;
                    }))));
            dispatcher.register(ClientCommandManager.literal("cannon").then(ClientCommandManager.literal("hitblock")
                    .then(ClientCommandManager.literal("on").executes(context -> {
                        hitBlockEnabled = true;
                        CannonLinesClient.setPlacementGuideEnabled(true);
                        context.getSource().sendFeedback(Component.literal("Cannon hit-block marker ON"));
                        return Command.SINGLE_SUCCESS;
                    })).then(ClientCommandManager.literal("off").executes(context -> {
                        hitBlockEnabled = false;
                        CannonLinesClient.setPlacementGuideEnabled(false);
                        context.getSource().sendFeedback(Component.literal("Cannon hit-block marker OFF"));
                        return Command.SINGLE_SUCCESS;
                    }))));
        });
    }

    static boolean isTrailsEnabled() { return trailsEnabled; }

    static void setTrailsEnabled(boolean enabled) {
        trailsEnabled = enabled;
        CannonLinesClient.setSavedBoolean("module.trails", enabled);
    }

    static boolean isHitBlockEnabled() { return hitBlockEnabled; }

    static void setHitBlockEnabled(boolean enabled) {
        hitBlockEnabled = enabled;
        CannonLinesClient.setSavedBoolean("module.hit_block", enabled);
        dev.cannonlines.CannonLinesClient.setPlacementGuideEnabled(enabled);
    }

    private static boolean isDeveloper() {
        Minecraft client = Minecraft.getInstance();
        String name = client.player == null ? "" : client.player.getGameProfile().name();
        return DEVELOPERS.stream().anyMatch(name::equalsIgnoreCase);
    }

    static void tick(Minecraft client, int currentTick) {
        tick = currentTick;
        if (!LSNPlusClient.isEnabled()) return;
        if (client.player == null || client.level == null) return;

        dev.cannonlines.CannonLinesClient.tickCannons(client, trailsEnabled && CannonLinesClient.isLinesEnabled());
        if (hitBlockEnabled && currentTick % 2 == 0) markTargetBlock(client);
    }

    private static void markTargetBlock(Minecraft client) {
        // Direct calls: the game's names are different in the released client, so looking them up by name fails.
        if (tick % 4 == 0 && client.player.pick(128.0, 1.0F, false) instanceof BlockHitResult hit) {
            BlockPos pos = hit.getBlockPos();
            client.level.addParticle(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 0, 0.01, 0);
        }
    }
}
