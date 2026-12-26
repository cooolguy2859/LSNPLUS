package dev.cannonlines;

import net.lifesteal.lsnplus.client.LSNPlusClient;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.UUID;
import net.fabricmc.api.ClientModInitializer;

public final class CannonLinesClient implements ClientModInitializer {
    private static CannonLinesClient instance;
    private boolean enabled = true;
    private static final int DEFAULT_LINE_LENGTH = 64;
    private boolean hpDisplayEnabled = true;
    private boolean placementGuideEnabled = true;

    private static final double MAX_SCAN_DISTANCE = 48.0;

    private static final int PING_LIFETIME_TICKS = 200;
    private static final double PING_RAYCAST_DISTANCE = 128.0;
    private KeyMapping pingKey;
    private KeyMapping autoReconnectMenuKey;
    private KeyMapping autoReconnectToggleKey;
    private Vec3 pingPosition;
    private int pingTicksRemaining;

    private KeyMapping markEnemyKey;
    private final Sharing sharing = new Sharing();
    private final AutoReconnectManager autoReconnect = new AutoReconnectManager();
    private static volatile UUID markedPlayerId;
    private static final long MARK_DURATION_MILLIS = 20L * 60L * 1000L;
    private long markedUntilMillis = 0L;
    private boolean markedPlayerWasGlowing;

