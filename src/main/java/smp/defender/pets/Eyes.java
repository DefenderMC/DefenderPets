package smp.defender.pets;

import org.bukkit.entity.*;

/** What only the players see. Without PacketEvents nothing happens: dogs then sleep with open eyes, and all of them look like wolves. */
interface Eyes {
    default void shut(Wolf w, boolean shut) {}
    /** Can a wolf be shown with nothing on it? */
    default boolean hides() { return false; }
    /** Its new body is seen instead. */
    default void hide(Wolf w, boolean on) {}
    /** Clicks on this box are clicks on the wolf. Null: the box is gone. */
    default void box(Interaction box, Wolf w) {}
    /** Has this player no texture pack? */
    default void pack(Player p, boolean has) {}
    default boolean bare(Player p) { return false; }
    default void left(Player p) {}
    default void stop() {}
    default int shown() { return 0; }
}
