package lsntest;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.player.RemotePlayer;
import org.spongepowered.asm.mixin.MixinEnvironment;

/** Runs the built JAR in a real client and fails the build if a fixed behaviour is broken. */
public class LsnClientTest implements FabricClientGameTest {
    private final List<String> failures = new ArrayList<>();

    private void check(boolean ok, String what) {
        System.out.println("LSNTEST " + (ok ? "PASS " : "FAIL ") + what);
        if (!ok) failures.add(what);
    }

    private static Object call(String type, String name, Class<?>[] types, Object... args) {
        try {
            Method method = Class.forName(type).getDeclaredMethod(name, types);
            method.setAccessible(true);
            return method.invoke(null, args);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    private static String alerts(ClientGameTestContext c) {
        return c.computeOnClient(mc -> String.valueOf(call("dev.cannonlines.Hud", "alertRows",
            new Class<?>[] {net.minecraft.client.Minecraft.class, BooleanSupplier.class}, mc, (BooleanSupplier) () -> true)));
    }

    private static int cannons(ClientGameTestContext c) {
        return c.computeOnClient(mc -> (Integer) call("dev.cannonlines.CannonMemory", "count", new Class<?>[0]));
    }

    private static int count(String text, String part) {
        return (text.length() - text.replace(part, "").length()) / part.length();
    }

    /** Red pixels in the middle of the screen. */
    private static int redPixels(ClientGameTestContext c, String name) {
        try {
            var image = javax.imageio.ImageIO.read(c.takeScreenshot(name).toFile());
            int red = 0;
            for (int x = image.getWidth() / 3; x < image.getWidth() * 2 / 3; x++) {
                for (int y = image.getHeight() / 4; y < image.getHeight() * 3 / 4; y++) {
                    int rgb = image.getRGB(x, y);
                    if ((rgb >> 16 & 255) > 200 && (rgb >> 8 & 255) < 90 && (rgb & 255) < 90) red++;
                }
            }
            return red;
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static String setting(String key) {
        try {
            var properties = new java.util.Properties();
            var file = FabricLoader.getInstance().getConfigDir().resolve("cannonlines.properties");
            if (java.nio.file.Files.exists(file)) {
                try (var in = java.nio.file.Files.newInputStream(file)) {
                    properties.load(in);
                }
            }
            return properties.getProperty(key, "default");
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    /** A real mouse drag, in GUI coordinates. */
    private static void drag(ClientGameTestContext c, double x, double y, double dx, double dy) {
        double scale = c.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
        c.getInput().setCursorPos(x * scale, y * scale);
        c.waitTicks(2);
        c.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        c.waitTicks(2);
        for (int step = 0; step < 4; step++) {
            c.getInput().moveCursor(dx * scale / 4, dy * scale / 4);
            c.waitTicks(2);
        }
        c.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        c.waitTicks(3);
    }

    /** The drawn rectangle of a panel, as the editor knows it. */
    private static int[] panel(ClientGameTestContext c, String name) {
        return c.computeOnClient(mc -> {
            try {
                var field = mc.gui.screen().getClass().getDeclaredField("bounds");
                field.setAccessible(true);
                for (var entry : ((java.util.Map<?, ?>) field.get(mc.gui.screen())).entrySet()) {
                    if (!entry.getKey().toString().equals(name)) continue;
                    int[] out = new int[4];
                    String[] parts = {"x", "y", "width", "height"};
                    for (int i = 0; i < 4; i++) {
                        Method method = entry.getValue().getClass().getDeclaredMethod(parts[i]);
                        method.setAccessible(true);
                        out[i] = (Integer) method.invoke(entry.getValue());
                    }
                    return out;
                }
                throw new IllegalStateException("No panel " + name);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        });
    }

    /** A second player, connected to the same local service. */
    private static final class Other implements java.net.http.WebSocket.Listener {
        final List<String> inbox = new java.util.concurrent.CopyOnWriteArrayList<>();
        private final StringBuilder text = new StringBuilder();
        java.net.http.WebSocket socket;

        static Other join(String address) {
            Other other = new Other();
            other.socket = java.net.http.HttpClient.newHttpClient().newWebSocketBuilder()
                .buildAsync(java.net.URI.create(address + "?name=OtherPlayer&party=lsnplus-global&server=test"), other).join();
            return other;
        }

        void say(ClientGameTestContext c, String json) {
            socket.sendText(json, true).join();
            c.waitTicks(30);
        }

        @Override
        public java.util.concurrent.CompletionStage<?> onText(java.net.http.WebSocket ws, CharSequence data, boolean last) {
            text.append(data);
            if (last) {
                inbox.add(text.toString());
                text.setLength(0);
            }
            ws.request(1);
            return null;
        }

        boolean heard(String... parts) {
            return inbox.stream().anyMatch(message -> java.util.Arrays.stream(parts).allMatch(message::contains));
        }
    }

    private static boolean marked(ClientGameTestContext c, String name) {
        return c.computeOnClient(mc -> (Boolean) call("dev.cannonlines.Sharing", "isMarked", new Class<?>[] {String.class}, name));
    }

    private static boolean listed(ClientGameTestContext c, String name) {
        return c.computeOnClient(mc -> (Boolean) call("dev.cannonlines.EnemyList", "contains", new Class<?>[] {String.class}, name));
    }

    private void liveService(ClientGameTestContext c, String address) {
        var cache = FabricLoader.getInstance().getConfigDir().resolve("lsnplus-shared-enemies.json");
        System.setProperty("lsnplus.server", "test");
        try {
            // Down: the change is kept.
            System.setProperty("lsnplus.live", "ws://127.0.0.1:9/ws");
            c.waitTicks(20);
            c.runOnClient(mc -> mc.player.connection.sendCommand("enemy add LaterEnemy"));
            c.waitTicks(20);
            String waiting = java.nio.file.Files.readString(cache);
            check(waiting.contains("\"LaterEnemy\":\"add\""), "an add made during an outage is saved: " + waiting);

            // Back: it is uploaded, and another player receives it without asking.
            System.setProperty("lsnplus.live", address);
            Other other = Other.join(address);
            other.socket.request(1);
            c.waitTicks(100);
            check(other.heard("\"t\":\"enemies\"", "LaterEnemy") || other.heard("\"t\":\"hello\"", "LaterEnemy"),
                "the saved add reaches another player: " + other.inbox);
            String done = java.nio.file.Files.readString(cache);
            check(done.contains("\"pending\":{}"), "nothing left waiting: " + done);

            other.say(c, "{\"t\":\"enemy\",\"action\":\"add\",\"name\":\"TheirEnemy\"}");
            check(listed(c, "TheirEnemy"), "another player's enemy appears here");
            other.say(c, "{\"t\":\"enemy\",\"action\":\"remove\",\"name\":\"TheirEnemy\"}");
            check(!listed(c, "TheirEnemy"), "and disappears when they remove it");

            other.say(c, "{\"t\":\"mark\",\"target\":\"Victim\"}");
            check(marked(c, "Victim"), "another player's mark is shown");
            other.say(c, "{\"t\":\"mark\",\"target\":\"\"}");
            check(!marked(c, "Victim"), "and removed when they unmark");
            other.say(c, "{\"t\":\"chat\",\"body\":\"hello from another player\"}");

            // My ping, placed with the key, reaches them.
            c.runOnClient(mc -> mc.player.setXRot(70.0F));
            c.waitTicks(10);
            c.getInput().pressKey(InputConstants.KEY_1);
            c.waitTicks(40);
            check(other.heard("\"t\":\"ping\""), "my ping reaches another player: " + other.inbox);
            c.runOnClient(mc -> mc.player.setXRot(5.0F));

            // A private party stops hearing the public one.
            c.runOnClient(mc -> mc.player.connection.sendCommand("cannonparty join private1"));
            c.waitTicks(30);
            other.say(c, "{\"t\":\"mark\",\"target\":\"Victim\"}");
            check(!marked(c, "Victim"), "a private party does not get public marks");
            c.runOnClient(mc -> mc.player.connection.sendCommand("cannonparty leave"));
            c.waitTicks(30);
            check(marked(c, "Victim"), "back with everyone, current marks arrive");
            other.socket.abort();
            c.waitTicks(40);
            check(!marked(c, "Victim"), "marks clear when their owner disconnects");
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        } finally {
            System.setProperty("lsnplus.live", "");
            System.clearProperty("lsnplus.server");
            c.waitTicks(10);
        }
    }

    @Override
    public void runTest(ClientGameTestContext c) {
        MixinEnvironment.getCurrentEnvironment().audit();
        check(true, "mixin audit");
        check(FabricLoader.getInstance().getModContainer("lsnplus").orElseThrow().getMetadata().getName().equals("LSN+"),
            "mod is named LSN+");
        // Never touch the real service from a test: only a local copy, or nothing.
        System.setProperty("lsnplus.live", "");
        String local = System.getenv().getOrDefault("LSN_TEST_LIVE", "");
        try (TestSingleplayerContext world = c.worldBuilder().create()) {
            c.waitTicks(60);
            world.getServer().runCommand("gamerule spawn_mobs false");
            world.getServer().runCommand("kill @e[type=!minecraft:player]");
            world.getServer().runCommand("time set noon");
            c.runOnClient(mc -> {
                mc.player.setYRot(0.0F);
                mc.player.setXRot(5.0F);
            });
            c.waitTicks(120);

            // Enemy outline, on a player that exists only on this client.
            c.runOnClient(mc -> {
                RemotePlayer other = new RemotePlayer(mc.level, new GameProfile(UUID.randomUUID(), "TestEnemy"));
                other.setId(900001);
                other.setPos(mc.player.getX(), mc.player.getY(), mc.player.getZ() + 4.0);
                mc.level.addEntity(other);
            });
            c.waitTicks(20);
            int before = redPixels(c, "no-enemy");
            call("dev.cannonlines.EnemyList", "add", new Class<?>[] {String.class}, "TestEnemy");
            c.waitTicks(20);
            int after = redPixels(c, "enemy");
            check(after > before + 100, "enemy has a red outline (red pixels " + before + " -> " + after + ")");
            c.runOnClient(mc -> mc.level.removeEntity(900001, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED));
            call("dev.cannonlines.EnemyList", "remove", new Class<?>[] {String.class}, "TestEnemy");

            // Things that are not cannons.
            world.getServer().runCommand("execute at @p run summon minecraft:slime ~4 ~ ~6 {NoAI:1b,Size:1,PersistenceRequired:1b}");
            world.getServer().runCommand("execute at @p run summon minecraft:text_display ~-8 ~2 ~6 {text:\"Cannon Shop\"}");
            world.getServer().runCommand("execute at @p run summon minecraft:interaction ~-3 ~ ~8 {width:1.0f,height:1.0f}");
            // A slime under a "Cannon" label is still not a cannon.
            world.getServer().runCommand("execute at @p run summon minecraft:slime ~8 ~ ~6 {NoAI:1b,Size:1,PersistenceRequired:1b}");
            world.getServer().runCommand("execute at @p run summon minecraft:text_display ~8 ~2 ~6 {text:\"Cannon\"}");
            c.waitTicks(30);
            check(!alerts(c).contains("Cannon"), "no alert for slimes, bare hologram or unlabeled interaction: " + alerts(c));
            check(cannons(c) == 0, "nothing remembered for non-cannons: " + cannons(c));

            // One cannon with two hitboxes and two labels, and one raid TNT.
            world.getServer().runCommand("execute at @p run summon minecraft:interaction ~ ~ ~6 {width:1.2f,height:1.2f}");
            world.getServer().runCommand("execute at @p run summon minecraft:interaction ~0.6 ~ ~6 {width:1.2f,height:1.2f}");
            world.getServer().runCommand("execute at @p run summon minecraft:text_display ~0.3 ~2.4 ~6 {text:\"Cannon\"}");
            world.getServer().runCommand("execute at @p run summon minecraft:text_display ~0.3 ~2.1 ~6 {text:\"Health: 613.5\"}");
            world.getServer().runCommand("execute at @p run summon minecraft:tnt ~3 ~ ~3 {fuse:4000,NoGravity:1b}");
            world.getServer().runCommand("execute at @p run summon minecraft:text_display ~3 ~1.5 ~3 {text:\"8.9s\"}");
            c.waitTicks(40);
            String rows = alerts(c);
            check(count(rows, "Cannon") == 1, "exactly one cannon alert: " + rows);
            check(rows.contains("Cannon \u00d72"), "two detection points show as x2: " + rows);
            check(count(rows, "Raid TNT") == 1, "exactly one raid TNT alert: " + rows);
            check(cannons(c) == 1, "one cannon remembered: " + cannons(c));
            c.takeScreenshot("cannon");
            String scan = c.computeOnClient(mc -> (String) call("dev.cannonlines.EntityDump", "write",
                new Class<?>[] {net.minecraft.client.Minecraft.class}, mc));
            check(scan.startsWith("Saved "), "entity scan: " + scan);

            world.getServer().runCommand("execute at @p run kill @e[type=!minecraft:player,distance=..20]");
            c.waitTicks(100);
            check(cannons(c) == 0, "removed cannon is forgotten when nearby: " + cannons(c));

            world.getServer().runCommand("execute at @p run summon minecraft:interaction ~ ~ ~6 {width:1.2f,height:1.2f}");
            world.getServer().runCommand("execute at @p run summon minecraft:text_display ~ ~2.4 ~6 {text:\"Cannon\"}");
            world.getServer().runCommand("execute at @p run summon minecraft:tnt ~3 ~ ~3 {fuse:4000,NoGravity:1b}");
            world.getServer().runCommand("execute at @p run summon minecraft:text_display ~3 ~1.5 ~3 {text:\"8.9s\"}");
            c.runOnClient(mc -> mc.player.connection.sendCommand("enemy add " + mc.player.getName().getString()));
            c.runOnClient(mc -> mc.player.connection.sendCommand("enemy add OfflinePlayer"));
            c.waitTicks(40);
            c.takeScreenshot("hud");

            check((Boolean) call("dev.cannonlines.HubJoin", "isHub", new Class<?>[] {String.class}, "lifesteal.net\nOnline: 1062 | hub-gkh4h"),
                "hub tab list footer is recognised");
            check(!(Boolean) call("dev.cannonlines.HubJoin", "isHub", new Class<?>[] {String.class}, "lifesteal.net\nOnline: 31 | alcatraz"),
                "game server footer is not a hub");

            // Raid TNT with its label riding on it, plus an eye of ender and a vex.
            world.getServer().runCommand("execute at @p run kill @e[type=!minecraft:player,distance=..40]");
            c.waitTicks(20);
            world.getServer().runCommand("execute at @p run summon minecraft:tnt ~-3 ~ ~4 {fuse:4000,NoGravity:1b,Passengers:[{id:\"minecraft:text_display\",text:\"9.0s\"}]}");
            world.getServer().runCommand("execute at @p run summon minecraft:vex ~2 ~1 ~5 {NoAI:1b,NoGravity:1b,PersistenceRequired:1b}");
            world.getServer().runCommand("execute at @p run summon minecraft:eye_of_ender ~ ~2 ~5");
            c.waitTicks(10);
            String extra = alerts(c);
            check(count(extra, "Raid TNT") == 1, "raid TNT with a riding label: " + extra);
            check(count(extra, "Vex ") == 1, "vex alert: " + extra);
            check(count(extra, "Eye of Ender") == 1, "eye of ender alert: " + extra);
            c.takeScreenshot("alerts-all");

            // The line follows the model: entity yaw and transformation rotation, in 45 degree steps.
            world.getServer().runCommand("execute at @p run kill @e[type=!minecraft:player,distance=..40]");
            c.waitTicks(20);
            world.getServer().runCommand("execute at @p run summon minecraft:interaction ~ ~ ~6 {width:1.2f,height:1.2f}");
            world.getServer().runCommand("execute at @p run summon minecraft:text_display ~ ~2.4 ~6 {text:\"Cannon\"}");
            world.getServer().runCommand("execute at @p run summon minecraft:item_display ~ ~0.5 ~6 {Tags:[\"model\"],item:{id:\"minecraft:stone\"}}");
            float[][] turns = {{0, 0, 1, 0}, {0.38268F, 0.92388F, 0, -45}, {0.70711F, 0.70711F, 0, -90}, {1, 0, 0, -180}, {0, 1, 45, 45}};
            for (float[] turn : turns) {
                world.getServer().runCommand("data merge entity @e[tag=model,limit=1] {Rotation:[" + turn[2] + "f,0f],transformation:{left_rotation:[0f,"
                    + turn[0] + "f,0f," + turn[1] + "f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[1f,1f,1f]}}");
                c.waitTicks(20);
                float yaw = c.computeOnClient(mc -> {
                    try {
                        var find = Class.forName("dev.cannonlines.CannonFinder").getDeclaredMethod("find", net.minecraft.client.Minecraft.class);
                        find.setAccessible(true);
                        Object cannon = ((List<?>) find.invoke(null, mc)).get(0);
                        var get = cannon.getClass().getDeclaredMethod("yaw");
                        get.setAccessible(true);
                        return (Float) get.invoke(cannon);
                    } catch (ReflectiveOperationException e) {
                        throw new RuntimeException(e);
                    }
                });
                double off = ((yaw - turn[3]) % 360 + 540) % 360 - 180;
                check(Math.abs(off) < 2, "line follows a model turned to " + turn[3] + ": " + yaw);
            }

            check(!local.isEmpty() || System.getenv("CI") == null, "CI provides a local live service");
            if (!local.isEmpty()) liveService(c, local);
            check(((String) call("dev.cannonlines.Sharing", "status", new Class<?>[0])).startsWith("with everyone"),
                "everyone is in one party by default");

            // HUD editor, driven by the mouse.
            c.runOnClient(mc -> mc.player.connection.sendCommand("enemy add Someone"));
            c.runOnClient(mc -> mc.player.connection.sendCommand("enemyhud edit"));
            c.waitTicks(15);
            for (String name : new String[] {"ENEMY", "ALERTS"}) {
                int[] b = panel(c, name);
                double dx = name.equals("ENEMY") ? 60 : -80;
                double dy = name.equals("ENEMY") ? 20 : -40;
                drag(c, b[0] + b[2] / 2.0, b[1] + b[3] / 2.0, dx, dy);
                int[] moved = panel(c, name);
                check(Math.abs(moved[0] - b[0] - dx) <= 3 && Math.abs(moved[1] - b[1] - dy) <= 3 && moved[2] == b[2],
                    name + " moves by dragging its middle: " + java.util.Arrays.toString(b) + " -> " + java.util.Arrays.toString(moved));
                drag(c, moved[0] + moved[2] + 2, moved[1] + moved[3] / 2.0, 30, 0);
                int[] wider = panel(c, name);
                check(wider[2] > moved[2] + 10, name + " resizes from its side: " + moved[2] + " -> " + wider[2]);
                int[] sized = panel(c, name);
                drag(c, sized[0] + sized[2] + 2, sized[1] + sized[3] + 2, -30, -10);
                check(panel(c, name)[2] < sized[2], name + " resizes from its corner: " + sized[2] + " -> " + panel(c, name)[2]);
            }
            check(!setting("enemy.x").equals("default") && !setting("alert.x").equals("default"), "positions are saved");
            c.takeScreenshot("editor");
            c.runOnClient(mc -> mc.gui.setScreen(null));

            // Control center: every tab opens and every button is on screen.
            c.runOnClient(mc -> mc.player.connection.sendCommand("lsn"));
            c.waitTicks(10);
            for (int tab = 0; tab < 6; tab++) {
                double[] at = c.computeOnClient(mc -> {
                    var screen = mc.gui.screen();
                    int w = Math.min(440, screen.width - 16);
                    int h = Math.min(232, screen.height - 8);
                    return new double[] {(screen.width - w) / 2 + 48, (screen.height - h) / 2 + 50};
                });
                drag(c, at[0], at[1] + tab * 24, 0, 0);
                check(c.computeOnClient(mc -> {
                    var screen = mc.gui.screen();
                    if (screen == null || !screen.getClass().getSimpleName().equals("LSNPlusScreen")) return false;
                    return screen.children().stream().allMatch(child -> !(child instanceof AbstractWidget widget)
                        || widget.getX() >= 0 && widget.getY() >= 0 && widget.getRight() <= screen.width && widget.getBottom() <= screen.height);
                }), "control center tab " + tab + " fits the window");
                String page = c.computeOnClient(mc -> {
                    try {
                        var field = mc.gui.screen().getClass().getDeclaredField("page");
                        field.setAccessible(true);
                        return String.valueOf(field.get(mc.gui.screen()));
                    } catch (ReflectiveOperationException e) {
                        throw new RuntimeException(e);
                    }
                });
                check(page.equals(new String[] {"GENERAL", "HUD", "CANNON", "ONLINE", "SOUNDS", "KEYS"}[tab]), "clicking tab " + tab + " opens " + page);
                c.takeScreenshot("menu-" + tab);
                if (tab == 3) {
                    c.getInput().typeChars("GuiEnemy");
                    c.getInput().pressKey(InputConstants.KEY_RETURN);
                    c.waitTicks(10);
                    check(c.computeOnClient(mc -> ((java.util.Set<?>) call("dev.cannonlines.EnemyList", "all", new Class<?>[0])).contains("GuiEnemy")),
                        "a typed name is added to the enemy list from the menu");
                    check(c.computeOnClient(mc -> (Boolean) call("dev.cannonlines.Sounds", "played", new Class<?>[] {String.class}, "add")),
                        "adding an enemy makes a sound");
                    c.takeScreenshot("menu-enemy-added");
                    c.runOnClient(mc -> call("dev.cannonlines.EnemyList", "removeFromMenu", new Class<?>[] {String.class}, "GuiEnemy"));
                    c.waitTicks(10);
                    check(c.computeOnClient(mc -> !((java.util.Set<?>) call("dev.cannonlines.EnemyList", "all", new Class<?>[0])).contains("GuiEnemy")),
                        "and removed again");
                }
                if (tab == 4) {
                    for (String kind : new String[] {"Raid TNT", "Eye of Ender", "Vex", "Cannon"}) {
                        c.runOnClient(mc -> call("dev.cannonlines.Sounds", "alert", new Class<?>[] {String.class}, kind));
                        c.waitTicks(2);
                    }
                }
            }
            check(c.computeOnClient(mc -> mc.getSoundManager().getSoundEvent(
                    net.minecraft.resources.Identifier.fromNamespaceAndPath("lsnplus", "alert.buzz")) != null),
                "the eye and vex buzz is in the mod's sounds");
            check(c.computeOnClient(mc -> mc.getSoundManager().getSoundEvent(
                    net.minecraft.resources.Identifier.fromNamespaceAndPath("lsnplus", "alert.pump")) != null),
                "the raid TNT shotgun is in the mod's sounds");
            check(c.computeOnClient(mc -> mc.getSoundManager().getSoundEvent(
                    net.minecraft.resources.Identifier.fromNamespaceAndPath("lsnplus", "alert.reveal")) != null),
                "the cannon sound is in the mod's sounds");
            for (String sound : new String[] {"tab", "alert", "open", "buzz", "pump", "reveal"}) {
                check(c.computeOnClient(mc -> (Boolean) call("dev.cannonlines.Sounds", "played", new Class<?>[] {String.class}, sound)),
                    "sound played: " + sound);
            }
            // Keys are set on the LSN+ screen: click a key, press a new one.
            int managed = c.computeOnClient(mc -> ((List<?>) call("dev.cannonlines.Keys", "managed", new Class<?>[0])).size());
            check(managed >= 6, "LSN+ and Ping Wheel keys are listed on the Keys tab: " + managed);
            double[] first = c.computeOnClient(mc -> {
                var screen = mc.gui.screen();
                int w = Math.min(440, screen.width - 16);
                int h = Math.min(232, screen.height - 8);
                return new double[] {(screen.width - w) / 2 + w - 54, (screen.height - h) / 2 + 49};
            });
            drag(c, first[0], first[1], 0, 0);
            c.getInput().pressKey(InputConstants.KEY_K);
            c.waitTicks(10);
            var keys = FabricLoader.getInstance().getConfigDir().resolve("lsnplus-keys.json");
            try {
                String saved = java.nio.file.Files.readString(keys);
                check(saved.contains("key.keyboard.k"), "a new key is bound and saved: " + saved);
            } catch (java.io.IOException e) {
                throw new RuntimeException(e);
            }
            c.takeScreenshot("menu-keys-bound");
            check(c.computeOnClient(mc -> (Boolean) call("dev.cannonlines.Sounds", "played", new Class<?>[] {String.class}, "bound")
                || (Boolean) call("dev.cannonlines.Sounds", "played", new Class<?>[] {String.class}, "clash")), "binding a key makes a sound");

            boolean mendWas = c.computeOnClient(mc -> (Boolean) call("dev.cannonlines.MendIq", "isEnabled", new Class<?>[0]));
            c.runOnClient(mc -> call("dev.cannonlines.MendIq", "setEnabled", new Class<?>[] {boolean.class}, !mendWas));
            boolean mendNow = c.computeOnClient(mc -> (Boolean) call("dev.cannonlines.MendIq", "isEnabled", new Class<?>[0]));
            check(mendNow != mendWas, "smart mend switches " + mendWas + " -> " + mendNow);
            // Smart mend stays off when the master switch is turned off and on again.
            c.runOnClient(mc -> call("net.lifesteal.lsnplus.client.LSNPlusClient", "setEnabled", new Class<?>[] {boolean.class}, false));
            c.waitTicks(5);
            c.runOnClient(mc -> call("net.lifesteal.lsnplus.client.LSNPlusClient", "setEnabled", new Class<?>[] {boolean.class}, true));
            check(c.computeOnClient(mc -> (Boolean) call("dev.cannonlines.MendIq", "isEnabled", new Class<?>[0])) == mendNow,
                "smart mend choice survives the master switch");
            c.runOnClient(mc -> call("dev.cannonlines.MendIq", "setEnabled", new Class<?>[] {boolean.class}, mendWas));
            c.runOnClient(mc -> call("dev.cannonlines.MendIq", "openSettings",
                new Class<?>[] {net.minecraft.client.gui.screens.Screen.class}, mc.gui.screen()));
            c.waitTicks(10);
            check(c.computeOnClient(mc -> mc.gui.screen() != null && mc.gui.screen().getClass().getName().startsWith("dev.mendinginfo")),
                "Mend IQ settings open");
            c.runOnClient(mc -> {
                mc.gui.setScreen(null);
                call("dev.cannonlines.CannonLinesClient", "openAutoReconnectScreen", new Class<?>[0]);
            });
            c.waitTicks(10);
            c.takeScreenshot("reconnect");
            c.runOnClient(mc -> {
                for (var key : mc.options.keyMappings) {
                    String id = key.getName() + " " + key.getCategory().id();
                    check(!id.contains("lsnplus") && !id.contains("cannonlines") && !id.contains("pingwheel") && !id.contains("ping-wheel"),
                        "not in Minecraft's Controls list: " + key.getName());
                }
                mc.gui.setScreen(null);
            });
        }
        if (!failures.isEmpty()) throw new AssertionError(failures.size() + " check(s) failed: " + failures);
        System.out.println("LSNTEST ALL PASSED");
    }
}
