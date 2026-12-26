package dev.cannonlines;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** The sounds of the LSN+ screens and alerts, all taken from the game's own. */
public final class Sounds {
    private static final Set<String> PLAYED = new HashSet<>();

    /** The phone buzz for an eye of ender or a vex; assets/lsnplus/sounds.json names the file. */
    private static final SoundEvent BUZZ =
        SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("lsnplus", "alert.buzz"));

    /** The pump shotgun for raid TNT. */
    private static final SoundEvent PUMP =
        SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("lsnplus", "alert.pump"));

    /** The role reveal sting for a cannon. */
    private static final SoundEvent REVEAL =
        SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("lsnplus", "alert.reveal"));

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

    public static boolean hoverOn() { return Settings.bool("sound.hover", true); }
    public static void setHoverOn(boolean on) { Settings.set("sound.hover", on); }
    public static boolean enemyOnlineOn() { return Settings.bool("sound.enemy", true); }
    public static void setEnemyOnlineOn(boolean on) { Settings.set("sound.enemy", on); }

    /** 25, 50, 75 or 100 percent. */
    public static int volume() { return (int) Settings.number("sound.volume", 100); }
    public static void nextVolume() {
        Settings.set("sound.volume", volume() >= 100 ? 25 : volume() + 25);
        bound();
    }

    static void hover() {
        if (hoverOn()) menu("hover", SoundEvents.NOTE_BLOCK_HAT.value(), 1.8F, 0.15F);
    }
    public static void add() { menu("add", SoundEvents.EXPERIENCE_ORB_PICKUP, 1.5F, 0.4F); }
    public static void remove() { menu("remove", SoundEvents.ITEM_PICKUP, 0.6F, 0.7F); }
    public static void error() { menu("error", SoundEvents.NOTE_BLOCK_BASS.value(), 0.7F, 0.7F); }
    static void grab() { menu("grab", SoundEvents.ITEM_PICKUP, 1.4F, 0.5F); }
    static void drop() { menu("drop", SoundEvents.NOTE_BLOCK_HAT.value(), 0.7F, 0.7F); }
    static void step() { menu("step", SoundEvents.NOTE_BLOCK_HAT.value(), 1.4F, 0.4F); }
    static void ping() { menu("ping", SoundEvents.NOTE_BLOCK_CHIME.value(), 1.5F, 0.8F); }
    static void mark(boolean on) { menu(on ? "mark" : "unmark", SoundEvents.ARROW_HIT_PLAYER, on ? 1.2F : 0.6F, 0.5F); }

    /** Each kind of alert has its own sound, so it can be told apart without looking. */
    public static void alert(String kind) {
        if (!alertsOn()) return;
        if (kind.startsWith("Raid TNT")) {
            PLAYED.add("pump");
            play("alert", PUMP, 1.0F, 1.0F);
        }
        else if (kind.startsWith("Eye") || kind.startsWith("Vex")) {
            PLAYED.add("buzz");
            play("alert", BUZZ, 1.0F, 1.0F);
        }
        else {
            PLAYED.add("reveal");
            play("alert", REVEAL, 1.0F, 1.0F);
        }
    }

    static void enemyOnline() {
        if (enemyOnlineOn()) play("enemy", SoundEvents.NOTE_BLOCK_DIDGERIDOO.value(), 1.2F, 1.0F);
    }

    private static void menu(String name, SoundEvent sound, float pitch, float volume) {
        if (menuOn()) play(name, sound, pitch, volume);
    }

    private static void play(String name, SoundEvent sound, float pitch, float volume) {
        PLAYED.add(name);
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume * volume() / 100.0F));
    }
}
