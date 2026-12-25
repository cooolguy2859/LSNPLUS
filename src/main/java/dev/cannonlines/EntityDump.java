package dev.cannonlines;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;

/** Writes what the client sees around the player, for working out how a server builds its cannons. */
final class EntityDump {
    private EntityDump() {}

    /** How a display entity is turned, scaled and what it shows. */
    private static String model(Entity entity) {
        if (!(entity instanceof Display display) || display.renderState() == null) return "";
        String shown = display instanceof Display.ItemDisplay item ? " item " + item.itemRenderState() : "";
        return " transformation " + display.renderState().transformation().get(1.0F) + shown;
    }

    static String write(Minecraft client) {
        if (client.player == null || client.level == null) return "Join a world first.";
        List<String> lines = new ArrayList<>();
        for (Entity entity : client.level.getEntities(client.player, client.player.getBoundingBox().inflate(8.0))) {
            lines.add(String.format(Locale.ROOT, "%s at %.2f %.2f %.2f yaw %.1f pitch %.1f size %.2f x %.2f vehicle %s text \"%s\"",
                entity.getType().toShortString(), entity.getX() - client.player.getX(), entity.getY() - client.player.getY(),
                entity.getZ() - client.player.getZ(), entity.getYRot(), entity.getXRot(), entity.getBbWidth(), entity.getBbHeight(),
                entity.getVehicle() == null ? "none" : entity.getVehicle().getType().toShortString(),
                CannonFinder.text(entity).replace('\n', '|')) + model(entity));
        }
        Path file = FabricLoader.getInstance().getConfigDir().resolve("lsnplus-entities.txt");
        try {
            Files.write(file, lines);
        } catch (IOException e) {
            return "Could not write the scan: " + e.getMessage();
        }
        return "Saved " + lines.size() + " nearby entities to config/lsnplus-entities.txt";
    }
}
