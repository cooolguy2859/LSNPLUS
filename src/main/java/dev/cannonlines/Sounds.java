package dev.cannonlines;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** The sounds of the LSN+ screens and alerts, all taken from the game's own. */
public final class Sounds {
    private static final Set<String> PLAYED = new HashSet<>();

    private Sounds() {}

    public static boolean menuOn() { return Settings.bool("sound.menu", true); }
    public static void setMenuOn(boolean on) {
        Settings.set("sound.menu", on);
        if (on) switched(true);
    }
    public static boolean alertsOn() { return Settings.bool("sound.alerts", true); }
    public static void setAlertsOn(boolean on) { Settings.set("sound.alerts", on); }

    /** Whether this sound has been played since the game started; used by the tests. */
    public static boolean played(String name) { return PLAYED.contains(name); }

    public static void click() { menu("click", SoundEvents.UI_BUTTON_CLICK.value(), 1.15F, 0.25F); }
    public static void tab() { menu("tab", SoundEvents.BOOK_PAGE_TURN, 1.3F, 0.7F); }
    public static void switched(boolean on) {
        menu(on ? "on" : "off", SoundEvents.NOTE_BLOCK_PLING.value(), on ? 1.6F : 0.9F, 0.35F);
    }
    public static void open() { menu("open", SoundEvents.AMETHYST_BLOCK_CHIME, 1.2F, 0.9F); }
    public static void close() { menu("close", SoundEvents.AMETHYST_BLOCK_CHIME, 0.7F, 0.6F); }
    public static void bound() { menu("bound", SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F, 0.4F); }
    public static void clash() { menu("clash", SoundEvents.NOTE_BLOCK_BASS.value(), 0.8F, 0.6F); }

    static void alert() {
        if (alertsOn()) play("alert", SoundEvents.NOTE_BLOCK_BELL.value(), 1.4F, 0.8F);
    }

    private static void menu(String name, SoundEvent sound, float pitch, float volume) {
        if (menuOn()) play(name, sound, pitch, volume);
    }

    private static void play(String name, SoundEvent sound, float pitch, float volume) {
        PLAYED.add(name);
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }
}
