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
import net.minecraft.client.DeltaTracker;
import net.minecraft.core.registries.Registries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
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
    private static int tickCount;

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    private static final String[] ARMOR_NAMES = {"Helmet", "Chestplate", "Leggings", "Boots"};

    @Override
    public void onInitializeClient() {
        loadConfig();
        PhoneGameModule.initialize();
        SharedCommunityClient.initialize();
        CannonLinesModule.initialize();
        DoubleClickModule.initialize();

        toggleHud = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lsnplus.toggle_hud", InputConstants.Type.KEYBOARD, InputConstants.KEY_K, KeyMapping.Category.MISC));
        cyclePriority = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lsnplus.cycle_priority", InputConstants.Type.KEYBOARD, InputConstants.KEY_J, KeyMapping.Category.MISC));

        ClientTickEvents.START_CLIENT_TICK.register(PhoneGameModule::tickStart);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            tickCount++;
            while (toggleHud.consumeClick()) {
                config.showMendingHud = !config.showMendingHud;
                saveConfig();
                if (client.player != null) client.player.sendOverlayMessage(
                        Component.literal("Smart Mending HUD: " + (config.showMendingHud ? "ON" : "OFF")));
            }
            while (cyclePriority.consumeClick()) {
                config.priority = (config.priority + 1) % 4;
                saveConfig();
                if (client.player != null) client.player.sendOverlayMessage(
                        Component.literal("LSN+ priority: " + ARMOR_NAMES[config.priority]));
            }
            if (config.enabled) {
                PhoneGameModule.tickEnd(client);
                SharedCommunityClient.tick(client, tickCount);
                CannonLinesModule.tick(client, tickCount);
                DoubleClickModule.tick(client);
            }
        });

        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("lsnplus", "smart_mending"),
                LSNPlusClient::renderHud);
    }

    private static void renderHud(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (!config.enabled || !config.showMendingHud || mc.player == null || mc.gui.hud.isHidden()) return;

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
    }

    private static List<ArmorInfo> getArmorInfo(Minecraft mc) {
        List<ArmorInfo> result = new ArrayList<>();
        for (int i = 0; i < ARMOR_SLOTS.length; i++) {
            ItemStack stack = mc.player.getItemBySlot(ARMOR_SLOTS[i]);
            boolean hasItem = !stack.isEmpty();
            var mendingHolder = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.MENDING);
            boolean mending = hasItem && stack.getEnchantments().getLevel(mendingHolder) > 0;
            int missing = hasItem && stack.isDamageableItem() ? stack.getDamageValue() : 0;
            // Bottle of enchanting gives 3–11 XP (mean 7); Mending repairs 2 durability per XP.
            int bottles = mending && missing > 0 ? (int) Math.ceil(missing / 14.0) : 0;
            result.add(new ArmorInfo(ARMOR_NAMES[i], i, hasItem, mending, missing, bottles));
        }
        return result;
    }

    private static int countBottles(Minecraft mc) {
        int count = 0;
        var inventory = mc.player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(Items.EXPERIENCE_BOTTLE)) count += stack.getCount();
        }
        return count;
    }

    public static boolean isEnabled() { return config.enabled; }

    public static void setEnabled(boolean enabled) {
        if (config.enabled != enabled) {
            config.enabled = enabled;
            HotbarRepeatConfig.onMasterToggle();
        }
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
            if (Files.exists(CONFIG_PATH.getParent()) == false) Files.createDirectories(CONFIG_PATH.getParent());
            try (Writer writer = Files.newBufferedWriter(CONFIG_PATH)) { GSON.toJson(config, writer); }
        } catch (Exception ignored) { }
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
