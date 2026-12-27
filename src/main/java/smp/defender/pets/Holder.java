package smp.defender.pets;

import org.bukkit.*;
import org.bukkit.entity.*;

/**
 * An empty thing that holds a dog in a bed, on the train or in the lift. The game saves the dog together with it, that's why it has to be saved too:
 * whoever rides on something that is not saved is gone when the land unloads. When one loads, the dog is put down and it goes away.
 */
final class Holder {
    static final NamespacedKey KEY = Pets.key("holder");
    private Holder() {}
    /** @param what "bed" or "ride" */
    static ItemDisplay put(Location at, String what) { return Pets.show(at, null, 0, 0, d -> Pets.text(d, KEY, what)); }
    static boolean is(Entity e) { return e instanceof ItemDisplay && Pets.has(e, KEY); }
    /** Puts the dog down at a place where it can stand. */
    static void free(ItemDisplay holder, Wolf wolf, Location at) {
        if (holder.equals(wolf.getVehicle())) wolf.leaveVehicle();
        holder.remove();
        if (!wolf.isValid() || wolf.isDead()) return;
        Location l = at.clone().add(0, 0.05, 0);
        // Not into a block that somebody put there in the meantime.
        for (int i = 0; i < 3 && !l.getBlock().isPassable(); i++) l.setY(Math.floor(l.getY()) + 1.02);
        wolf.setFallDistance(0);
        Pets.move(wolf, l);
    }
}
