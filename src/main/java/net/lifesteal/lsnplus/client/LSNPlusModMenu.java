package net.lifesteal.lsnplus.client;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** Single master switch for LSN+ and its nested components. */
public final class LSNPlusModMenu implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return LSNPlusConfigScreen::new;
    }

    private static final class LSNPlusConfigScreen extends Screen {
        private final Screen parent;

        private LSNPlusConfigScreen(Screen parent) {
            super(Text.literal("LSN+ Settings"));
            this.parent = parent;
        }

        @Override
        protected void init() {
            int buttonWidth = 240;
            int x = (width - buttonWidth) / 2;
            int y = height / 2 - 18;

            addDrawableChild(ButtonWidget.builder(enabledLabel(), button -> {
                LSNPlusClient.setEnabled(!LSNPlusClient.isEnabled());
                button.setMessage(enabledLabel());
            }).dimensions(x, y, buttonWidth, 26).build());

            addDrawableChild(ButtonWidget.builder(Text.translatable("gui.done"),
                    button -> client.setScreen(parent))
                    .dimensions(x, y + 36, buttonWidth, 20).build());
        }

        private static Text enabledLabel() {
            return Text.literal("LSN+ " + (LSNPlusClient.isEnabled() ? "Enabled" : "Disabled")
                    + " — click to toggle everything");
        }
    }
}
