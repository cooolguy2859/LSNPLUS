package net.lifesteal.lsnplus.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Accesses Minecraft's private normal attack method for the queued follow-up. */
@Mixin(value = Minecraft.class, remap = false)
public interface MinecraftAttackInvoker {
    @Invoker("startAttack")
    boolean lsnplus$invokeStartAttack();
}
