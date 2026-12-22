package net.lifesteal.lsnplus.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ThreadLocalRandom;

/** Local Tetris-style phone game ported from the MinecraftPhone project; no phone calls or camera apps. */
final class PhoneGameModule {
    private static KeyMapping openKey, leftKey, rightKey, downKey, rotateKey, dropKey, resetKey;
    private static boolean open;
    private static int repeatTicks;
    private static final Tetris game = new Tetris();

    private PhoneGameModule() { }

    static void initialize() {
        openKey = key("key.lsnplus.phone_game", InputConstants.KEY_P);
        leftKey = key("key.lsnplus.phone_left", InputConstants.KEY_A);
        rightKey = key("key.lsnplus.phone_right", InputConstants.KEY_D);
        downKey = key("key.lsnplus.phone_down", InputConstants.KEY_S);
        rotateKey = key("key.lsnplus.phone_rotate", InputConstants.KEY_W);
        dropKey = key("key.lsnplus.phone_drop", InputConstants.KEY_SPACE);
        resetKey = key("key.lsnplus.phone_restart", InputConstants.KEY_R);

        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("lsnplus", "phone_game"),
                PhoneGameModule::render);
    }

    private static KeyMapping key(String translation, int glfwKey) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping(
                translation, InputConstants.Type.KEYBOARD, glfwKey, KeyMapping.Category.MISC));
    }

    static void tickStart(Minecraft client) {
        if (!open || !LSNPlusClient.isEnabled()) return;
        // The mini-game uses WASD, so suppress Minecraft movement while its panel is open.
        Object options = readField(client, "options");
        if (options == null) return;
        for (String name : new String[]{"keyUp", "keyDown", "keyLeft", "keyRight"}) {
            Object binding = readField(options, name);
            if (binding != null) invoke(binding, "setDown", false);
        }
    }

    static void tickEnd(Minecraft client) {
        if (openKey == null) initialize();
        while (openKey.consumeClick()) {
            open = !open;
            repeatTicks = 0;
            if (client.player != null) client.player.sendOverlayMessage(
                    Component.literal(open ? "LSN+ Phone Game opened — WASD to play, P to close."
                            : "LSN+ Phone Game closed."));
        }
        if (!open || !LSNPlusClient.isEnabled()) return;

        while (resetKey.consumeClick()) game.reset();
        while (rotateKey.consumeClick()) game.rotate();
        while (dropKey.consumeClick()) game.hardDrop();

        repeatTicks++;
        if (repeatTicks % 4 == 0) {
            if (leftKey.isDown()) game.move(-1, 0);
            if (rightKey.isDown()) game.move(1, 0);
            if (downKey.isDown()) game.move(0, 1);
        }
        game.tick();
    }

    private static void render(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (!open || !LSNPlusClient.isEnabled() || mc.player == null) return;

        int cell = 8;
        int boardWidth = Tetris.WIDTH * cell;
        int boardHeight = Tetris.HEIGHT * cell;
        int x = mc.getWindow().getGuiScaledWidth() - boardWidth - 18;
        int y = 20;
        graphics.fill(x - 8, y - 15, x + boardWidth + 8, y + boardHeight + 36, 0xE9141926);
        graphics.fill(x - 8, y - 15, x + boardWidth + 8, y - 13, 0xFF42D9A0);
        graphics.text(mc.font, Component.literal("LSN+ PHONE • TETRIS"), x, y - 10, 0xFFFFFFFF, true);

        for (int row = 0; row < Tetris.HEIGHT; row++) {
            for (int col = 0; col < Tetris.WIDTH; col++) {
                int color = game.board[row][col];
                graphics.fill(x + col * cell, y + row * cell,
                        x + col * cell + cell - 1, y + row * cell + cell - 1,
                        color == 0 ? 0xFF283244 : color);
            }
        }
        for (int[] part : game.active) {
            int px = game.x + part[0];
            int py = game.y + part[1];
            if (px >= 0 && px < Tetris.WIDTH && py >= 0 && py < Tetris.HEIGHT) {
                graphics.fill(x + px * cell, y + py * cell,
                        x + px * cell + cell - 1, y + py * cell + cell - 1, game.color);
            }
        }
        graphics.text(mc.font, Component.literal("Score: " + game.score), x, y + boardHeight + 5, 0xFFFFFFFF, true);
        graphics.text(mc.font, Component.literal(game.gameOver ? "GAME OVER • R to restart" :
                "A/D move • W rotate • S drop • SPACE hard drop • P close"),
                x - 42, y + boardHeight + 18, 0xFFB8C6D9, true);
    }

    private static Object readField(Object target, String name) {
        if (target == null) return null;
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (ReflectiveOperationException ignored) { }
        }
        return null;
    }

    private static void invoke(Object target, String name, Object arg) {
        if (target == null) return;
        for (Method method : target.getClass().getMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != 1) continue;
            try {
                method.invoke(target, arg);
                return;
            } catch (ReflectiveOperationException ignored) { }
        }
    }

    private static final class Tetris {
        static final int WIDTH = 10, HEIGHT = 16;
        private static final int[][][] SHAPES = {
                {{0,1},{1,1},{2,1},{3,1}},
                {{0,0},{1,0},{0,1},{1,1}},
                {{1,0},{0,1},{1,1},{2,1}},
                {{0,0},{0,1},{1,1},{2,1}},
                {{2,0},{0,1},{1,1},{2,1}},
                {{1,0},{2,0},{0,1},{1,1}},
                {{0,0},{1,0},{1,1},{2,1}}
        };
        final int[][] board = new int[HEIGHT][WIDTH];
        int[][] active;
        int x, y, color, score, ticks;
        boolean gameOver;

        Tetris() { reset(); }

        void reset() {
            for (int[] row : board) java.util.Arrays.fill(row, 0);
            score = 0;
            ticks = 0;
            gameOver = false;
            spawn();
        }

        void tick() {
            if (gameOver) return;
            ticks++;
            if (ticks % 18 == 0 && !move(0, 1)) lock();
        }

        boolean move(int dx, int dy) {
            if (gameOver || collides(x + dx, y + dy, active)) return false;
            x += dx; y += dy;
            return true;
        }

        void rotate() {
            if (gameOver) return;
            int[][] rotated = new int[active.length][2];
            for (int i = 0; i < active.length; i++) {
                rotated[i][0] = 3 - active[i][1];
                rotated[i][1] = active[i][0];
            }
            if (!collides(x, y, rotated)) active = rotated;
        }

        void hardDrop() {
            if (gameOver) return;
            while (move(0, 1)) { }
            lock();
        }

        private boolean collides(int nx, int ny, int[][] shape) {
            for (int[] part : shape) {
                int px = nx + part[0], py = ny + part[1];
                if (px < 0 || px >= WIDTH || py >= HEIGHT) return true;
                if (py >= 0 && board[py][px] != 0) return true;
            }
            return false;
        }

        private void spawn() {
            active = SHAPES[ThreadLocalRandom.current().nextInt(SHAPES.length)];
            active = copy(active);
            x = 3; y = 0;
            color = 0xFF000000 | ThreadLocalRandom.current().nextInt(0xFFFFFF);
            if (collides(x, y, active)) gameOver = true;
        }

        private void lock() {
            for (int[] part : active) {
                int px = x + part[0], py = y + part[1];
                if (py < 0) { gameOver = true; return; }
                if (py < HEIGHT && px >= 0 && px < WIDTH) board[py][px] = color;
            }
            clearRows();
            spawn();
        }

        private void clearRows() {
            int cleared = 0;
            for (int row = HEIGHT - 1; row >= 0; row--) {
                boolean full = true;
                for (int col = 0; col < WIDTH; col++) if (board[row][col] == 0) { full = false; break; }
                if (full) {
                    cleared++;
                    for (int r = row; r > 0; r--) System.arraycopy(board[r - 1], 0, board[r], 0, WIDTH);
                    java.util.Arrays.fill(board[0], 0);
                    row++;
                }
            }
            score += switch (cleared) { case 1 -> 100; case 2 -> 300; case 3 -> 500; case 4 -> 800; default -> 0; };
        }

        private static int[][] copy(int[][] source) {
            int[][] result = new int[source.length][2];
            for (int i = 0; i < source.length; i++) result[i] = source[i].clone();
            return result;
        }
    }
}
