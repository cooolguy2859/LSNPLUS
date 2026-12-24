package dev.cannonlines.mixin;

import dev.cannonlines.HubJoin;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Forgets the previous server's tab list footer when a new one is joined. */
@Mixin(ClientPacketListener.class)
public class LoginFooterMixin {
    @Inject(method = "handleLogin", at = @At("HEAD"))
    private void lsnplus$login(ClientboundLoginPacket packet, CallbackInfo info) {
        HubJoin.footer(null);
    }
}
