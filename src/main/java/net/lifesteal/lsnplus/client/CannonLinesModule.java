package net.lifesteal.lsnplus.client;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import dev.cannonlines.CannonLinesClient;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Set;

/** LSN+ CannonLines client features. */
final class CannonLinesModule {
    private static final Set<String> DEVELOPERS = Set.of("vyteisgay", "_______R________");
    private static boolean trailsEnabled = true;
    private static boolean hitBlockEnabled = true;
    private static int tick;

    private CannonLinesModule() { }

    static void initialize() {
        trailsEnabled = CannonLinesClient.getSavedBoolean("module.trails", true);
        hitBlockEnabled = CannonLinesClient.getSavedBoolean("module.hit_block", true);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommandManager.literal("cannondev").executes(context -> {
                if (!isDeveloper()) {
                    context.getSource().sendFeedback(Component.literal("You are not on the LSN+ developer list."));
                    return 0;
                }
                context.getSource().sendFeedback(Component.literal("LSN+ developer tools: trails="
                        + (CannonLinesClient.isLinesEnabled() ? "ON" : "OFF") + ", hit-block=" + (hitBlockEnabled ? "ON" : "OFF")));
                return Command.SINGLE_SUCCESS;
            }).then(ClientCommandManager.literal("trails").then(ClientCommandManager.argument("state", StringArgumentType.word())
                    .executes(context -> {
                        if (!isDeveloper()) return 0;
                        String state = StringArgumentType.getString(context, "state");
                        if (!state.equalsIgnoreCase("on") && !state.equalsIgnoreCase("off")) return 0;
                        trailsEnabled = state.equalsIgnoreCase("on");
                        CannonLinesClient.setLinesEnabled(trailsEnabled);
                        context.getSource().sendFeedback(Component.literal("Cannon trails " + state.toUpperCase()));
                        return Command.SINGLE_SUCCESS;
                    }))));
            dispatcher.register(ClientCommandManager.literal("cannon").then(ClientCommandManager.literal("hitblock")
                    .then(ClientCommandManager.literal("on").executes(context -> {
                        hitBlockEnabled = true;
                        CannonLinesClient.setPlacementGuideEnabled(true);
                        context.getSource().sendFeedback(Component.literal("Cannon hit-block marker ON"));
                        return Command.SINGLE_SUCCESS;
                    })).then(ClientCommandManager.literal("off").executes(context -> {
                        hitBlockEnabled = false;
                        CannonLinesClient.setPlacementGuideEnabled(false);
                        context.getSource().sendFeedback(Component.literal("Cannon hit-block marker OFF"));
                        return Command.SINGLE_SUCCESS;
                    }))));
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

    static void tick(Minecraft client, int currentTick) {
        tick = currentTick;
        if (!LSNPlusClient.isEnabled()) return;
        if (client.player == null || getLevel(client) == null) {
            return;
        }

        dev.cannonlines.CannonLinesClient.tickCannons(client, trailsEnabled && CannonLinesClient.isLinesEnabled());
        if (hitBlockEnabled && currentTick % 2 == 0) markTargetBlock(client);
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

    private static Object getLevel(Minecraft c) {
        Object l=readField(c,"level"); return l==null?readField(c,"world"):l;
    }
    private static void send(Minecraft c,String m) {
        if(c.player!=null)c.player.displayClientMessage(Component.literal(m), false);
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
