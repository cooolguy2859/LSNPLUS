package net.lifesteal.lsnplus.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/** Sends two normal Minecraft attack inputs after the player presses G. */
final class DoubleClickModule {
    private static KeyMapping activate;
    private static int secondClickTicks = -1;

    private DoubleClickModule() { }

    static void initialize() {
        activate = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lsnplus.double_click_auto", InputConstants.Type.KEYBOARD,
                InputConstants.KEY_G, KeyMapping.Category.MISC));
    }

    static void tick(Minecraft client) {
        if (!LSNPlusClient.isEnabled() || client.player == null) {
            secondClickTicks = -1;
            return;
        }

        while (activate.consumeClick()) {
            boolean axe = String.valueOf(client.player.getMainHandItem().getItem())
                    .toLowerCase().contains("axe");
            boolean shield = client.player.getOffhandItem().is(Items.SHIELD);
            if (!axe || !shield) {
                secondClickTicks = -1;
                client.player.sendOverlayMessage(
                        Component.literal("Auto Double Click: equip an axe and shield first."));
                continue;
            }

            // First normal attack now; second normal attack three client ticks later.
            client.startAttack();
            secondClickTicks = 3;
            client.player.sendOverlayMessage(Component.literal("Auto Double Click activated."));
        }

        if (secondClickTicks > 0) {
            secondClickTicks--;
            if (secondClickTicks == 0) {
                if (client.player.getMainHandItem().getItem().toString().toLowerCase().contains("axe")
                        && client.player.getOffhandItem().is(Items.SHIELD)) {
                    client.startAttack();
                    client.player.sendOverlayMessage(Component.literal("Auto Double Click complete."));
                } else {
                    client.player.sendOverlayMessage(Component.literal("Auto Double Click cancelled: axe/shield changed."));
                }
                secondClickTicks = -1;
            }
        }
    }
}
