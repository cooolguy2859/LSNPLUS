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
import java.util.ArrayList;
import java.util.List;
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
        trailsEnabled = CannonLinesClient.getSavedBoolean("module.trails", true);
        hitBlockEnabled = CannonLinesClient.getSavedBoolean("module.hit_block", true);
        loadEnemies();
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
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

    static boolean isTrailsEnabled() { return trailsEnabled; }

    static void setTrailsEnabled(boolean enabled) {
        trailsEnabled = enabled;
        CannonLinesClient.setSavedBoolean("module.trails", enabled);
    }

    static boolean isHitBlockEnabled() { return hitBlockEnabled; }

    static void setHitBlockEnabled(boolean enabled) {
        hitBlockEnabled = enabled;
        CannonLinesClient.setSavedBoolean("module.hit_block", enabled);
        dev.cannonlines.CannonLinesClient.setPlacementGuideEnabled(enabled);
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

        updatePing(client);
        updateEnemyGlow(client);
        updateTrackedEntityOutlines(client);
        if (trailsEnabled && CannonLinesClient.isLinesEnabled() && currentTick % SCAN_TICKS == 0) renderCannons(client);
        if (hitBlockEnabled && currentTick % 2 == 0) markTargetBlock(client);
    }

    /** Highlights the requested Lifesteal tracking targets through walls. */
    private static void updateTrackedEntityOutlines(Minecraft client) {
        Iterable<?> entities = iterable(getLevel(client), "entitiesForRendering", "getAllEntities");
        if (entities == null) return;
        for (Object entity : entities) {
            if (entity == client.player || !bool(entity, "isAlive")) continue;
            Object type = invoke(entity, "getType");
            String id = String.valueOf(type).toLowerCase();
            String className = entity.getClass().getName().toLowerCase();
            boolean eyeOfEnder = id.contains("eye_of_ender") || className.contains("eyeofender");
            boolean vex = id.endsWith(":vex") || id.equals("vex") || className.endsWith(".vex");
            boolean raidTnt = id.endsWith(":tnt") || id.equals("tnt")
                    || className.contains("primedtnt") || className.contains("primed_tnt");
            if (eyeOfEnder || vex || raidTnt) {
                // Vanilla glowing outlines are depth-independent and therefore visible through walls.
                invoke(entity, "setGlowingTag", true);
            }
        }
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

    /**
     * Lifesteal cannons are represented by minecraft:interaction entities.
     * A nearby text-display/name label containing "Cannon" is used to distinguish
     * them from unrelated interaction entities.
     */
    private static void renderCannons(Minecraft client) {
        Object level = getLevel(client);
        Iterable<?> entities = iterable(level, "entitiesForRendering", "getAllEntities");
        if (entities == null) return;
        double px = number(client.player, "getX"), py = number(client.player, "getY"),
                pz = number(client.player, "getZ");

        // A single cannon can expose more than one interaction hitbox. Group nearby
        // hitboxes before drawing so one physical cannon produces one marker/trail.
        List<Object> candidates = new ArrayList<>();
        for (Object entity : entities) {
            if (!isInteractionEntity(entity) || !bool(entity, "isAlive")) continue;
            double ex = number(entity, "getX"), ey = number(entity, "getY"), ez = number(entity, "getZ");
            double dx = ex - px, dy = ey - py, dz = ez - pz;
            if (dx*dx + dy*dy + dz*dz > MAX_DISTANCE*MAX_DISTANCE) continue;
            if (hasCannonLabel(entity, entities)) candidates.add(entity);
        }

        List<List<Object>> groups = new ArrayList<>();
        for (Object candidate : candidates) {
            List<Object> match = null;
            for (List<Object> group : groups) {
                if (distanceSquared(group.get(0), candidate) <= 1.5 * 1.5) {
                    match = group;
                    break;
                }
            }
            if (match == null) {
                match = new ArrayList<>();
                groups.add(match);
            }
            match.add(candidate);
        }

        for (List<Object> group : groups) {
            Object entity = group.get(0);
            double ex = number(entity, "getX"), ey = number(entity, "getY"), ez = number(entity, "getZ");
            Object box = invoke(entity, "getBoundingBox");
            double minX = box == null ? ex-0.5 : number(box, "minX", "getMinX");
            double minY = box == null ? ey : number(box, "minY", "getMinY");
            double minZ = box == null ? ez-0.5 : number(box, "minZ", "getMinZ");
            double maxX = box == null ? ex+0.5 : number(box, "maxX", "getMaxX");
            double maxY = box == null ? ey+1.0 : number(box, "maxY", "getMaxY");
            double maxZ = box == null ? ez+0.5 : number(box, "maxZ", "getMaxZ");
            if (tick % 2 == 0) renderBoxEdges(level, minX, minY, minZ, maxX, maxY, maxZ);

            Vec direction = viewVector(entity);
            if (direction == null) {
                double yaw = Math.toRadians(number(entity, "getYRot", "getYaw"));
                direction = new Vec(-Math.sin(yaw), 0, Math.cos(yaw));
            }
            double length = Math.sqrt(direction.x*direction.x + direction.z*direction.z);
            if (length < 0.0001) continue;
            double dx = direction.x/length, dz = direction.z/length;
            double halfDepth = Math.abs(dx)*(maxX-minX)*0.5 + Math.abs(dz)*(maxZ-minZ)*0.5;
            double sx = ex + dx*(halfDepth+0.08);
            double sz = ez + dz*(halfDepth+0.08);
            double sy = (minY+maxY)*0.5;
            for (double distance=0; distance<=TRAIL_LENGTH; distance+=TRAIL_SPACING) {
                spawnParticle(level, "END_ROD", sx+dx*distance, sy, sz+dz*distance, 0, 0, 0);
            }
        }
    }

    private static double distanceSquared(Object a, Object b) {
        double dx = number(a, "getX") - number(b, "getX");
        double dy = number(a, "getY") - number(b, "getY");
        double dz = number(a, "getZ") - number(b, "getZ");
        return dx*dx + dy*dy + dz*dz;
    }

    private static boolean isInteractionEntity(Object entity) {
        Object type = invoke(entity, "getType");
        String id = String.valueOf(type).toLowerCase();
        return id.contains("minecraft:interaction") || id.endsWith(":interaction");
    }

    private static boolean hasCannonLabel(Object target, Iterable<?> entities) {
        double x = number(target, "getX"), y = number(target, "getY"), z = number(target, "getZ");
        for (Object candidate : entities) {
            if (candidate == target) continue;
            String className = candidate.getClass().getName().toLowerCase();
            if (!className.contains("textdisplay") && !className.contains("text_display")
                    && !className.contains("armorstand")) continue;
            String label = String.valueOf(invoke(candidate, "getText")) + " "
                    + String.valueOf(invoke(candidate, "getCustomName")) + " "
                    + String.valueOf(invoke(candidate, "getName"));
            if (!label.toLowerCase().contains("cannon")) continue;
            double dx = number(candidate, "getX")-x, dy = number(candidate, "getY")-y,
                    dz = number(candidate, "getZ")-z;
            if (dx*dx+dy*dy+dz*dz <= 25.0) return true;
        }
        return false;
    }

    private static void renderBoxEdges(Object level, double minX, double minY, double minZ,
                                       double maxX, double maxY, double maxZ) {
        double[][] corners = {
                {minX,minY,minZ},{maxX,minY,minZ},{minX,minY,maxZ},{maxX,minY,maxZ},
                {minX,maxY,minZ},{maxX,maxY,minZ},{minX,maxY,maxZ},{maxX,maxY,maxZ}
        };
        int[][] edges = {{0,1},{0,2},{1,3},{2,3},{4,5},{4,6},{5,7},{6,7},
                {0,4},{1,5},{2,6},{3,7}};
        for (int[] edge : edges) {
            double[] a = corners[edge[0]], b = corners[edge[1]];
            double dx=b[0]-a[0], dy=b[1]-a[1], dz=b[2]-a[2];
            int steps=Math.max(1,(int)(Math.sqrt(dx*dx+dy*dy+dz*dz)/0.18));
            for(int i=0;i<=steps;i++) {
                double t=(double)i/steps;
                spawnParticle(level,"END_ROD",a[0]+dx*t,a[1]+dy*t,a[2]+dz*t,0,0,0);
            }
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
