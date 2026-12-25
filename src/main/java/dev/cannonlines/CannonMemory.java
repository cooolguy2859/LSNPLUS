package dev.cannonlines;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Remembers every cannon seen, so its line stays after the chunk unloads or across relogs.
 * A cannon is forgotten when it is seen dying, or when you are close enough that the server
 * would send it and it still is not there.
 */
final class CannonMemory {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("lsnplus-cannons.txt");
    private static final double VERIFY_RANGE = 32.0;
    private static final int MISSING_TICKS = 40;
    private static final int SETTLE_TICKS = 100;
    private static final double DRAW_RANGE = 256.0;
    private static final double SPACING = 0.35;
    private static final int PASSES = 4;
    private static final List<Cannon> CANNONS = new ArrayList<>();
    private static ClientLevel level;
    private static int ticksInLevel;
    private static int ticks;
    private static boolean changed;

    private static final class Cannon {
        String world;
        Vec3 position;
        Vec3 view;
        double width;
        int missing;
    }
    static {
        load();
    }

    private CannonMemory() {}

    static int count() {
        return CANNONS.size();
    }

    static void clear() {
        CANNONS.clear();
        save();
    }

    private static String world(Minecraft client) {
        String server = client.getCurrentServer() == null ? "singleplayer" : client.getCurrentServer().ip.toLowerCase(java.util.Locale.ROOT);
        return server + "/" + client.level.dimension().identifier();
    }

    /** Call every client tick while in a world. */
    static void tick(Minecraft client, boolean draw, int length) {
        if (client.level != level) {
            level = client.level;
            ticksInLevel = 0;
        }
        ticksInLevel++;
        ticks++;
        String world = world(client);
        List<CannonFinder.Cannon> found = CannonFinder.find(client);
        update(client, world, found);
        if (draw) {
            // Gizmos last one tick, so hitboxes are submitted every tick.
            for (CannonFinder.Cannon cannon : found) {
                double half = cannon.width() / 2.0;
                Vec3 base = cannon.base();
                Gizmos.cuboid(new AABB(base.x - half, base.y, base.z - half, base.x + half, base.y + 1.5, base.z + half),
                    GizmoStyle.stroke(0xFFFF2020, 2.0F)).setAlwaysOnTop();
            }
            if (ticks % 2 == 0) draw(client, world, length, Settings.bool("lines.flip", false) ? 1 : -1);
        }
        if (changed && ticks % 100 == 0) save();
    }

    private static void update(Minecraft client, String world, List<CannonFinder.Cannon> found) {
        List<Cannon> seen = new ArrayList<>();
        for (CannonFinder.Cannon current : found) {
            Cannon cannon = find(world, current.base(), seen);
            if (cannon == null) {
                cannon = new Cannon();
                cannon.world = world;
                CANNONS.add(cannon);
            }
            double yaw = Math.toRadians(current.yaw());
            Vec3 view = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
            if (!current.base().equals(cannon.position) || !view.equals(cannon.view)) changed = true;
            cannon.position = current.base();
            cannon.view = view;
            cannon.width = current.width();
            cannon.missing = 0;
            seen.add(cannon);
        }

        if (ticksInLevel < SETTLE_TICKS) return; // entities are still arriving after a join
        for (Iterator<Cannon> iterator = CANNONS.iterator(); iterator.hasNext();) {
            Cannon cannon = iterator.next();
            if (!cannon.world.equals(world) || seen.contains(cannon)) continue;
            boolean checkable = client.player.position().distanceTo(cannon.position) <= VERIFY_RANGE
                && client.level.getChunkSource().hasChunk((int) Math.floor(cannon.position.x) >> 4, (int) Math.floor(cannon.position.z) >> 4);
            if (!checkable) {
                cannon.missing = 0;
            } else if (++cannon.missing > MISSING_TICKS) {
                iterator.remove();
                changed = true;
            }
        }
    }

    /** The remembered cannon at this spot that has not already been matched this tick. */
    private static Cannon find(String world, Vec3 position, List<Cannon> taken) {
        Cannon best = null;
        double bestDistance = 1.5 * 1.5;
        for (Cannon cannon : CANNONS) {
            double distance = cannon.position.distanceToSqr(position);
            if (cannon.world.equals(world) && distance <= bestDistance && !taken.contains(cannon)) {
                best = cannon;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static void draw(Minecraft client, String world, int length, int direction) {
        double barrel = Settings.number("lines.height", 0.9);
        for (Cannon cannon : CANNONS) {
            if (!cannon.world.equals(world) || client.player.position().distanceTo(cannon.position) > DRAW_RANGE) continue;
            Vec3 line = turned(cannon.view.scale(direction), turn());
            Vec3 start = cannon.position.add(0.0, barrel, 0.0).add(line.scale(cannon.width * 0.5 + 0.1));
            int sample = 0;
            for (double distance = 0.0; distance <= length; distance += SPACING) {
                if ((sample++ + ticks / 2) % PASSES != 0) continue;
                Vec3 point = start.add(line.scale(distance));
                client.particleEngine.createParticle(ParticleTypes.END_ROD, point.x, point.y, point.z, 0.0, 0.0, 0.0);
            }
        }
    }

    /** Extra turn chosen by the player, in degrees, for models built facing sideways. */
    static int turn() {
        return (int) Settings.number("lines.turn", 0);
    }

    static void turnMore() {
        Settings.set("lines.turn", (turn() + 45) % 360);
    }

    static Vec3 turned(Vec3 line, double degrees) {
        double a = Math.toRadians(degrees);
        return new Vec3(line.x * Math.cos(a) - line.z * Math.sin(a), line.y, line.z * Math.cos(a) + line.x * Math.sin(a));
    }

    private static void load() {
        try {
            if (!Files.exists(FILE)) return;
            for (String text : Files.readAllLines(FILE)) {
                String[] part = text.split("\t");
                if (part.length != 8) continue;
                try {
                    Cannon cannon = new Cannon();
                    cannon.world = part[0];
                    cannon.position = new Vec3(Double.parseDouble(part[1]), Double.parseDouble(part[2]), Double.parseDouble(part[3]));
                    cannon.view = new Vec3(Double.parseDouble(part[4]), Double.parseDouble(part[5]), Double.parseDouble(part[6]));
                    cannon.width = Double.parseDouble(part[7]);
                    CANNONS.add(cannon);
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (IOException e) {
            System.err.println("[CannonLines] Could not load cannons: " + e.getMessage());
        }
    }

    private static void save() {
        changed = false;
        List<String> lines = new ArrayList<>();
        for (Cannon c : CANNONS) {
            lines.add(String.join("\t", c.world, "" + c.position.x, "" + c.position.y, "" + c.position.z,
                "" + c.view.x, "" + c.view.y, "" + c.view.z, "" + c.width));
        }
        try {
            Files.createDirectories(FILE.getParent());
            Files.write(FILE, lines);
        } catch (IOException e) {
            System.err.println("[CannonLines] Could not save cannons: " + e.getMessage());
        }
    }
}
