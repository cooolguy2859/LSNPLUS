package dev.cannonlines;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.phys.Vec3;

/**
 * A cannon is a floating "Cannon" label with at least one hitbox (interaction or slime) under it.
 * Several labels or hitboxes close together are one cannon, so wild slimes and holograms
 * without a hitbox are ignored.
 */
final class CannonFinder {
    /** {@code base} is the middle of the hitboxes at their lowest point; {@code points} counts them. */
    record Cannon(Vec3 base, float yaw, double width, int points) {}

    private static final class Group {
        final Vec3 label;
        double labelY;
        final List<Entity> hitboxes = new ArrayList<>();

        Group(Vec3 label) {
            this.label = label;
            this.labelY = label.y;
        }
    }

    private CannonFinder() {}

    static List<Cannon> find(Minecraft client) {
        List<Group> groups = new ArrayList<>();
        List<Entity> hitboxes = new ArrayList<>();
        List<Entity> models = new ArrayList<>();
        for (Entity entity : client.level.entitiesForRendering()) {
            if (!entity.isAlive()) continue;
            if (entity instanceof Slime || entity.getType() == EntityTypes.INTERACTION) hitboxes.add(entity);
            if (entity.getType() == EntityTypes.ITEM_DISPLAY || entity instanceof ArmorStand) models.add(entity);
            if (!text(entity).toLowerCase(Locale.ROOT).contains("cannon")) continue;
            if (entity.getType() != EntityTypes.TEXT_DISPLAY && !(entity instanceof ArmorStand)
                    && !(entity instanceof Slime) && entity.getType() != EntityTypes.INTERACTION) continue;
            Group group = near(groups, entity.position(), 1.5);
            if (group == null) groups.add(new Group(entity.position()));
            else group.labelY = Math.max(group.labelY, entity.getY());
        }
        for (Entity hitbox : hitboxes) {
            Group group = near(groups, hitbox.position(), 2.0);
            if (group != null && hitbox.getY() <= group.labelY + 1.0 && hitbox.getY() >= group.labelY - 5.0) {
                group.hitboxes.add(hitbox);
            }
        }

        List<Cannon> cannons = new ArrayList<>();
        for (Group group : groups) {
            if (group.hitboxes.isEmpty()) continue;
            double x = 0, z = 0, y = Double.MAX_VALUE, width = 0;
            float yaw = 0;
            for (Entity hitbox : group.hitboxes) {
                x += hitbox.getX();
                z += hitbox.getZ();
                y = Math.min(y, hitbox.getY());
                width = Math.max(width, hitbox.getBbWidth());
                if (yaw == 0) yaw = hitbox.getYRot();
            }
            Vec3 base = new Vec3(x / group.hitboxes.size(), y, z / group.hitboxes.size());
            for (Entity model : models) {
                if (yaw == 0 && horizontal(model.position(), base) <= 2.0) yaw = model.getYRot();
            }
            cannons.add(new Cannon(base, yaw, width, group.hitboxes.size()));
        }
        return cannons;
    }

    /** The words floating on an entity: display text or a custom name. */
    static String text(Entity entity) {
        if (entity instanceof Display.TextDisplay display) {
            Display.TextDisplay.TextRenderState state = display.textRenderState();
            return state == null ? "" : state.text().getString();
        }
        Component name = entity.getCustomName();
        return name == null ? "" : name.getString();
    }

    private static Group near(List<Group> groups, Vec3 position, double range) {
        Group best = null;
        double bestDistance = range;
        for (Group group : groups) {
            double distance = horizontal(group.label, position);
            if (distance <= bestDistance) {
                best = group;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static double horizontal(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }
}
