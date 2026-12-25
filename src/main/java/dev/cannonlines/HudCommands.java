package dev.cannonlines;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;

/** /enemy, /enemyhud, /alerthud and /cannonlines. */
final class HudCommands {
    private HudCommands() {}

    static void register(CommandDispatcher<FabricClientCommandSource> dispatcher,
                         BooleanSupplier linesOn, Consumer<Boolean> setLines, int defaultLength) {
        dispatcher.register(ClientCommandManager.literal("enemy")
            .executes(c -> say(c.getSource(), "/enemy add <player>, /enemy remove <player>, /enemy list"))
            .then(ClientCommandManager.literal("add").then(ClientCommandManager.argument("player", StringArgumentType.word()).executes(c -> {
                String name = StringArgumentType.getString(c, "player");
                if (net.lifesteal.lsnplus.client.LSNPlusClient.changeSharedEnemy("add", name)) return 1;
                return say(c.getSource(), EnemyList.add(name) ? "Added " + name + " to your enemy list." : name + " is already on your enemy list.");
            })))
            .then(ClientCommandManager.literal("remove").then(ClientCommandManager.argument("player", StringArgumentType.word()).executes(c -> {
                String name = StringArgumentType.getString(c, "player");
                boolean local = EnemyList.remove(name);
                if (net.lifesteal.lsnplus.client.LSNPlusClient.changeSharedEnemy("remove", name)) return 1;
                return say(c.getSource(), local ? "Removed " + name + " from your enemy list." : name + " wasn't on your enemy list.");
            })))
            .then(ClientCommandManager.literal("list").executes(c -> say(c.getSource(), EnemyList.all().isEmpty()
                ? "The enemy list is empty. Use /enemy add <player>." : "Enemies: " + String.join(", ", EnemyList.all())))));
        dispatcher.register(panel("enemyhud", Hud.Panel.ENEMY));
        dispatcher.register(panel("alerthud", Hud.Panel.ALERTS));
        dispatcher.register(ClientCommandManager.literal("cannonlines")
            .executes(c -> lines(c.getSource(), setLines, !linesOn.getAsBoolean()))
            .then(ClientCommandManager.literal("on").executes(c -> lines(c.getSource(), setLines, true)))
            .then(ClientCommandManager.literal("off").executes(c -> lines(c.getSource(), setLines, false)))
            .then(ClientCommandManager.literal("length").then(ClientCommandManager.argument("blocks", IntegerArgumentType.integer(1, 500)).executes(c -> {
                int length = IntegerArgumentType.getInteger(c, "blocks");
                Settings.set("lines.length", length);
                return say(c.getSource(), "Cannon line length set to " + length + " blocks");
            })))
            .then(ClientCommandManager.literal("flip").executes(c -> {
                Settings.set("lines.flip", !Settings.bool("lines.flip", false));
                return say(c.getSource(), "Cannon lines now point the other way.");
            }))
            .then(ClientCommandManager.literal("turn").executes(c -> {
                CannonMemory.turnMore();
                return say(c.getSource(), "Cannon lines are now turned " + CannonMemory.turn() + " degrees.");
            }))
            .then(ClientCommandManager.literal("height").then(ClientCommandManager.argument("tenths", IntegerArgumentType.integer(0, 40)).executes(c -> {
                double height = IntegerArgumentType.getInteger(c, "tenths") / 10.0;
                Settings.set("lines.height", height);
                return say(c.getSource(), "Cannon lines start " + height + " blocks above the cannon's base.");
            })))
            .then(ClientCommandManager.literal("clear").executes(c -> {
                CannonMemory.clear();
                return say(c.getSource(), "Forgot all remembered cannons.");
            }))
            .then(ClientCommandManager.literal("status").executes(c -> say(c.getSource(), "Cannon lines: " + (linesOn.getAsBoolean() ? "ON" : "OFF")
                + ", length " + (int) Settings.number("lines.length", defaultLength) + ", remembered cannons " + CannonMemory.count()))));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> panel(String root, Hud.Panel panel) {
        return ClientCommandManager.literal(root)
            .executes(c -> toggle(c.getSource(), panel, !panel.on()))
            .then(ClientCommandManager.literal("on").executes(c -> toggle(c.getSource(), panel, true)))
            .then(ClientCommandManager.literal("off").executes(c -> toggle(c.getSource(), panel, false)))
            .then(ClientCommandManager.literal("edit").executes(c -> {
                Hud.openEditorSoon();
                return Command.SINGLE_SUCCESS;
            }))
            .then(ClientCommandManager.literal("reset").executes(c -> {
                panel.reset();
                return say(c.getSource(), panel.title + " position and size reset.");
            }))
            .then(ClientCommandManager.literal("size").then(ClientCommandManager.argument("percent",
                    IntegerArgumentType.integer(Hud.MIN_SCALE, Hud.MAX_SCALE)).executes(c -> {
                panel.setScale(IntegerArgumentType.getInteger(c, "percent"));
                return say(c.getSource(), panel.title + " size: " + panel.scale() + "%");
            })))
            .then(ClientCommandManager.literal("move").then(ClientCommandManager.argument("x", IntegerArgumentType.integer(0, 100))
                .then(ClientCommandManager.argument("y", IntegerArgumentType.integer(0, 100)).executes(c -> {
                    int x = IntegerArgumentType.getInteger(c, "x");
                    int y = IntegerArgumentType.getInteger(c, "y");
                    panel.moveTo(x, y, 100, 100);
                    return say(c.getSource(), panel.title + " moved to " + x + "% across, " + y + "% down.");
                }))));
    }

    private static int lines(FabricClientCommandSource source, Consumer<Boolean> setLines, boolean on) {
        setLines.accept(on);
        Settings.set("lines.on", on);
        return say(source, "CannonLines: " + (on ? "ON" : "OFF"));
    }

    private static int toggle(FabricClientCommandSource source, Hud.Panel panel, boolean on) {
        panel.setOn(on);
        return say(source, panel.title + " HUD: " + (on ? "ON" : "OFF"));
    }

    private static int say(FabricClientCommandSource source, String text) {
        source.sendFeedback(Component.literal(text));
        return Command.SINGLE_SUCCESS;
    }
}
