package net.lifesteal.lsnplus.client;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;

final class CannonLinesModule {
    private static final double MAX_DISTANCE=48.0, TRAIL_LENGTH=64.0, TRAIL_SPACING=0.45;
    private static final int PING_LIFETIME=200;
    private static KeyBinding pingKey;
    private static boolean trailsEnabled=true;
    private static int tick, pingTicks;
    private static double pingX,pingY,pingZ;
    private static String status="Ready";

    private CannonLinesModule(){}

    static void initialize(){
        pingKey=KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.lsnplus.distance_ping",InputUtil.Type.KEYSYM,InputUtil.GLFW_KEY_V,KeyBinding.Category.MISC));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher,registryAccess)->{
            dispatcher.register(ClientCommandManager.literal("cannonlines").executes(ctx->{
                trailsEnabled=!trailsEnabled;
                status="Cannon trails "+(trailsEnabled?"ON":"OFF");
                ctx.getSource().sendFeedback(Text.literal(status));
                return Command.SINGLE_SUCCESS;
            }));
            dispatcher.register(ClientCommandManager.literal("cannondev").executes(ctx->{
                MinecraftClient client=MinecraftClient.getInstance();
                String name=client.player==null?"":client.player.getGameProfile().name();
                if(!name.equalsIgnoreCase("vyteisgay")){ctx.getSource().sendFeedback(Text.literal("You are not on the LSN+ developer list."));return 0;}
                ctx.getSource().sendFeedback(Text.literal("LSN+ developer tools: "+status+" | Trails="+(trailsEnabled?"ON":"OFF")));
                return Command.SINGLE_SUCCESS;
            }).then(ClientCommandManager.literal("trails").then(ClientCommandManager.argument("state",StringArgumentType.word()).executes(ctx->{
                MinecraftClient client=MinecraftClient.getInstance();
                String name=client.player==null?"":client.player.getGameProfile().name();
                if(!name.equalsIgnoreCase("vyteisgay"))return 0;
                String value=StringArgumentType.getString(ctx,"state");
                if(!value.equalsIgnoreCase("on")&&!value.equalsIgnoreCase("off"))return 0;
                trailsEnabled=value.equalsIgnoreCase("on");
                ctx.getSource().sendFeedback(Text.literal("Cannon trails "+value.toUpperCase()));
                return Command.SINGLE_SUCCESS;
            }))));
        });
        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR,
                Identifier.of("lsnplus","cannonlines_hud"),CannonLinesModule::renderHud);
    }

    static void tick(MinecraftClient client,int currentTick){
        tick=currentTick;
        if(!LSNPlusClient.isEnabled())return;
        if(client.player==null||client.world==null){pingTicks=0;return;}
        while(pingKey.wasPressed())createPing(client);
        updatePing(client);
        if(trailsEnabled&&currentTick%2==0)renderSlimeTrails(client);
    }

    private static void renderSlimeTrails(MinecraftClient client){
        var player=client.player;
        for(Entity entity:client.world.getEntities()){
            if(!(entity instanceof SlimeEntity)||!entity.isAlive()||entity==player)continue;
            if(entity.squaredDistanceTo(player)>MAX_DISTANCE*MAX_DISTANCE)continue;
            var look=entity.getRotationVec(1.0f);
            double h=Math.sqrt(look.x*look.x+look.z*look.z);
            if(h<0.0001)continue;
            double angle=Math.atan2(look.z,look.x);
            double snap=Math.rint(angle/(Math.PI/4.0))*(Math.PI/4.0);
            double dx=Math.cos(snap), dz=Math.sin(snap);
            double rearX=entity.getX()-dx*(Math.max(0.45,entity.getWidth()*0.5)+0.08);
            double rearY=entity.getY()+entity.getHeight()*0.55;
            double rearZ=entity.getZ()-dz*(Math.max(0.45,entity.getWidth()*0.5)+0.08);
            int sample=0;
            for(double distance=0;distance<=TRAIL_LENGTH;distance+=TRAIL_SPACING){
                if((sample++ + currentPhase(client))%4!=0)continue;
                spawnParticle(client.world,ParticleTypes.END_ROD,rearX-dx*distance,rearY,rearZ-dz*distance,0.0,0.0,0.0);
            }
        }
    }

    private static int currentPhase(MinecraftClient client){return (tick/2)%4;}

    private static void createPing(MinecraftClient client){
        HitResult result=client.player.raycast(128.0,1.0f,false);
        if(!(result instanceof BlockHitResult block)){
            client.player.sendMessage(Text.literal("Distance ping: aim at a block first."),true);return;
        }
        pingX=block.getBlockPos().getX()+0.5;pingY=block.getBlockPos().getY()+0.5;pingZ=block.getBlockPos().getZ()+0.5;
        pingTicks=PING_LIFETIME;
        client.player.sendMessage(Text.literal("Ping placed • "+Math.round(Math.sqrt(client.player.squaredDistanceTo(pingX,pingY,pingZ)))+" blocks"),false);
    }

    private static void updatePing(MinecraftClient client){
        if(pingTicks<=0)return;
        pingTicks--;
        if(client.world==null){pingTicks=0;return;}
        if(tick%3==0){spawnParticle(client.world,ParticleTypes.HAPPY_VILLAGER,pingX,pingY+0.15,pingZ,0.0,0.025,0.0);spawnParticle(client.world,ParticleTypes.END_ROD,pingX,pingY+0.45,pingZ,0.0,0.015,0.0);}
        if(pingTicks==0)client.player.sendMessage(Text.literal("Distance ping expired."),true);
        else if(tick%20==0)client.player.sendMessage(Text.literal("Ping • "+Math.round(Math.sqrt(client.player.squaredDistanceTo(pingX,pingY,pingZ)))+" blocks"),true);
    }

    private static void spawnParticle(Object world,Object particle,double x,double y,double z,double vx,double vy,double vz){
        for(var method:world.getClass().getMethods()){
            if(!(method.getName().equals("addParticle")||method.getName().equals("addParticleClient"))||method.getParameterCount()!=7)continue;
            try{method.invoke(world,particle,x,y,z,vx,vy,vz);return;}catch(ReflectiveOperationException|IllegalArgumentException ignored){}
        }
    }

    private static void renderHud(DrawContext context,RenderTickCounter counter){
        MinecraftClient client=MinecraftClient.getInstance();
        if(!LSNPlusClient.isEnabled()||client.player==null)return;
        int x=8,y=110,width=174,rows=1+(pingTicks>0?1:0);
        context.fill(x,y,x+width,y+rows*13+8,0xA9000000);
        context.fill(x,y,x+width,y+2,0xFF4BC9A3);
        context.drawTextWithShadow(client.textRenderer,Text.literal("CANNONLINES  "+(trailsEnabled?"ON":"OFF")),x+6,y+6,0xFFFFFFFF);
        if(pingTicks>0)context.drawTextWithShadow(client.textRenderer,
                Text.literal("Ping: "+Math.round(Math.sqrt(client.player.squaredDistanceTo(pingX,pingY,pingZ)))+" blocks"),
                x+6,y+19,0xFF7FFFD4);
    }
}
