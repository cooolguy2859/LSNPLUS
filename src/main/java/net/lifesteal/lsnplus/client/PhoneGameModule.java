package net.lifesteal.lsnplus.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ThreadLocalRandom;

/** Local Tetris mini-game, using WASD, opened with P. */
final class PhoneGameModule {
    private static KeyBinding openKey, leftKey, rightKey, downKey, rotateKey, dropKey, resetKey;
    private static boolean open;
    private static int repeatTicks;
    private static final Tetris game = new Tetris();

    private PhoneGameModule() { }

    static void initialize() {
        openKey = key("key.lsnplus.phone_game", InputUtil.GLFW_KEY_P);
        leftKey = key("key.lsnplus.phone_left", InputUtil.GLFW_KEY_A);
        rightKey = key("key.lsnplus.phone_right", InputUtil.GLFW_KEY_D);
        downKey = key("key.lsnplus.phone_down", InputUtil.GLFW_KEY_S);
        rotateKey = key("key.lsnplus.phone_rotate", InputUtil.GLFW_KEY_W);
        dropKey = key("key.lsnplus.phone_drop", InputUtil.GLFW_KEY_SPACE);
        resetKey = key("key.lsnplus.phone_restart", InputUtil.GLFW_KEY_R);
        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR,
                Identifier.of("lsnplus", "phone_game"), PhoneGameModule::render);
    }

    private static KeyBinding key(String translation, int glfwKey) {
        return KeyBindingHelper.registerKeyBinding(new KeyBinding(
                translation, InputUtil.Type.KEYSYM, glfwKey, KeyBinding.Category.MISC));
    }

    static void tickStart(MinecraftClient client) {
        if (!open || !LSNPlusClient.isEnabled()) return;
        client.options.forwardKey.setPressed(false);
        client.options.backKey.setPressed(false);
        client.options.leftKey.setPressed(false);
        client.options.rightKey.setPressed(false);
    }

    static void tickEnd(MinecraftClient client) {
        while (openKey.wasPressed()) {
            open = !open;
            repeatTicks = 0;
            if (client.player != null) client.player.sendMessage(Text.literal(open
                    ? "LSN+ Phone Game opened — WASD to play, P to close."
                    : "LSN+ Phone Game closed."), true);
        }
        if (!open || !LSNPlusClient.isEnabled()) return;

        while (resetKey.wasPressed()) game.reset();
        while (rotateKey.wasPressed()) game.rotate();
        while (dropKey.wasPressed()) game.hardDrop();

        repeatTicks++;
        if (repeatTicks % 4 == 0) {
            if (leftKey.isPressed()) game.move(-1, 0);
            if (rightKey.isPressed()) game.move(1, 0);
            if (downKey.isPressed()) game.move(0, 1);
        }
        game.tick();
    }

    private static void render(DrawContext context, RenderTickCounter tickCounter) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!open || !LSNPlusClient.isEnabled() || mc.player == null) return;
        int cell = 8;
        int boardWidth = Tetris.WIDTH * cell;
        int boardHeight = Tetris.HEIGHT * cell;
        int x = mc.getWindow().getScaledWidth() - boardWidth - 18;
        int y = 20;
        context.fill(x - 8, y - 15, x + boardWidth + 8, y + boardHeight + 36, 0xE9141926);
        context.fill(x - 8, y - 15, x + boardWidth + 8, y - 13, 0xFF42D9A0);
        context.drawTextWithShadow(mc.textRenderer, Text.literal("LSN+ PHONE • TETRIS"), x, y - 10, 0xFFFFFFFF);
        for (int row = 0; row < Tetris.HEIGHT; row++) {
            for (int col = 0; col < Tetris.WIDTH; col++) {
                int color = game.board[row][col];
                context.fill(x + col * cell, y + row * cell,
                        x + col * cell + cell - 1, y + row * cell + cell - 1,
                        color == 0 ? 0xFF283244 : color);
            }
        }
        for (int[] part : game.active) {
            int px = game.x + part[0], py = game.y + part[1];
            if (px >= 0 && px < Tetris.WIDTH && py >= 0 && py < Tetris.HEIGHT) {
                context.fill(x + px * cell, y + py * cell,
                        x + px * cell + cell - 1, y + py * cell + cell - 1, game.color);
            }
        }
        context.drawTextWithShadow(mc.textRenderer, Text.literal("Score: " + game.score),
                x, y + boardHeight + 5, 0xFFFFFFFF);
        context.drawTextWithShadow(mc.textRenderer, Text.literal(game.gameOver
                ? "GAME OVER • R to restart"
                : "A/D move • W rotate • S drop • SPACE hard drop • P close"),
                x - 42, y + boardHeight + 18, 0xFFB8C6D9);
    }

    private static final class Tetris {
        static final int WIDTH = 10, HEIGHT = 16;
        private static final int[][][] SHAPES = {
                {{0,1},{1,1},{2,1},{3,1}}, {{0,0},{1,0},{0,1},{1,1}},
                {{1,0},{0,1},{1,1},{2,1}}, {{0,0},{0,1},{1,1},{2,1}},
                {{2,0},{0,1},{1,1},{2,1}}, {{1,0},{2,0},{0,1},{1,1}},
                {{0,0},{1,0},{1,1},{2,1}}
        };
        final int[][] board = new int[HEIGHT][WIDTH];
        int[][] active;
        int x,y,color,score,ticks;
        boolean gameOver;
        Tetris(){reset();}
        void reset(){for(int[] row:board) java.util.Arrays.fill(row,0); score=0;ticks=0;gameOver=false;spawn();}
        void tick(){if(gameOver)return;ticks++;if(ticks%18==0&&!move(0,1))lock();}
        boolean move(int dx,int dy){if(gameOver||collides(x+dx,y+dy,active))return false;x+=dx;y+=dy;return true;}
        void rotate(){if(gameOver)return;int[][] r=new int[active.length][2];for(int i=0;i<active.length;i++){r[i][0]=3-active[i][1];r[i][1]=active[i][0];}if(!collides(x,y,r))active=r;}
        void hardDrop(){if(gameOver)return;while(move(0,1)){}lock();}
        private boolean collides(int nx,int ny,int[][] shape){for(int[] part:shape){int px=nx+part[0],py=ny+part[1];if(px<0||px>=WIDTH||py>=HEIGHT)return true;if(py>=0&&board[py][px]!=0)return true;}return false;}
        private void spawn(){active=copy(SHAPES[ThreadLocalRandom.current().nextInt(SHAPES.length)]);x=3;y=0;color=0xFF000000|ThreadLocalRandom.current().nextInt(0xFFFFFF);if(collides(x,y,active))gameOver=true;}
        private void lock(){for(int[] part:active){int px=x+part[0],py=y+part[1];if(py<0){gameOver=true;return;}if(py<HEIGHT&&px>=0&&px<WIDTH)board[py][px]=color;}clearRows();spawn();}
        private void clearRows(){int cleared=0;for(int row=HEIGHT-1;row>=0;row--){boolean full=true;for(int col=0;col<WIDTH;col++)if(board[row][col]==0){full=false;break;}if(full){cleared++;for(int r=row;r>0;r--)System.arraycopy(board[r-1],0,board[r],0,WIDTH);java.util.Arrays.fill(board[0],0);row++;}}score+=switch(cleared){case 1->100;case 2->300;case 3->500;case 4->800;default->0;};}
        private static int[][] copy(int[][] source){int[][] out=new int[source.length][2];for(int i=0;i<source.length;i++)out[i]=source[i].clone();return out;}
    }
}
