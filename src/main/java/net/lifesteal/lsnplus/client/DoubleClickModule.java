package net.lifesteal.lsnplus.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Items;

/** Manual axe-and-shield timing helper; it never generates clicks or attacks. */
final class DoubleClickModule {
    private static KeyMapping activate;
    private static long cueUntil;
    private static String state = "Inactive";

    private DoubleClickModule() { }

    static void initialize() {
        activate = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lsnplus.double_click_assist", InputConstants.Type.KEYBOARD,
                InputConstants.KEY_G, KeyMapping.Category.MISC));
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.attachElementAfter(
                net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("lsnplus", "double_click_assist"),
                DoubleClickModule::renderHud);
    }

    static void tick(Minecraft client) {
        if (!LSNPlusClient.isEnabled() || client.player == null) return;
        while (activate.consumeClick()) {
            boolean axe = client.player.getMainHandItem().getItem() instanceof AxeItem;
            boolean shield = client.player.getOffhandItem().is(Items.SHIELD);
            if (!axe || !shield) {
                state = "Hold an axe and shield";
                client.player.sendOverlayMessage(Component.literal("Double Click: equip an axe and shield first."));
                return;
            }
            cueUntil = System.currentTimeMillis() + 450L;
            state = "Timing cue ready";
            client.player.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 0.45F, 1.7F);
            client.player.sendOverlayMessage(Component.literal("Double Click timing cue ready."));
        }
        if (System.currentTimeMillis() >= cueUntil && cueUntil != 0L) {
            cueUntil = 0L;
            state = "Ready";
        }
    }

    private static void renderHud(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        Minecraft client = Minecraft.getInstance();
        if (!LSNPlusClient.isEnabled() || client.player == null || client.gui.hud.isHidden()) return;
        if (cueUntil <= System.currentTimeMillis()) return;
        int x = 8;
        int y = 164;
        graphics.fill(x, y, x + 172, y + 20, 0xD92A6B52);
        graphics.fill(x, y, x + 172, y + 2, 0xFFFFD36A);
        graphics.text(client.font, Component.literal("DOUBLE CLICK • " + state),
                x + 6, y + 7, 0xFFFFFFFF, true);
    }
}
