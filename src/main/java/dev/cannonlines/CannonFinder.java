package dev.cannonlines;

import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A cannon is a floating "Cannon" label with at least one interaction entity under it.
 * Several labels or hitboxes close together are one cannon, so slimes, unlabeled
 * interactions and holograms without an interaction are ignored.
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
            if (entity.getType() == EntityType.INTERACTION) hitboxes.add(entity);
            if (entity.getType() == EntityType.ITEM_DISPLAY || entity.getType() == EntityType.BLOCK_DISPLAY
                    || entity instanceof ArmorStand) models.add(entity);
            if (!text(entity).toLowerCase(Locale.ROOT).contains("cannon")) continue;
            if (entity.getType() != EntityType.TEXT_DISPLAY && !(entity instanceof ArmorStand)
                    && entity.getType() != EntityType.INTERACTION) continue;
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
            for (Entity hitbox : group.hitboxes) {
                x += hitbox.getX();
                z += hitbox.getZ();
                y = Math.min(y, hitbox.getY());
                width = Math.max(width, hitbox.getBbWidth());
            }
            Vec3 base = new Vec3(x / group.hitboxes.size(), y, z / group.hitboxes.size());
            float yaw = yaw(group.hitboxes.get(0), models, base);
            cannons.add(new Cannon(base, yaw, width, group.hitboxes.size()));
        }
        return cannons;
    }

    /**
     * Which way the cannon is turned. The visible model is what rotates, so the nearest display
     * entity wins; the interaction itself is only a box.
     */
    private static float yaw(Entity hitbox, List<Entity> models, Vec3 base) {
        Display display = null;
        ArmorStand stand = null;
        double nearest = 2.0;
        for (Entity model : models) {
            double distance = horizontal(model.position(), base);
            if (Math.abs(model.getY() - base.y) > 3.0 || distance > 2.0) continue;
            if (model instanceof Display candidate && (display == null || distance < nearest)) {
                display = candidate;
                nearest = distance;
            } else if (model instanceof ArmorStand candidate) {
                stand = candidate;
            }
        }
        if (display != null) return yaw(display);
        if (hitbox.getYRot() != 0 || stand == null) return hitbox.getYRot();
        return stand.getYRot();
    }

    /** A display's own yaw combined with the rotation in its transformation. */
    static float yaw(Display display) {
        Display.RenderState state = display.renderState();
        if (state == null) return display.getYRot();
        Transformation transformation = state.transformation().get(1.0F);
        Vector3f front = new Vector3f(0.0F, 0.0F, 1.0F)
            .rotate(transformation.getRightRotation())
            .rotate(transformation.getLeftRotation());
        // Also true for NaN, which an untouched transformation can produce.
        if (!(Math.hypot(front.x, front.z) >= 0.1)) return display.getYRot();
        return display.getYRot() - (float) Math.toDegrees(Math.atan2(front.x, front.z));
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
