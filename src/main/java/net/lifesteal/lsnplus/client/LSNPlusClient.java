package net.lifesteal.lsnplus.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import com.mojang.blaze3d.platform.InputConstants;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class LSNPlusClient implements ClientModInitializer {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("lsnplus.json");
    private static Config config = new Config();
    private static KeyMapping toggleHud;
    private static KeyMapping cyclePriority;
    private static KeyMapping doubleClickAssist;
    private static long doubleClickCueUntil;
    private static int tickCount;

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    private static final String[] ARMOR_NAMES = {"Helmet", "Chestplate", "Leggings", "Boots"};

    @Override
    public void onInitializeClient() {
        loadConfig();

        toggleHud = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lsnplus.toggle_hud", InputConstants.Type.KEYSYM, InputConstants.KEY_H, KeyMapping.Category.MISC));
        cyclePriority = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lsnplus.cycle_priority", InputConstants.Type.KEYSYM, InputConstants.KEY_J, KeyMapping.Category.MISC));
        doubleClickAssist = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lsnplus.double_click_assist", InputConstants.Type.KEYSYM, InputConstants.KEY_G, KeyMapping.Category.MISC));

        ClientTickEvents.START_CLIENT_TICK.register(PhoneGameModule::tickStart);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            tickCount++;

            while (toggleHud.consumeClick()) {
                setEnabled(!config.enabled);
                if (client.player != null) client.player.displayClientMessage(
                        Component.literal("LSN+ " + (config.enabled ? "enabled" : "disabled")), true);
            }
            while (cyclePriority.consumeClick()) {
                config.priority = (config.priority + 1) % 4;
                saveConfig();
                if (client.player != null) client.player.displayClientMessage(
                        Component.literal("LSN+ priority: " + ARMOR_NAMES[config.priority]), true);
            }
            while (doubleClickAssist.consumeClick()) {
                runDoubleClickCue(client);
            }

            if (config.enabled) {
                CannonTrailModule.tick(client, tickCount);
                PhoneGameModule.tickEnd(client);
                SharedCommunityClient.tick(client, tickCount);
            }
        });

        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("lsnplus", "smart_mending"),
                LSNPlusClient::renderHud);
    }

    private static void runDoubleClickCue(Minecraft client) {
        if (!config.enabled || client.player == null) return;
        ItemStack mainHand = client.player.getMainHandItem();
        ItemStack offHand = client.player.getOffhandItem();
        boolean axe = mainHand.getItem() instanceof net.minecraft.world.item.AxeItem;
        boolean shield = offHand.is(Items.SHIELD);
        if (axe && shield) {
            doubleClickCueUntil = System.currentTimeMillis() + 450L;
            client.player.displayClientMessage(Component.literal(
                    "LSN+ Double Click: timing cue ready — perform your follow-up manually."), true);
            client.player.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 0.45F, 1.7F);
        } else {
            client.player.displayClientMessage(Component.literal(
                    "Double Click requires an axe in your main hand and a shield in your offhand."), true);
        }
    }

    private static void renderHud(GuiGraphicsExtractor graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (!config.enabled || !config.showMendingHud || mc.player == null || mc.gui.getGuiTicks() < 0) return;

        List<ArmorInfo> armor = getArmorInfo(mc);
        int x = config.x;
        int y = config.y;
        int width = 190;
        int height = 19 + armor.size() * 13 + 19;
        graphics.fill(x, y, x + width, y + height, config.backgroundColor);
        graphics.fill(x, y, x + width, y + 2, config.accentColor);
        graphics.text(mc.font, Component.literal("LSN+  SMART MENDING"), x + 7, y + 6, config.textColor, true);

        int lineY = y + 22;
        for (ArmorInfo info : armor) {
            int color = info.mending ? (info.missing == 0 ? 0xFF55FF77 : config.textColor) : 0xFF888888;
            String status = !info.hasItem ? "Empty" : !info.mending ? "No Mending" :
                    info.missing == 0 ? "Full" : info.bottles + " XP bottles approx.";
            String marker = info.slotIndex == config.priority ? " > " : "   ";
            graphics.text(mc.font, Component.literal(marker + info.name + ": " + status),
                    x + 7, lineY, color, true);
            lineY += 13;
        }

        int bottles = countBottles(mc);
        int total = armor.stream().filter(a -> a.mending && a.missing > 0)
                .mapToInt(a -> a.bottles).sum();
        graphics.text(mc.font, Component.literal("XP bottles: " + bottles + " | Est. total: " + total),
                x + 7, lineY + 2, config.accentTextColor, true);

        if (System.currentTimeMillis() < doubleClickCueUntil) {
            graphics.fill(x, y + height + 4, x + width, y + height + 22, 0xD92A6B52);
            graphics.text(mc.font, Component.literal("DOUBLE CLICK TIMING CUE"),
                    x + 7, y + height + 9, 0xFFFFFFFF, true);
        }
    }

    private static List<ArmorInfo> getArmorInfo(Minecraft mc) {
        List<ArmorInfo> result = new ArrayList<>();
        for (int i = 0; i < ARMOR_SLOTS.length; i++) {
            ItemStack stack = mc.player.getItemBySlot(ARMOR_SLOTS[i]);
            boolean hasItem = !stack.isEmpty();
            boolean mending = hasItem && stack.getEnchantments().getLevel(Enchantments.MENDING) > 0;
            int missing = hasItem && stack.isDamageableItem() ? stack.getDamageValue() : 0;
            // Bottle of enchanting gives 3–11 XP (mean 7); Mending repairs 2 durability per XP.
            int bottles = mending && missing > 0 ? (int) Math.ceil(missing / 14.0) : 0;
            result.add(new ArmorInfo(ARMOR_NAMES[i], i, hasItem, mending, missing, bottles));
        }
        return result;
    }

    private static int countBottles(Minecraft mc) {
        int count = 0;
        for (ItemStack stack : mc.player.getInventory().items) {
            if (stack.is(Items.EXPERIENCE_BOTTLE)) count += stack.getCount();
        }
        return count;
    }

    public static boolean isEnabled() {
        return config.enabled;
    }

    public static void setEnabled(boolean enabled) {
        config.enabled = enabled;
        saveConfig();
    }

    public static String getApiBaseUrl() {
        return config.apiBaseUrl == null ? "" : config.apiBaseUrl.trim();
    }

    private static void loadConfig() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            if (Files.exists(CONFIG_PATH)) try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
                Config loaded = GSON.fromJson(reader, Config.class);
                if (loaded != null) config = loaded;
            }
        } catch (Exception ignored) {
            config = new Config();
        }
    }

    private static void saveConfig() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            try (Writer writer = Files.newBufferedWriter(CONFIG_PATH)) {
                GSON.toJson(config, writer);
            }
        } catch (Exception ignored) {
            // Configuration failure should not crash the client.
        }
    }

    private record ArmorInfo(String name, int slotIndex, boolean hasItem, boolean mending,
                             int missing, int bottles) { }

    private static final class Config {
        boolean enabled = true;
        boolean showMendingHud = true;
        int x = 8;
        int y = 8;
        int priority = 0;
        int backgroundColor = 0xB9000000;
        int accentColor = 0xFF42D9A0;
        int textColor = 0xFFFFFFFF;
        int accentTextColor = 0xFF7FFFD4;
        String apiBaseUrl = "";
    }
}
