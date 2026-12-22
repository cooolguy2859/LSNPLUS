package net.lifesteal.lsnplus.client;

import com.google.gson.*;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;

/** Shared global chat and shared enemy list. Requires the Worker in /backend to be deployed. */
final class SharedCommunityClient {
    private static final Gson GSON=new GsonBuilder().create();
    private static final HttpClient HTTP=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static final Path LAST_ID_FILE=FabricLoader.getInstance().getConfigDir().resolve("lsnplus-last-chat-id.txt");
    private static final AtomicBoolean CHAT_POLLING=new AtomicBoolean(),ENEMY_POLLING=new AtomicBoolean();
    private static final Set<String> ENEMIES=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private static long lastMessageId=loadLastId();
    private static boolean commandsRegistered;
    private SharedCommunityClient(){}

    static void initialize(){
        if(commandsRegistered)return;commandsRegistered=true;
        ClientCommandRegistrationCallback.EVENT.register((dispatcher,registryAccess)->{
            dispatcher.register(ClientCommandManager.literal("lsnchat")
                .then(ClientCommandManager.literal("history").executes(ctx->{lastMessageId=0;saveLastId();pollChat(MinecraftClient.getInstance());ctx.getSource().sendFeedback(()->Text.literal("Loading recent LSN+ global chat..."));return 1;}))
                .then(ClientCommandManager.literal("reply").then(ClientCommandManager.argument("id",IntegerArgumentType.integer(1))
                    .then(ClientCommandManager.argument("message",StringArgumentType.greedyString()).executes(ctx->{sendChat(MinecraftClient.getInstance(),StringArgumentType.getString(ctx,"message"),IntegerArgumentType.getInteger(ctx,"id"));return 1;}))))
                .then(ClientCommandManager.argument("message",StringArgumentType.greedyString()).executes(ctx->{sendChat(MinecraftClient.getInstance(),StringArgumentType.getString(ctx,"message"),0);return 1;})));
            dispatcher.register(ClientCommandManager.literal("lsnenemy")
                .then(ClientCommandManager.literal("list").executes(ctx->{ctx.getSource().sendFeedback(()->Text.literal(ENEMIES.isEmpty()?"The shared LSN+ enemy list is empty.":"Shared enemies: "+String.join(", ",ENEMIES)));return 1;}))
                .then(ClientCommandManager.literal("add").then(ClientCommandManager.argument("player",StringArgumentType.word()).executes(ctx->{updateEnemy(MinecraftClient.getInstance(),"add",StringArgumentType.getString(ctx,"player"));return 1;})))
                .then(ClientCommandManager.literal("remove").then(ClientCommandManager.argument("player",StringArgumentType.word()).executes(ctx->{updateEnemy(MinecraftClient.getInstance(),"remove",StringArgumentType.getString(ctx,"player"));return 1;}))));
        });
    }

    static void tick(MinecraftClient client,int tick){if(client.player==null||LSNPlusClient.getApiBaseUrl().isBlank())return;if(tick%40==0)pollChat(client);if(tick%200==0)pollEnemies(client);}
    private static String baseUrl(){String s=LSNPlusClient.getApiBaseUrl();while(s.endsWith("/"))s=s.substring(0,s.length()-1);return s;}
    private static String clientId(MinecraftClient c){return c.player==null?"unknown":c.player.getUuidAsString();}

    private static void sendChat(MinecraftClient client,String message,int replyTo){
        if(client.player==null)return;String clean=message==null?"":message.trim();
        if(clean.isEmpty()||clean.length()>500){client.player.sendMessage(Text.literal("Global chat messages must be 1–500 characters."),true);return;}
        if(baseUrl().isBlank()){client.player.sendMessage(Text.literal("Global chat is not configured yet. Add your Worker URL to config/lsnplus.json."),true);return;}
        JsonObject body=new JsonObject();body.addProperty("playerUuid",client.player.getUuidAsString());body.addProperty("playerName",client.player.getName().getString());body.addProperty("body",clean);if(replyTo>0)body.addProperty("replyTo",replyTo);
        post(client,"/api/v1/chat",body,"Global message sent.",true);
    }

