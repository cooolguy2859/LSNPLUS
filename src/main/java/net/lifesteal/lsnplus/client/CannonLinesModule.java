package net.lifesteal.lsnplus.client;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import dev.cannonlines.CannonLinesClient;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

/** LSN+ CannonLines client features. */
final class CannonLinesModule {
    private static final double MAX_DISTANCE = 48.0;
    private static final double TRAIL_LENGTH = 64.0;
    private static final double TRAIL_SPACING = 0.45;
    private static final int SCAN_TICKS = 2;
    private static final int PING_LIFETIME = 200;
    private static final Set<String> DEVELOPERS = Set.of("vyteisgay", "_______R________");
    private static final Set<String> ENEMIES = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private static final Path ENEMY_FILE = net.fabricmc.loader.api.FabricLoader.getInstance()
            .getConfigDir().resolve("cannonlines-enemies.txt");

    private static KeyMapping pingKey;
    private static boolean trailsEnabled = true;
    private static boolean hitBlockEnabled = true;
    private static int tick;
    private static double pingX, pingY, pingZ;
    private static int pingTicks;

    private CannonLinesModule() { }

    static void initialize() {
        loadEnemies();
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommands.literal("cannonlines").executes(context -> {
                trailsEnabled = !CannonLinesClient.isLinesEnabled();
                CannonLinesClient.setLinesEnabled(trailsEnabled);
                context.getSource().sendFeedback(Component.literal("Cannon trails " + (trailsEnabled ? "ON" : "OFF")));
                return Command.SINGLE_SUCCESS;
            }));
            dispatcher.register(ClientCommands.literal("cannondev").executes(context -> {
                if (!isDeveloper()) {
                    context.getSource().sendFeedback(Component.literal("You are not on the LSN+ developer list."));
                    return 0;
                }
                context.getSource().sendFeedback(Component.literal("LSN+ developer tools: trails="
                        + (CannonLinesClient.isLinesEnabled() ? "ON" : "OFF") + ", hit-block=" + (hitBlockEnabled ? "ON" : "OFF")));
                return Command.SINGLE_SUCCESS;
            }).then(ClientCommands.literal("trails").then(ClientCommands.argument("state", StringArgumentType.word())
                    .executes(context -> {
                        if (!isDeveloper()) return 0;
                        String state = StringArgumentType.getString(context, "state");
                        if (!state.equalsIgnoreCase("on") && !state.equalsIgnoreCase("off")) return 0;
                        trailsEnabled = state.equalsIgnoreCase("on");
                        CannonLinesClient.setLinesEnabled(trailsEnabled);
                        context.getSource().sendFeedback(Component.literal("Cannon trails " + state.toUpperCase()));
                        return Command.SINGLE_SUCCESS;
                    }))));
            dispatcher.register(ClientCommands.literal("cannon").then(ClientCommands.literal("hitblock")
                    .then(ClientCommands.literal("on").executes(context -> {
                        hitBlockEnabled = true;
                        CannonLinesClient.setPlacementGuideEnabled(true);
                        context.getSource().sendFeedback(Component.literal("Cannon hit-block marker ON"));
                        return Command.SINGLE_SUCCESS;
                    })).then(ClientCommands.literal("off").executes(context -> {
                        hitBlockEnabled = false;
                        CannonLinesClient.setPlacementGuideEnabled(false);
                        context.getSource().sendFeedback(Component.literal("Cannon hit-block marker OFF"));
                        return Command.SINGLE_SUCCESS;
                    }))));
            dispatcher.register(ClientCommands.literal("lsnenemy")
                    .then(ClientCommands.literal("add").then(ClientCommands.argument("player", StringArgumentType.word())
                            .executes(context -> {
                                String name = StringArgumentType.getString(context, "player");
                                if (!name.matches("[A-Za-z0-9_]{1,16}")) return 0;
                                boolean added = ENEMIES.add(name);
                                saveEnemies();
                                context.getSource().sendFeedback(Component.literal(added
                                        ? "Added " + name + " to your enemy list."
                                        : name + " is already on your enemy list."));
                                return Command.SINGLE_SUCCESS;
                            })))
                    .then(ClientCommands.literal("remove").then(ClientCommands.argument("player", StringArgumentType.word())
                            .executes(context -> {
                                String name = StringArgumentType.getString(context, "player");
                                boolean removed = ENEMIES.remove(name);
                                saveEnemies();
                                context.getSource().sendFeedback(Component.literal(removed
                                        ? "Removed " + name + " from your enemy list."
                                        : name + " was not on your enemy list."));
                                return Command.SINGLE_SUCCESS;
                            })))
                    .then(ClientCommands.literal("list").executes(context -> {
                        context.getSource().sendFeedback(Component.literal(ENEMIES.isEmpty()
                                ? "Your enemy list is empty. Use /lsnenemy add <player>."
                                : "Enemies: " + String.join(", ", ENEMIES)));
                        return Command.SINGLE_SUCCESS;
                    })));
        });
    }

    private static boolean isDeveloper() {
        Minecraft client = Minecraft.getInstance();
        String name = client.player == null ? "" : client.player.getGameProfile().name();
        return DEVELOPERS.stream().anyMatch(name::equalsIgnoreCase);
    }

    private static void loadEnemies() {
        try {
            if (Files.exists(ENEMY_FILE)) {
                for (String line : Files.readAllLines(ENEMY_FILE)) {
                    String name = line.trim();
                    if (name.matches("[A-Za-z0-9_]{1,16}")) ENEMIES.add(name);
                }
            }
        } catch (IOException ignored) { }
    }

    private static void saveEnemies() {
        try {
            Files.createDirectories(ENEMY_FILE.getParent());
            Files.write(ENEMY_FILE, ENEMIES);
        } catch (IOException ignored) { }
    }

    static void tick(Minecraft client, int currentTick) {
        tick = currentTick;
        if (!LSNPlusClient.isEnabled()) return;
        if (client.player == null || getLevel(client) == null) {
            pingTicks = 0;
            return;
        }

        while (pingKey.consumeClick()) createPing(client);
        updatePing(client);
        updateEnemyGlow(client);
        if (trailsEnabled && currentTick % SCAN_TICKS == 0) renderSlimeTrails(client);
        if (hitBlockEnabled && currentTick % 2 == 0) markTargetBlock(client);
    }

    private static void updateEnemyGlow(Minecraft client) {
        Iterable<?> entities = iterable(getLevel(client), "players", "getPlayers", "entitiesForRendering");
        if (entities == null) return;
        for (Object entity : entities) {
            String name = String.valueOf(invoke(entity, "getName"));
            boolean enemy = ENEMIES.stream().anyMatch(n -> name.equalsIgnoreCase(n)
                    || name.equalsIgnoreCase("literal{" + n + "}"));
            if (enemy && entity != client.player) invoke(entity, "setGlowingTag", true);
        }
    }

    private static void markTargetBlock(Minecraft client) {
        Object hit = invoke(client.player, new String[]{"pick", "raycast"}, 128.0, 1.0F, false);
        Object pos = invoke(hit, "getBlockPos");
        if (pos == null) return;
        double x = number(pos, "getX") + 0.5;
        double y = number(pos, "getY") + 0.5;
        double z = number(pos, "getZ") + 0.5;
        if (tick % 4 == 0) {
            spawnParticle(getLevel(client), "END_ROD", x, y, z, 0, 0.01, 0);
        }
    }

    private static void renderSlimeTrails(Minecraft client) {
        Object level = getLevel(client);
        Object player = client.player;
        Iterable<?> entities = iterable(level, "entitiesForRendering", "getAllEntities");
        if (entities == null) return;
        double px = number(player, "getX"), py = number(player, "getY"), pz = number(player, "getZ");
        int phase = (tick / SCAN_TICKS) % 4, index = 0;
        for (Object entity : entities) {
            if (entity == player || !isSlime(entity) || !bool(entity, "isAlive")) continue;
            double ex = number(entity, "getX"), ey = number(entity, "getY"), ez = number(entity, "getZ");
            double dxp = ex-px, dyp = ey-py, dzp = ez-pz;
            if (dxp*dxp+dyp*dyp+dzp*dzp > MAX_DISTANCE*MAX_DISTANCE) continue;
            Vec direction = viewVector(entity);
            if (direction == null) continue;
            double angle = Math.atan2(direction.z, direction.x);
            double snapped = Math.rint(angle / (Math.PI/4.0)) * (Math.PI/4.0);
            double dx = Math.cos(snapped), dz = Math.sin(snapped);
            double halfWidth = Math.max(0.45, number(entity, "getBbWidth", "getWidth")*0.5);
            double centerY = ey + number(entity, "getBbHeight", "getHeight")*0.55;
            double rearX = ex-dx*(halfWidth+0.08), rearZ = ez-dz*(halfWidth+0.08);
            int sample = 0;
            for (double distance=0; distance<=TRAIL_LENGTH; distance+=TRAIL_SPACING) {
                if ((sample++ + phase + index) % 4 != 0) continue;
                spawnParticle(level, "END_ROD", rearX-dx*distance, centerY, rearZ-dz*distance, 0,0,0);
            }
            index++;
        }
    }

    private static void createPing(Minecraft client) {
        Object hit = invoke(client.player, new String[]{"pick", "raycast"}, 128.0, 1.0F, false);
        Object pos = invoke(hit, "getBlockPos");
        if (pos == null) { send(client, "Distance ping: aim at a block first."); return; }
        pingX=number(pos,"getX")+0.5; pingY=number(pos,"getY")+0.5; pingZ=number(pos,"getZ")+0.5;
        pingTicks=PING_LIFETIME;
        send(client, "Ping placed • " + Math.round(distance(client.player,pingX,pingY,pingZ)) + " blocks");
    }

    private static void updatePing(Minecraft client) {
        if (pingTicks<=0) return;
        pingTicks--;
        Object level=getLevel(client);
        if (level==null) { pingTicks=0; return; }
        if (tick%3==0) {
            spawnParticle(level,"HAPPY_VILLAGER",pingX,pingY+0.15,pingZ,0,0.025,0);
            spawnParticle(level,"END_ROD",pingX,pingY+0.45,pingZ,0,0.015,0);
        }
        if (pingTicks==0) send(client,"Distance ping expired.");
    }

    private static boolean isSlime(Object entity) {
        Object type=invoke(entity,"getType");
        return (entity.getClass().getName()+" "+String.valueOf(type)).toLowerCase().contains("slime");
    }
    private static Vec viewVector(Object entity) {
        Object v=invoke(entity,new String[]{"getViewVector","getLookAngle","getRotationVec"},1.0F);
        if(v==null) v=invoke(entity,"getViewVector");
        if(v==null)return null;
        double x=component(v,"x","getX"),y=component(v,"y","getY"),z=component(v,"z","getZ");
        double len=Math.sqrt(x*x+y*y+z*z);
        return len<0.0001?null:new Vec(x/len,y/len,z/len);
    }
    private static double component(Object v,String f,String g) {
        Object n=readField(v,f); return n instanceof Number x?x.doubleValue():number(v,g);
    }
    private static Object getLevel(Minecraft c) {
        Object l=readField(c,"level"); return l==null?readField(c,"world"):l;
    }
    private static void send(Minecraft c,String m) {
        if(c.player!=null)c.player.sendSystemMessage(Component.literal(m));
    }
    private static double distance(Object p,double x,double y,double z) {
        double dx=number(p,"getX")-x,dy=number(p,"getY")-y,dz=number(p,"getZ")-z;
        return Math.sqrt(dx*dx+dy*dy+dz*dz);
    }
    private static Iterable<?> iterable(Object t,String...n) {
        Object r=invoke(t,n); return r instanceof Iterable<?> i?i:null;
    }
    private static double number(Object t,String...n) {
        Object r=invoke(t,n); return r instanceof Number x?x.doubleValue():0;
    }
    private static boolean bool(Object t,String...n) {
        Object r=invoke(t,n); return r instanceof Boolean b&&b;
    }
    private static Object readField(Object t,String n) {
        if(t==null)return null;
        for(Class<?> c=t.getClass();c!=null;c=c.getSuperclass())try {
            Field f=c.getDeclaredField(n);f.setAccessible(true);return f.get(t);
        } catch(ReflectiveOperationException ignored) { }
        return null;
    }
    private static Object invoke(Object t,String n,Object...a) { return invoke(t,new String[]{n},a); }
    private static Object invoke(Object t,String[]ns,Object...a) {
        if(t==null)return null;
        for(String n:ns)for(Method m:t.getClass().getMethods())if(m.getName().equals(n)&&m.getParameterCount()==a.length)try {
            return m.invoke(t,a);
        } catch(ReflectiveOperationException|IllegalArgumentException ignored) { }
        return null;
    }
    private static void spawnParticle(Object level,String name,double x,double y,double z,double dx,double dy,double dz) {
        Object particle=particleType(name);if(particle==null||level==null)return;
        for(Method m:level.getClass().getMethods())if(m.getName().equals("addParticle")&&m.getParameterCount()==7)try {
            m.invoke(level,particle,x,y,z,dx,dy,dz);return;
        } catch(ReflectiveOperationException|IllegalArgumentException ignored) { }
    }
    private static Object particleType(String n) {
        for(String c:new String[]{"net.minecraft.core.particles.ParticleTypes","net.minecraft.particle.ParticleTypes"})try {
            return Class.forName(c).getField(n).get(null);
        } catch(ReflectiveOperationException ignored) { }
        return null;
    }
    private record Vec(double x,double y,double z) { }
}
