package dev.cannonlines;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.phys.AABB;

/** One alert for the nearest cannon and one for the nearest raid TNT. */
final class Detection {
    private static final double RANGE = 128.0;

    private Detection() {}

    static List<Hud.Row> rows(Minecraft client) {
        List<Hud.Row> rows = new ArrayList<>();
        CannonFinder.Cannon cannon = null;
        for (CannonFinder.Cannon candidate : CannonFinder.find(client)) {
            if (cannon == null || distance(client, candidate) < distance(client, cannon)) cannon = candidate;
        }
        if (cannon != null) {
            String name = "Cannon" + (cannon.points() > 1 ? " \u00d7" + cannon.points() : "");
            rows.add(row(name, distance(client, cannon), 0xFFFFFFFF));
        }
        Entity tnt = nearestRaidTnt(client);
        if (tnt != null) rows.add(row("Raid TNT", client.player.distanceTo(tnt), 0xFFFF5555));
        return rows;
    }

    private static double distance(Minecraft client, CannonFinder.Cannon cannon) {
        return client.player.position().distanceTo(cannon.base());
    }

    /** Raid TNT is primed TNT with a text display floating above it. */
    static Entity nearestRaidTnt(Minecraft client) {
        Entity best = null;
        double bestDistance = RANGE * RANGE;
        for (Entity entity : client.level.getEntities(client.player, client.player.getBoundingBox().inflate(RANGE),
                candidate -> candidate instanceof PrimedTnt && candidate.isAlive() && hasTextAbove(client, candidate))) {
            double distance = client.player.distanceToSqr(entity);
            if (distance <= bestDistance) {
                best = entity;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static boolean hasTextAbove(Minecraft client, Entity tnt) {
        AABB above = tnt.getBoundingBox().inflate(1.25, 4.0, 1.25);
        return !client.level.getEntities(tnt, above,
            entity -> entity.getType() == EntityTypes.TEXT_DISPLAY && entity.getY() - tnt.getY() >= -0.1).isEmpty();
    }

    private static Hud.Row row(String name, double distance, int color) {
        return new Hud.Row(name + " \u2022 " + Math.round(distance) + " blocks", color);
    }
}
