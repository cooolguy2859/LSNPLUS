package dev.cannonlines;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;

/** Saved enemy usernames, checked against the server's player list. */
final class EnemyList {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("cannonlines-enemies.txt");
    static final Set<String> NAMES = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

    static {
        try {
            if (Files.exists(FILE)) {
                for (String line : Files.readAllLines(FILE)) {
                    if (!line.isBlank()) NAMES.add(line.trim());
                }
            }
        } catch (IOException e) {
            System.err.println("[CannonLines] Could not load enemy list: " + e.getMessage());
        }
    }

    private EnemyList() {}

    static boolean add(String name) {
        boolean added = NAMES.add(name);
        if (added) save();
        return added;
    }

    static boolean remove(String name) {
        boolean removed = NAMES.remove(name);
        if (removed) save();
        return removed;
    }

    /** The list everyone shares, plus names saved on this computer before it was shared. */
    static Set<String> all() {
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        names.addAll(net.lifesteal.lsnplus.client.LSNPlusClient.sharedEnemies());
        names.addAll(NAMES);
        return names;
    }

    static boolean contains(String name) {
        return all().contains(name);
    }

    private static void save() {
        try {
            Files.createDirectories(FILE.getParent());
            Files.write(FILE, NAMES);
        } catch (IOException e) {
            System.err.println("[CannonLines] Could not save enemy list: " + e.getMessage());
        }
    }

    /**
     * Lower-case names in the player list. Some servers build the list from placeholder profiles
     * with names like "[U] Name" as display text, so the words of that text count too.
     */
    static Set<String> online(Minecraft client) {
        Set<String> online = new HashSet<>();
        if (client.getConnection() == null) return online;
        for (PlayerInfo player : client.getConnection().getOnlinePlayers()) {
            addName(online, player.getProfile().name());
            if (player.getTabListDisplayName() == null) continue;
            for (String word : player.getTabListDisplayName().getString().split("[^A-Za-z0-9_.]+")) addName(online, word);
        }
        return online;
    }

    private static void addName(Set<String> names, String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        names.add(lower);
        if (lower.startsWith(".")) names.add(lower.substring(1));
    }

    /** Saved names, online ones first. */
    static List<String> sorted(Set<String> online) {
        List<String> names = new ArrayList<>(all());
        names.sort((a, b) -> Boolean.compare(online.contains(b.toLowerCase(Locale.ROOT)), online.contains(a.toLowerCase(Locale.ROOT))));
        return names;
    }
}
