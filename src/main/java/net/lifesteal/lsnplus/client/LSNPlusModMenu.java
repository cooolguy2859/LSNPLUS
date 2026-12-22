package net.lifesteal.lsnplus.client;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Single master switch for the complete LSN+ client. */
public final class LSNPlusModMenu implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return LSNPlusConfigScreen::new;
    }

    private static final class LSNPlusConfigScreen extends Screen {
        private final Screen parent;

        private LSNPlusConfigScreen(Screen parent) {
            super(Component.literal("LSN+ Settings"));
            this.parent = parent;
        }

        @Override
        protected void init() {
            int width = 240;
            int x = (this.width - width) / 2;
            int y = this.height / 2 - 18;

            this.addRenderableWidget(Button.builder(enabledLabel(), button -> {
                LSNPlusClient.setEnabled(!LSNPlusClient.isEnabled());
                button.setMessage(enabledLabel());
            }).bounds(x, y, width, 26).build());

            this.addRenderableWidget(Button.builder(Component.translatable("gui.done"),
                    button -> this.minecraft.gui.setScreen(parent))
                    .bounds(x, y + 36, width, 20).build());
        }

        private static Component enabledLabel() {
            return Component.literal("LSN+ " + (LSNPlusClient.isEnabled() ? "Enabled" : "Disabled")
                    + " — click to toggle everything");
        }
    }
}
