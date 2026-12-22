package net.lifesteal.lsnplus.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.function.Predicate;

/**
 * Mapping-tolerant client-side cannon trail.
 *
 * The Lifesteal cannon entity used by the reference CannonLines project is a slime entity.
 * Position and rotation are sampled repeatedly, so the trail follows moving and rotating cannons.
 */
final class CannonTrailModule {
    private static final double TRAIL_LENGTH = 64.0;
    private static final double SPACING = 0.35;
    private static final double SCAN_DISTANCE = 48.0;
    private static final int SCAN_EVERY_TICKS = 2;
    private static final int PARTICLE_PASSES = 4;
    private static boolean warned;

    private CannonTrailModule() { }

    static void tick(Object client, int tick) {
        if (tick % SCAN_EVERY_TICKS != 0) return;
        try {
            Object level = member(client, "level", "world");
            Object player = member(client, "player");
            if (level == null || player == null) return;

            Object box = invoke(player, "getBoundingBox");
            Object searchBox = invoke(box, new String[]{"inflate", "expand"},
                    SCAN_DISTANCE, 24.0, SCAN_DISTANCE);
            if (searchBox == null) return;

            Iterable<?> entities = findNearbyEntities(level, player, searchBox);
            int phase = (tick / SCAN_EVERY_TICKS) % PARTICLE_PASSES;
            for (Object entity : entities) {
                if (!isSlimeCannon(entity)) continue;
                Vec vector = readVector(entity);
                if (vector == null) continue;

                double px = number(entity, "getX");
                double py = number(entity, "getY");
                double pz = number(entity, "getZ");
                double width = number(entity, "getBbWidth", "getWidth");
                double height = number(entity, "getBbHeight", "getHeight");

                double dx = vector.x;
                double dz = vector.z;
                double horizontal = Math.sqrt(dx * dx + dz * dz);
                if (horizontal < 0.0001) continue;

                // Snap horizontal direction to the 8 compass points (45-degree increments).
                double angle = Math.atan2(dz, dx);
                double snapped = Math.rint(angle / (Math.PI / 4.0)) * (Math.PI / 4.0);
                dx = Math.cos(snapped);
                dz = Math.sin(snapped);
                double dy = vector.y / Math.max(horizontal, 0.0001);
                double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
                dx /= length;
                dy /= length;
                dz /= length;

                double halfWidth = Math.max(0.45, width * 0.5);
                double cx = px;
                double cy = py + height * 0.55;
                double cz = pz;
                double rearX = cx - dx * (halfWidth + 0.08);
                double rearY = cy - dy * (halfWidth + 0.08);
                double rearZ = cz - dz * (halfWidth + 0.08);

                int sample = 0;
                for (double distance = 0.0; distance <= TRAIL_LENGTH; distance += SPACING) {
                    if ((sample++ + phase) % PARTICLE_PASSES != 0) continue;
                    spawn(level, rearX - dx * distance, rearY - dy * distance, rearZ - dz * distance);
                }
            }
        } catch (Throwable error) {
            if (!warned) {
                warned = true;
                System.err.println("[LSN+] CannonLines could not read this Minecraft cannon entity: "
                        + error.getClass().getSimpleName() + ": " + error.getMessage());
            }
        }
    }

    private static Iterable<?> findNearbyEntities(Object level, Object player, Object box) throws Exception {
        for (Method method : level.getClass().getMethods()) {
            String name = method.getName();
            if (!(name.equals("getOtherEntities") || name.equals("getEntities"))) continue;
            Class<?>[] p = method.getParameterTypes();
            if (p.length != 3 || !p[0].isAssignableFrom(player.getClass())
                    || !p[1].isAssignableFrom(box.getClass())
                    || !Predicate.class.isAssignableFrom(p[2])) continue;

            Predicate<Object> filter = CannonTrailModule::isSlimeCannon;
            Object result = method.invoke(level, player, box, filter);
            if (result instanceof Iterable<?> iterable) return iterable;
        }
        return Collections.emptyList();
    }

    private static boolean isSlimeCannon(Object entity) {
        if (entity == null) return false;
        String className = entity.getClass().getName().toLowerCase(java.util.Locale.ROOT);
        if (className.endsWith(".slime") || className.endsWith(".slimeentity")) return true;
        try {
            Object type = invoke(entity, "getType");
            return type != null && type.toString().toLowerCase(java.util.Locale.ROOT).contains("slime");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Vec readVector(Object entity) throws Exception {
        Object value = invoke(entity, new String[]{"getViewVector", "getRotationVec"}, 1.0F);
        if (value == null) value = invoke(entity, "getLookAngle");
        if (value == null) return null;
        return new Vec(component(value, "x", "getX"), component(value, "y", "getY"),
                component(value, "z", "getZ"));
    }

    private static double component(Object vector, String fieldName, String getter) throws Exception {
        try {
            Field field = vector.getClass().getField(fieldName);
            return ((Number) field.get(vector)).doubleValue();
        } catch (NoSuchFieldException ignored) {
            return number(vector, getter);
        }
    }

    private static double number(Object target, String... methods) throws Exception {
        for (String method : methods) {
            Object result = invoke(target, method);
            if (result instanceof Number n) return n.doubleValue();
        }
        return 0.0;
    }

    private static Object member(Object target, String... names) throws Exception {
        for (String name : names) {
            try {
                Field field = target.getClass().getField(name);
                return field.get(target);
            } catch (NoSuchFieldException ignored) {
                for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
                    try {
                        Field field = type.getDeclaredField(name);
                        field.setAccessible(true);
                        return field.get(target);
                    } catch (NoSuchFieldException ignoredAgain) {
                        // Try the next owner class.
                    }
                }
            }
        }
        return null;
    }

    private static Object invoke(Object target, String method) throws Exception {
        return invoke(target, new String[]{method});
    }

    private static Object invoke(Object target, String[] methods, Object... args) throws Exception {
        if (target == null) return null;
        for (String name : methods) {
            for (Method method : target.getClass().getMethods()) {
                if (!method.getName().equals(name) || method.getParameterCount() != args.length) continue;
                try {
                    return method.invoke(target, args);
                } catch (IllegalArgumentException ignored) {
                    // Try another overload.
                }
            }
        }
        return null;
    }

    private static void spawn(Object level, double x, double y, double z) throws Exception {
        Object particle = particleType("END_ROD");
        for (Method method : level.getClass().getMethods()) {
            if (!method.getName().equals("addParticle") || method.getParameterCount() != 7) continue;
            try {
                method.invoke(level, particle, x, y, z, 0.0, 0.0, 0.0);
                return;
            } catch (IllegalArgumentException ignored) {
                // Find a compatible overload.
            }
        }
    }

    private static Object particleType(String fieldName) throws Exception {
        for (String className : new String[]{
                "net.minecraft.core.particles.ParticleTypes",
                "net.minecraft.particle.ParticleTypes"
        }) {
            try {
                Class<?> type = Class.forName(className);
                Field field = type.getField(fieldName);
                if (Modifier.isStatic(field.getModifiers())) return field.get(null);
            } catch (ClassNotFoundException | NoSuchFieldException ignored) {
                // Try mappings used by the other supported source revision.
            }
        }
        throw new ClassNotFoundException("ParticleTypes." + fieldName);
    }

    private record Vec(double x, double y, double z) { }
}
