package net.lifesteal.lsnplus.client;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Client-only CannonLines tools for Minecraft gameplay:
 * slime-trail visualization, local enemy highlight, and distance pings.
 */
final class CannonLinesModule {
    private static final double MAX_DISTANCE = 48.0;
    private static final double TRAIL_LENGTH = 64.0;
    private static final double TRAIL_SPACING = 0.45;
    private static final int SCAN_TICKS = 2;
    private static final int PING_LIFETIME = 200;

    private static KeyMapping pingKey;
    private static KeyMapping markKey;
    private static boolean trailsEnabled = true;
    private static int tick;
    private static double pingX, pingY, pingZ;
    private static int pingTicks;
    private static UUID markedPlayer;
    private static boolean previousGlow;
    private static String status = "Ready";

    private CannonLinesModule() { }

    static void initialize() {
        pingKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lsnplus.distance_ping", InputConstants.Type.KEYBOARD,
                InputConstants.KEY_1, KeyMapping.Category.MISC));
        markKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lsnplus.mark_enemy", InputConstants.Type.KEYBOARD,
                InputConstants.KEY_H, KeyMapping.Category.MISC));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommands.literal("cannonlines").executes(context -> {
                trailsEnabled = !trailsEnabled;
                status = "Cannon trails " + (trailsEnabled ? "ON" : "OFF");
                context.getSource().sendFeedback(Component.literal(status));
                return Command.SINGLE_SUCCESS;
            }));
            dispatcher.register(ClientCommands.literal("cannondev")
                    .executes(context -> {
                        Minecraft client = Minecraft.getInstance();
                        String name = client.player == null ? "" : client.player.getGameProfile().name();
                        if (!name.equalsIgnoreCase("vyteisgay")) {
                            context.getSource().sendFeedback(Component.literal("You are not on the LSN+ developer list."));
                            return 0;
                        }
                        context.getSource().sendFeedback(Component.literal(
                                "LSN+ developer tools: " + status + " | Trails=" + (trailsEnabled ? "ON" : "OFF")));
                        return Command.SINGLE_SUCCESS;
                    })
                    .then(ClientCommands.literal("trails").then(ClientCommands.argument("state", StringArgumentType.word())
                            .executes(context -> {
                                Minecraft client = Minecraft.getInstance();
                                String name = client.player == null ? "" : client.player.getGameProfile().name();
                                if (!name.equalsIgnoreCase("vyteisgay")) return 0;
                                String state = StringArgumentType.getString(context, "state");
                                if (!state.equalsIgnoreCase("on") && !state.equalsIgnoreCase("off")) return 0;
                                trailsEnabled = state.equalsIgnoreCase("on");
                                context.getSource().sendFeedback(Component.literal("Cannon trails " + state.toUpperCase()));
                                return Command.SINGLE_SUCCESS;
                            }))));
        });

        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("lsnplus", "cannonlines_hud"),
                CannonLinesModule::renderHud);
    }

    static void tick(Minecraft client, int currentTick) {
        tick = currentTick;
        if (!LSNPlusClient.isEnabled()) return;
        if (client.player == null || getLevel(client) == null) {
            clearMarked(client);
            pingTicks = 0;
            return;
        }

        while (pingKey.consumeClick()) createPing(client);
        while (markKey.consumeClick()) toggleMarkedPlayer(client);

        updateMarkedPlayer(client);
        updatePing(client);

        if (trailsEnabled && currentTick % SCAN_TICKS == 0) renderSlimeTrails(client);
    }

    private static void renderSlimeTrails(Minecraft client) {
        Object level = getLevel(client);
        Object player = client.player;
        if (level == null || player == null) return;

        double playerX = number(player, "getX");
        double playerY = number(player, "getY");
        double playerZ = number(player, "getZ");

        Iterable<?> entities = iterable(level, "entitiesForRendering", "getAllEntities");
        if (entities == null) return;

        int phase = (tick / SCAN_TICKS) % 4;
        int entityIndex = 0;
        for (Object entity : entities) {
            if (entity == player || !isSlime(entity) || !bool(entity, "isAlive")) continue;
            double ex = number(entity, "getX");
            double ey = number(entity, "getY");
            double ez = number(entity, "getZ");
            double dxp = ex - playerX;
            double dyp = ey - playerY;
            double dzp = ez - playerZ;
            if (dxp * dxp + dyp * dyp + dzp * dzp > MAX_DISTANCE * MAX_DISTANCE) continue;

            Vec direction = viewVector(entity);
            if (direction == null) continue;
            double horizontal = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
            if (horizontal < 0.0001) continue;

            // Keep the trail direction horizontal and snap it to 45-degree increments.
            double angle = Math.atan2(direction.z, direction.x);
            double snapped = Math.rint(angle / (Math.PI / 4.0)) * (Math.PI / 4.0);
            double dx = Math.cos(snapped);
            double dz = Math.sin(snapped);

            double halfWidth = Math.max(0.45, number(entity, "getBbWidth", "getWidth") * 0.5);
            double centerY = ey + number(entity, "getBbHeight", "getHeight") * 0.55;
            double rearX = ex - dx * (halfWidth + 0.08);
            double rearY = centerY;
            double rearZ = ez - dz * (halfWidth + 0.08);

            int sample = 0;
            for (double distance = 0; distance <= TRAIL_LENGTH; distance += TRAIL_SPACING) {
                if ((sample++ + phase + entityIndex) % 4 != 0) continue;
                spawnParticle(level, "END_ROD",
                        rearX - dx * distance, rearY, rearZ - dz * distance,
                        0.0, 0.0, 0.0);
            }
            entityIndex++;
        }
    }

    private static void toggleMarkedPlayer(Minecraft client) {
        Object hit = readField(client, "hitResult");
        Object entity = invoke(hit, "getEntity");
        if (entity == null || !entity.getClass().getName().toLowerCase().contains("player")) {
            send(client, "Look at another player and press H to mark them.");
            return;
        }

        UUID uuid = uuid(entity);
        if (uuid == null) return;
        if (uuid.equals(markedPlayer)) {
            clearMarked(client);
            send(client, "Enemy highlight removed.");
            return;
        }

        clearMarked(client);
        markedPlayer = uuid;
        previousGlow = bool(entity, "isCurrentlyGlowing", "isGlowing", "getSharedFlag");
        invoke(entity, new String[]{"setGlowingTag", "setGlowing"}, true);
        status = "Marked " + name(entity);
        send(client, status);
    }

    private static void updateMarkedPlayer(Minecraft client) {
        if (markedPlayer == null) return;
        Object level = getLevel(client);
        Object target = findPlayer(level, markedPlayer);
        if (target == null || !bool(target, "isAlive")) {
            markedPlayer = null;
            return;
        }
        invoke(target, new String[]{"setGlowingTag", "setGlowing"}, true);
    }

    private static void clearMarked(Minecraft client) {
        if (markedPlayer == null) return;
        Object previous = findPlayer(getLevel(client), markedPlayer);
        if (previous != null) invoke(previous, new String[]{"setGlowingTag", "setGlowing"}, previousGlow);
        markedPlayer = null;
        previousGlow = false;
    }

    private static void createPing(Minecraft client) {
        Object player = client.player;
        Object hit = invoke(player, new String[]{"pick", "raycast"}, 128.0, 1.0F, false);
        Object blockPos = invoke(hit, "getBlockPos");
        if (blockPos == null) {
            send(client, "Distance ping: aim at a block first.");
            return;
        }

        pingX = number(blockPos, "getX") + 0.5;
        pingY = number(blockPos, "getY") + 0.5;
        pingZ = number(blockPos, "getZ") + 0.5;
        pingTicks = PING_LIFETIME;
        status = "Distance ping placed";
        send(client, "Ping placed • " + Math.round(distance(player, pingX, pingY, pingZ)) + " blocks");
    }

    private static void updatePing(Minecraft client) {
        if (pingTicks <= 0) return;
        pingTicks--;
        Object level = getLevel(client);
        if (level == null) {
            pingTicks = 0;
            return;
        }

        if (tick % 3 == 0) {
            spawnParticle(level, "HAPPY_VILLAGER", pingX, pingY + 0.15, pingZ, 0.0, 0.025, 0.0);
            spawnParticle(level, "END_ROD", pingX, pingY + 0.45, pingZ, 0.0, 0.015, 0.0);
        }
        if (pingTicks == 0) {
            send(client, "Distance ping expired.");
        } else if (tick % 20 == 0) {
            send(client, "Ping • " + Math.round(distance(client.player, pingX, pingY, pingZ)) + " blocks");
        }
    }

    private static void renderHud(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        Minecraft client = Minecraft.getInstance();
        if (!LSNPlusClient.isEnabled() || client.player == null || client.gui.hud.isHidden()) return;
        int x = 8;
        int y = 110;
        int width = 174;
        int rows = 1 + (markedPlayer != null ? 1 : 0) + (pingTicks > 0 ? 1 : 0);
        graphics.fill(x, y, x + width, y + rows * 13 + 8, 0xA9000000);
        graphics.fill(x, y, x + width, y + 2, 0xFF4BC9A3);
        graphics.text(client.font, Component.literal("CANNONLINES  " + (trailsEnabled ? "ON" : "OFF")),
                x + 6, y + 6, 0xFFFFFFFF, true);
        int rowY = y + 19;
        if (markedPlayer != null) {
            Object target = findPlayer(getLevel(client), markedPlayer);
            String label = target == null ? "Enemy: marked" : "Enemy: " + name(target);
            graphics.text(client.font, Component.literal(label), x + 6, rowY, 0xFFFFD36A, true);
            rowY += 13;
        }
        if (pingTicks > 0) {
            graphics.text(client.font, Component.literal("Ping: " +
                    Math.round(distance(client.player, pingX, pingY, pingZ)) + " blocks"),
                    x + 6, rowY, 0xFF7FFFD4, true);
        }
    }

    private static Object findPlayer(Object level, UUID uuid) {
        if (level == null) return null;
        Object result = invoke(level, "getPlayerByUUID", uuid);
        if (result != null) return result;
        result = invoke(level, "getPlayerByUuid", uuid);
        return result;
    }

    private static UUID uuid(Object entity) {
        Object value = invoke(entity, "getUUID");
        if (value == null) value = invoke(entity, "getUuid");
        return value instanceof UUID id ? id : null;
    }

    private static String name(Object entity) {
        Object value = invoke(entity, "getName");
        Object plain = invoke(value, "getString");
        return plain == null ? String.valueOf(value) : String.valueOf(plain);
    }

    private static boolean isSlime(Object entity) {
        Object type = invoke(entity, "getType");
        String value = (entity.getClass().getName() + " " + String.valueOf(type)).toLowerCase();
        return value.contains("slime");
    }

    private static Vec viewVector(Object entity) {
        Object value = invoke(entity, new String[]{"getViewVector", "getLookAngle", "getRotationVec"}, 1.0F);
        if (value == null) value = invoke(entity, "getViewVector");
        if (value == null) return null;
        double x = component(value, "x", "getX");
        double y = component(value, "y", "getY");
        double z = component(value, "z", "getZ");
        double length = Math.sqrt(x * x + y * y + z * z);
        if (length < 0.0001) return null;
        return new Vec(x / length, y / length, z / length);
    }

    private static double component(Object vector, String field, String getter) {
        Object value = readField(vector, field);
        if (value instanceof Number n) return n.doubleValue();
        return number(vector, getter);
    }

    private static Object getLevel(Minecraft client) {
        Object level = readField(client, "level");
        if (level == null) level = readField(client, "world");
        return level;
    }

    private static void send(Minecraft client, String message) {
        if (client.player != null) client.player.sendSystemMessage(Component.literal(message));
    }

    private static double distance(Object player, double x, double y, double z) {
        double dx = number(player, "getX") - x;
        double dy = number(player, "getY") - y;
        double dz = number(player, "getZ") - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static Iterable<?> iterable(Object target, String... names) {
        Object result = invoke(target, names);
        return result instanceof Iterable<?> values ? values : null;
    }

    private static double number(Object target, String... methods) {
        Object value = invoke(target, methods);
        return value instanceof Number n ? n.doubleValue() : 0.0;
    }

    private static boolean bool(Object target, String... methods) {
        Object value = invoke(target, methods);
        return value instanceof Boolean b && b;
    }

    private static Object readField(Object target, String name) {
        if (target == null) return null;
        for (Class<?> owner = target.getClass(); owner != null; owner = owner.getSuperclass()) {
            try {
                Field field = owner.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (ReflectiveOperationException ignored) { }
        }
        return null;
    }

    private static Object invoke(Object target, String name, Object... args) {
        return invoke(target, new String[]{name}, args);
    }

    private static Object invoke(Object target, String[] names, Object... args) {
        if (target == null) return null;
        for (String name : names) {
            for (Method method : target.getClass().getMethods()) {
                if (!method.getName().equals(name) || method.getParameterCount() != args.length) continue;
                try {
                    return method.invoke(target, args);
                } catch (ReflectiveOperationException | IllegalArgumentException ignored) { }
            }
        }
        return null;
    }

    private static void spawnParticle(Object level, String particleName,
                                      double x, double y, double z, double dx, double dy, double dz) {
        Object particle = particleType(particleName);
        if (particle == null) return;
        for (Method method : level.getClass().getMethods()) {
            if (!method.getName().equals("addParticle") || method.getParameterCount() != 7) continue;
            try {
                method.invoke(level, particle, x, y, z, dx, dy, dz);
                return;
            } catch (ReflectiveOperationException | IllegalArgumentException ignored) { }
        }
    }

    private static Object particleType(String fieldName) {
        for (String className : new String[]{
                "net.minecraft.core.particles.ParticleTypes",
                "net.minecraft.particle.ParticleTypes"
        }) {
            try {
                Field field = Class.forName(className).getField(fieldName);
                return field.get(null);
            } catch (ReflectiveOperationException ignored) { }
        }
        return null;
    }

    private record Vec(double x, double y, double z) { }
}