    private static void updateEnemy(MinecraftClient client,String action,String name){
        if(client.player==null)return;String clean=name==null?"":name.trim();
        if(!clean.matches("[A-Za-z0-9_]{1,16}")){client.player.sendMessage(Text.literal("Enter a valid Minecraft player name."),true);return;}
        if(baseUrl().isBlank()){client.player.sendMessage(Text.literal("Shared enemies are not configured. Add the Worker URL to config/lsnplus.json."),true);return;}
        JsonObject body=new JsonObject();body.addProperty("action",action);body.addProperty("playerName",clean);body.addProperty("playerUuid",client.player.getUuidAsString());
        post(client,"/api/v1/enemies",body,action.equals("add")?"Added "+clean+" to the global enemy list.":"Removed "+clean+" from the global enemy list.",false);
    }

    private static void pollChat(MinecraftClient client){
        if(client.player==null||baseUrl().isBlank()||!CHAT_POLLING.compareAndSet(false,true))return;
        HttpRequest req=HttpRequest.newBuilder(URI.create(baseUrl()+"/api/v1/chat?after="+lastMessageId+"&limit=30")).timeout(Duration.ofSeconds(8)).header("X-LSN-Client",clientId(client)).GET().build();
        HTTP.sendAsync(req,HttpResponse.BodyHandlers.ofString()).whenComplete((res,err)->{
            CHAT_POLLING.set(false);if(err!=null||res==null||res.statusCode()!=200)return;
            try{JsonArray arr=JsonParser.parseString(res.body()).getAsJsonObject().getAsJsonArray("messages");
                for(JsonElement el:arr){JsonObject item=el.getAsJsonObject();long id=item.get("id").getAsLong();String name=item.get("playerName").getAsString(),body=item.get("body").getAsString();int reply=item.has("replyTo")&&!item.get("replyTo").isJsonNull()?item.get("replyTo").getAsInt():0;if(id<=lastMessageId)continue;lastMessageId=Math.max(lastMessageId,id);String prefix=reply>0?"[LSN Global ↪ #"+reply+"] ":"[LSN Global] ";client.execute(()->{if(client.player!=null)client.player.sendMessage(Text.literal(prefix+name+": "+body),false);});}
                saveLastId();
            }catch(RuntimeException ignored){}
        });
    }

    private static void pollEnemies(MinecraftClient client){
        if(client.player==null||baseUrl().isBlank()||!ENEMY_POLLING.compareAndSet(false,true))return;
        HttpRequest req=HttpRequest.newBuilder(URI.create(baseUrl()+"/api/v1/enemies")).timeout(Duration.ofSeconds(8)).header("X-LSN-Client",clientId(client)).GET().build();
        HTTP.sendAsync(req,HttpResponse.BodyHandlers.ofString()).whenComplete((res,err)->{ENEMY_POLLING.set(false);if(err!=null||res==null||res.statusCode()!=200)return;try{JsonArray arr=JsonParser.parseString(res.body()).getAsJsonObject().getAsJsonArray("enemies");synchronized(ENEMIES){ENEMIES.clear();for(JsonElement v:arr)ENEMIES.add(v.getAsString());}}catch(RuntimeException ignored){}});
    }

    private static void post(MinecraftClient client,String path,JsonObject body,String success,boolean chat){
        HttpRequest req=HttpRequest.newBuilder(URI.create(baseUrl()+path)).timeout(Duration.ofSeconds(8)).header("Content-Type","application/json").header("X-LSN-Client",clientId(client)).POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body))).build();
        HTTP.sendAsync(req,HttpResponse.BodyHandlers.ofString()).whenComplete((res,err)->client.execute(()->{
            if(client.player==null)return;
            if(err==null&&res!=null&&res.statusCode()>=200&&res.statusCode()<300){client.player.sendMessage(Text.literal(success),true);if(!chat)pollEnemies(client);}
            else client.player.sendMessage(Text.literal("LSN+ online service unavailable."),true);
        }));
    }
    private static long loadLastId(){try{if(Files.exists(LAST_ID_FILE))return Long.parseLong(Files.readString(LAST_ID_FILE).trim());}catch(Exception ignored){}return 0;}
    private static void saveLastId(){try{Files.createDirectories(LAST_ID_FILE.getParent());Files.writeString(LAST_ID_FILE,Long.toString(lastMessageId));}catch(IOException ignored){}}
}