    @Override
    public void onInitializeClient() {
        instance = this;
        enabled = Settings.bool("lines.on", true);
        Hud.register(LSNPlusClient::isEnabled, java.util.List::of);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("cannonlines", "pings"),
            (graphics, delta) -> { if (LSNPlusClient.isEnabled()) PingMarkers.render(graphics, pingPosition, sharing); });
        pingKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
            "key.cannonlines.distance_ping", InputConstants.Type.KEYSYM, InputConstants.KEY_1, Hud.KEY_CATEGORY
        ));
        markEnemyKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
            "key.cannonlines.mark_enemy", InputConstants.Type.KEYSYM, InputConstants.KEY_J, Hud.KEY_CATEGORY
        ));

        autoReconnectMenuKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
            "key.cannonlines.auto_reconnect_menu", InputConstants.Type.KEYSYM, InputConstants.KEY_RSHIFT, Hud.KEY_CATEGORY
        ));

        autoReconnectToggleKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
            "key.cannonlines.auto_reconnect_toggle", InputConstants.Type.KEYSYM, InputConstants.KEY_F8, Hud.KEY_CATEGORY
        ));
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        Sharing.register();
        Live.register(LSNPlusClient::isEnabled);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STARTED.register(Keys::takeOver);

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            HudCommands.register(dispatcher, () -> enabled && LSNPlusClient.isEnabled(), on -> { if (LSNPlusClient.isEnabled()) enabled = on; }, DEFAULT_LINE_LENGTH);
            dispatcher.register(ClientCommandManager.literal("nether")
                .then(ClientCommandManager.argument("x", StringArgumentType.word()).then(ClientCommandManager.argument("z", StringArgumentType.word())
                    .executes(ctx -> { int x = parseCoordinate(StringArgumentType.getString(ctx,"x")); int z = parseCoordinate(StringArgumentType.getString(ctx,"z"));
                        ctx.getSource().sendFeedback(Component.literal("Nether coordinates: X " + Math.floorDiv(x, 8) + ", Z " + Math.floorDiv(z, 8)));
                        return Command.SINGLE_SUCCESS; })))
                .then(ClientCommandManager.literal("overworld").then(ClientCommandManager.argument("x", StringArgumentType.word()).then(ClientCommandManager.argument("z", StringArgumentType.word())
                    .executes(ctx -> { int x = parseCoordinate(StringArgumentType.getString(ctx,"x")); int z = parseCoordinate(StringArgumentType.getString(ctx,"z"));
                        ctx.getSource().sendFeedback(Component.literal("Overworld coordinates: X " + (x * 8) + ", Z " + (z * 8)));
                        return Command.SINGLE_SUCCESS; })))));
            dispatcher.register(ClientCommandManager.literal("canon").then(ClientCommandManager.literal("dev").executes(ctx -> {
                ctx.getSource().sendFeedback(Component.literal("Cannon Dev is active. Minecraft 26.3 | Development build."));
                return Command.SINGLE_SUCCESS; })));
            dispatcher.register(ClientCommandManager.literal("cannon")
                .then(ClientCommandManager.literal("gui").executes(ctx -> { net.lifesteal.lsnplus.client.LSNPlusScreen.openSoon(); return Command.SINGLE_SUCCESS; }))
                .then(ClientCommandManager.literal("reach").then(ClientCommandManager.argument("blocks", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1,500))
                    .executes(ctx -> { int length = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx,"blocks"); Settings.set("lines.length", length);
                        ctx.getSource().sendFeedback(Component.literal("Particle line length set to " + length + " blocks")); return Command.SINGLE_SUCCESS; })))
                .then(ClientCommandManager.literal("turnoff").then(ClientCommandManager.literal("hp").executes(ctx -> { hpDisplayEnabled = false; ctx.getSource().sendFeedback(Component.literal("Block HP display: OFF")); return Command.SINGLE_SUCCESS; })))
                .then(ClientCommandManager.literal("turnon").then(ClientCommandManager.literal("hp").executes(ctx -> { hpDisplayEnabled = true; ctx.getSource().sendFeedback(Component.literal("Block HP display: ON")); return Command.SINGLE_SUCCESS; })))
                .then(ClientCommandManager.literal("guide").then(ClientCommandManager.literal("on").executes(ctx -> { placementGuideEnabled = true; ctx.getSource().sendFeedback(Component.literal("Cannon placement guide: ON")); return Command.SINGLE_SUCCESS; }))
                    .then(ClientCommandManager.literal("off").executes(ctx -> { placementGuideEnabled = false; ctx.getSource().sendFeedback(Component.literal("Cannon placement guide: OFF")); return Command.SINGLE_SUCCESS; }))));


            // Lifesteal owns /cannon, so use a unique root for AFK control.
            dispatcher.register(ClientCommandManager.literal("clafk").executes(ctx -> {
                autoReconnect.toggle(Minecraft.getInstance());
                return Command.SINGLE_SUCCESS;
            }).then(ClientCommandManager.literal("status").executes(ctx -> {
                ctx.getSource().sendFeedback(Component.literal("Auto-Reconnect: " + autoReconnect.getStatus()
                    + " | Server: " + autoReconnect.getServerName()
                    + " | Attempts: " + autoReconnect.getAttempts()));
                return Command.SINGLE_SUCCESS;
            })));

            dispatcher.register(ClientCommandManager.literal("cannonparty")
                .then(ClientCommandManager.literal("join")
                    .then(ClientCommandManager.argument("code", StringArgumentType.word()).executes(context -> {
                        boolean ok = Sharing.join(StringArgumentType.getString(context, "code"));
                        context.getSource().sendFeedback(Component.literal(ok ? "Pings and marks are now " + Sharing.status() + "."
                            : "Party code must be 3-24 letters, numbers, _ or -."));
                        return Command.SINGLE_SUCCESS;
                    })))
                .then(ClientCommandManager.literal("leave").executes(context -> {
                    Sharing.join(null);
                    context.getSource().sendFeedback(Component.literal("Pings and marks are now " + Sharing.status() + "."));
                    return Command.SINGLE_SUCCESS;
                }))
                .then(ClientCommandManager.literal("status").executes(context -> {
                    context.getSource().sendFeedback(Component.literal("Pings and marks are " + Sharing.status() + "."));
                    return Command.SINGLE_SUCCESS;
                })));
        });
    }


    private static int parseCoordinate(String value) {
        String v = value.trim().toLowerCase(java.util.Locale.ROOT);
        if (v.endsWith("k")) return (int)Math.round(Double.parseDouble(v.substring(0,v.length()-1)) * 1000.0);
        return Integer.parseInt(v);
    }

    private void onTick(Minecraft client) {
        if (!LSNPlusClient.isEnabled()) {
            autoReconnect.disable();
            return;
        }
        autoReconnect.tick(client);
        while (autoReconnectToggleKey.consumeClick()) autoReconnect.toggle(client);
        Hud.tick(client);
        while (autoReconnectMenuKey.consumeClick()) {
            client.setScreen(new AutoReconnectScreen(autoReconnect));
        }
        if (client.level == null || client.player == null) {
            markedPlayerId = null;
            markedUntilMillis = 0L;
            pingPosition = null;
            pingTicksRemaining = 0;
            return;
        }

        HubJoin.tick(client);
        while (pingKey.consumeClick()) createDistancePing(client);
        while (markEnemyKey.consumeClick()) toggleMarkedPlayer(client);
        updateMarkedPlayer(client);
        updateDistancePing(client);
        Player markedTarget = markedPlayerId == null ? null : client.level.getPlayerByUUID(markedPlayerId);
        sharing.tick(client, markedTarget == null ? null : markedTarget.getGameProfile().name());

    }

    /** Red for marked players and enemy list names, white for tracked entities, 0 for the rest. */
    public static int outlineColor(Entity entity) {
        if (!LSNPlusClient.isEnabled()) return 0;
        if (entity instanceof Player player) {
            if (player == Minecraft.getInstance().player) return 0;
            String name = player.getGameProfile().name();
            boolean enemy = player.getUUID().equals(markedPlayerId) || Sharing.isMarked(name)
                || EnemyList.contains(name);
            return enemy ? 0xFFFF3333 : 0;
        }
        EntityType<?> type = entity.getType();
        boolean tracked = type == EntityType.EYE_OF_ENDER || type == EntityType.VEX || type == EntityType.TNT;
        return tracked ? 0xFFFFFFFF : 0;
    }

    /** Finds cannons, remembers them, and draws their hitboxes and lines. */
    public static void tickCannons(Minecraft client, boolean draw) {
        if (client.player == null || client.level == null) return;
        CannonMemory.tick(client, draw, (int) Settings.number("lines.length", DEFAULT_LINE_LENGTH));
    }

    public static int lineTurn() { return CannonMemory.turn(); }
    public static void turnLine() { CannonMemory.turnMore(); }

    public static String scanNearby() {
        return EntityDump.write(Minecraft.getInstance());
    }

    public static UUID getMarkedPlayerId() { return LSNPlusClient.isEnabled() ? markedPlayerId : null; }

    public static boolean getSavedBoolean(String key, boolean fallback) { return Settings.bool(key, fallback); }
    public static void setSavedBoolean(String key, boolean value) { Settings.set(key, value); }

    public static boolean isEnemyHudEnabled() { return Hud.Panel.ENEMY.on(); }
    public static void setEnemyHudEnabled(boolean value) { Hud.Panel.ENEMY.setOn(value); }
    public static boolean isAlertsHudEnabled() { return Hud.Panel.ALERTS.on(); }
    public static void setAlertsHudEnabled(boolean value) { Hud.Panel.ALERTS.setOn(value); }

    public static void openHudEditor() {
        Minecraft client = Minecraft.getInstance();
        if (client != null) client.setScreen(new HudEditorScreen());
    }

    public static void openAutoReconnectScreen() {
        if (instance != null) Minecraft.getInstance().setScreen(new AutoReconnectScreen(instance.autoReconnect));
    }

    public static boolean isLinesEnabled() { return instance != null && instance.enabled; }
    public static void setLinesEnabled(boolean value) {
        if (instance != null) instance.enabled = value;
        Settings.set("lines.on", value);
    }
    public static void setPlacementGuideEnabled(boolean value) {
        if (instance != null) instance.placementGuideEnabled = value;
    }

    private void toggleMarkedPlayer(Minecraft client) {
        Player target = findMarkTarget(client, 40.0);
        if (target != null && target != client.player) {
            if (target.getUUID().equals(markedPlayerId)) {
                clearMarkedPlayer(client);
                client.player.displayClientMessage(Component.literal("Enemy highlight removed."), true);
                Sounds.mark(false);
            } else {
                clearMarkedPlayer(client);
                markedPlayerId = target.getUUID();
                markedUntilMillis = System.currentTimeMillis() + MARK_DURATION_MILLIS;
                markedPlayerWasGlowing = target.isCurrentlyGlowing();
                client.player.displayClientMessage(Component.literal("Marked " + target.getName().getString()), true);
                Sounds.mark(true);
            }
        } else {
            client.player.displayClientMessage(Component.literal("Look directly at a player to mark them."), true);
            Sounds.error();
        }
    }


    private Player findMarkTarget(Minecraft client, double maxDistance) {
        Vec3 start = client.player.getEyePosition(1.0F);
        Vec3 look = client.player.getViewVector(1.0F).normalize();
        Vec3 end = start.add(look.scale(maxDistance));
        AABB scan = client.player.getBoundingBox().expandTowards(look.scale(maxDistance)).inflate(1.0);
        Player best = null;
        double bestDistance = maxDistance * maxDistance;
        for (Entity candidate : client.level.getEntities(client.player, scan,
                entity -> entity instanceof Player && entity.isAlive())) {
            AABB box = candidate.getBoundingBox().inflate(0.3);
            var hit = box.clip(start, end);
            if (hit.isEmpty()) continue;
            double distance = start.distanceToSqr(hit.get());
            if (distance < bestDistance) {
                bestDistance = distance;
                best = (Player) candidate;
            }
        }
        return best;
    }

    private void updateMarkedPlayer(Minecraft client) {
        if (markedPlayerId == null) return;
        Player target = client.level.getPlayerByUUID(markedPlayerId);
        if (target == null || !target.isAlive()) {
            markedPlayerId = null;
            return;
        }
    }

    private void clearMarkedPlayer(Minecraft client) {
        if (markedPlayerId == null) return;
        Player previous = client.level == null ? null : client.level.getPlayerByUUID(markedPlayerId);
        // The ESP mixin only overrides the local render check; it never changes server entity state.
        markedPlayerId = null;
        markedPlayerWasGlowing = false;
    }

    private void createDistancePing(Minecraft client) {
        HitResult hit = client.player.pick(PING_RAYCAST_DISTANCE, 1.0F, false);
        if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
            client.player.displayClientMessage(Component.literal("Distance Ping: look at a block or location first."), true);
            Sounds.error();
            return;
        }

        pingPosition = blockHit.getLocation();
        pingTicksRemaining = PING_LIFETIME_TICKS;
        sharing.sendPing(client, pingPosition);
        Sounds.ping();
    }

    private void updateDistancePing(Minecraft client) {
        if (pingPosition == null || pingTicksRemaining <= 0) {
            pingPosition = null;
            pingTicksRemaining = 0;
            return;
        }

        if (--pingTicksRemaining == 0) pingPosition = null;
    }
}
