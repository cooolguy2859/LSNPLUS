package net.lifesteal.lsnplus.client;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

final class CannonLinesModule {
    private static final double MAX_DISTANCE=48.0, TRAIL_LENGTH=64.0, TRAIL_SPACING=0.45;
    private static final Set<String> DEVELOPERS=Set.of("vyteisgay","_______R________");
    private static final Set<String> ENEMIES=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private static final Path ENEMY_FILE=net.fabricmc.loader.api.FabricLoader.getInstance()
            .getConfigDir().resolve("lsnplus-enemies.txt");
    private static KeyBinding pingKey;
    private static boolean trailsEnabled=true, hitBlockEnabled=true;
    private static int tick,pingTicks;
    private static double pingX,pingY,pingZ;

    private CannonLinesModule(){}

    static void initialize(){
        loadEnemies();
        pingKey=KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.lsnplus.distance_ping",InputUtil.Type.KEYSYM,InputUtil.GLFW_KEY_V,KeyBinding.Category.MISC));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher,registryAccess)->{
            dispatcher.register(ClientCommandManager.literal("cannonlines").executes(ctx->{
                trailsEnabled=!trailsEnabled;
                ctx.getSource().sendFeedback(Text.literal("Cannon trails "+(trailsEnabled?"ON":"OFF")));
                return Command.SINGLE_SUCCESS;
            }));
            dispatcher.register(ClientCommandManager.literal("cannondev").executes(ctx->{
                if(!isDeveloper()){ctx.getSource().sendFeedback(Text.literal("You are not on the LSN+ developer list."));return 0;}
                ctx.getSource().sendFeedback(Text.literal("LSN+ developer tools: trails="+(trailsEnabled?"ON":"OFF")+", hit-block="+(hitBlockEnabled?"ON":"OFF")));
                return Command.SINGLE_SUCCESS;
            }).then(ClientCommandManager.literal("trails").then(ClientCommandManager.argument("state",StringArgumentType.word()).executes(ctx->{
                if(!isDeveloper())return 0;
                String s=StringArgumentType.getString(ctx,"state");
                if(!s.equalsIgnoreCase("on")&&!s.equalsIgnoreCase("off"))return 0;
                trailsEnabled=s.equalsIgnoreCase("on");
                ctx.getSource().sendFeedback(Text.literal("Cannon trails "+s.toUpperCase()));
                return Command.SINGLE_SUCCESS;
            }))));
            dispatcher.register(ClientCommandManager.literal("cannon").then(ClientCommandManager.literal("hitblock")
                .then(ClientCommandManager.literal("on").executes(ctx->{hitBlockEnabled=true;ctx.getSource().sendFeedback(Text.literal("Cannon hit-block marker ON"));return Command.SINGLE_SUCCESS;}))
                .then(ClientCommandManager.literal("off").executes(ctx->{hitBlockEnabled=false;ctx.getSource().sendFeedback(Text.literal("Cannon hit-block marker OFF"));return Command.SINGLE_SUCCESS;}))));
            dispatcher.register(ClientCommandManager.literal("lsnenemy")
                .then(ClientCommandManager.literal("add").then(ClientCommandManager.argument("player",StringArgumentType.word()).executes(ctx->{
                    String n=StringArgumentType.getString(ctx,"player");if(!n.matches("[A-Za-z0-9_]{1,16}"))return 0;
                    boolean added=ENEMIES.add(n);saveEnemies();ctx.getSource().sendFeedback(Text.literal(added?"Added "+n+" to your enemy list.":n+" is already on your enemy list."));return Command.SINGLE_SUCCESS;
                })))
                .then(ClientCommandManager.literal("remove").then(ClientCommandManager.argument("player",StringArgumentType.word()).executes(ctx->{
                    String n=StringArgumentType.getString(ctx,"player");boolean removed=ENEMIES.remove(n);saveEnemies();
                    ctx.getSource().sendFeedback(Text.literal(removed?"Removed "+n+" from your enemy list.":n+" was not on your enemy list."));return Command.SINGLE_SUCCESS;
                })))
                .then(ClientCommandManager.literal("list").executes(ctx->{
                    ctx.getSource().sendFeedback(Text.literal(ENEMIES.isEmpty()?"Your enemy list is empty. Use /lsnenemy add <player>.":"Enemies: "+String.join(", ",ENEMIES)));return Command.SINGLE_SUCCESS;
                })));
        });
    }

    private static boolean isDeveloper(){
        MinecraftClient c=MinecraftClient.getInstance();String n=c.player==null?"":c.player.getGameProfile().name();
        return DEVELOPERS.stream().anyMatch(n::equalsIgnoreCase);
    }
    private static void loadEnemies(){
        try{if(Files.exists(ENEMY_FILE))for(String s:Files.readAllLines(ENEMY_FILE)){s=s.trim();if(s.matches("[A-Za-z0-9_]{1,16}"))ENEMIES.add(s);}}catch(IOException ignored){}
    }
    private static void saveEnemies(){
        try{Files.createDirectories(ENEMY_FILE.getParent());Files.write(ENEMY_FILE,ENEMIES);}catch(IOException ignored){}
    }

    static void tick(MinecraftClient client,int currentTick){
        tick=currentTick;
        if(!LSNPlusClient.isEnabled()||client.player==null||client.world==null){pingTicks=0;return;}
        while(pingKey.wasPressed())createPing(client);
        updatePing(client);
        updateEnemyGlow(client);
        if(trailsEnabled&&tick%2==0)renderSlimeTrails(client);
        if(hitBlockEnabled&&tick%4==0)markTargetBlock(client);
    }
    private static void updateEnemyGlow(MinecraftClient c){
        for(PlayerEntity p:c.world.getPlayers()){
            if(p==c.player)continue;
            if(ENEMIES.stream().anyMatch(n->n.equalsIgnoreCase(p.getGameProfile().name())))p.setGlowing(true);
        }
    }
    private static void markTargetBlock(MinecraftClient c){
        HitResult hit=c.player.raycast(128.0,1.0f,false);
        if(hit instanceof BlockHitResult b){
            var p=b.getBlockPos();
            c.particleManager.addParticle(ParticleTypes.END_ROD,p.getX()+0.5,p.getY()+0.5,p.getZ()+0.5,0,0.01,0);
        }
    }
    private static void renderSlimeTrails(MinecraftClient c){
        var player=c.player;
        for(Entity e:c.world.getEntities()){
            if(!(e instanceof SlimeEntity)||!e.isAlive()||e==player||e.squaredDistanceTo(player)>MAX_DISTANCE*MAX_DISTANCE)continue;
            var look=e.getRotationVec(1.0f);double a=Math.atan2(look.z,look.x);double snap=Math.rint(a/(Math.PI/4.0))*(Math.PI/4.0);
            double dx=Math.cos(snap),dz=Math.sin(snap),w=Math.max(0.45,e.getWidth()*0.5)+0.08;
            double x=e.getX()-dx*w,y=e.getY()+e.getHeight()*0.55,z=e.getZ()-dz*w;
            int sample=0;for(double d=0;d<=TRAIL_LENGTH;d+=TRAIL_SPACING)if((sample++ + tick/2)%4==0)
                c.particleManager.addParticle(ParticleTypes.END_ROD,x-dx*d,y,z-dz*d,0,0,0);
        }
    }
    private static void createPing(MinecraftClient c){
        HitResult h=c.player.raycast(128.0,1.0f,false);
        if(!(h instanceof BlockHitResult b)){c.player.sendMessage(Text.literal("Distance ping: aim at a block first."),true);return;}
        pingX=b.getBlockPos().getX()+0.5;pingY=b.getBlockPos().getY()+0.5;pingZ=b.getBlockPos().getZ()+0.5;pingTicks=200;
        c.player.sendMessage(Text.literal("Ping placed • "+Math.round(Math.sqrt(c.player.squaredDistanceTo(pingX,pingY,pingZ)))+" blocks"),true);
    }
    private static void updatePing(MinecraftClient c){
        if(pingTicks<=0)return;pingTicks--;
        if(tick%3==0){c.particleManager.addParticle(ParticleTypes.HAPPY_VILLAGER,pingX,pingY+0.15,pingZ,0,0.025,0);c.particleManager.addParticle(ParticleTypes.END_ROD,pingX,pingY+0.45,pingZ,0,0.015,0);}
        if(pingTicks==0)c.player.sendMessage(Text.literal("Distance ping expired."),true);
    }
}
