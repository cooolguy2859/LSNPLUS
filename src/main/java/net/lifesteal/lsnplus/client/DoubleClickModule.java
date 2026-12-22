package net.lifesteal.lsnplus.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/** Fires two ordinary Minecraft attack inputs when G is pressed with an axe and shield. */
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
                        Component.literal("Double Click: hold an axe and shield first."));
                continue;
            }

            // First normal attack input immediately; queue the second a short moment later.
            client.startAttack();
            secondClickTicks = 3;
        }

        if (secondClickTicks > 0) {
            secondClickTicks--;
            if (secondClickTicks == 0) {
                boolean axe = String.valueOf(client.player.getMainHandItem().getItem())
                        .toLowerCase().contains("axe");
                boolean shield = client.player.getOffhandItem().is(Items.SHIELD);
                if (axe && shield) {
                    client.startAttack();
                } else {
                    client.player.sendOverlayMessage(
                            Component.literal("Double Click cancelled: axe or shield changed."));
                }
                secondClickTicks = -1;
            }
        }
    }
}
