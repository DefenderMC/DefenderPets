package smp.defender.pets;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

/**
 * A dog that comes along on the train or in the lift. Neither of those plugins knows about it: it only looks at their things in the world, which are marked.
 * The dog sits on a holder that goes to its place right after the car or the cabin moved, in the same tick and with the same glide, so in the game they move as one.
 */
final class Ride extends Act {
    static final NamespacedKey TRAIN = new NamespacedKey("stalinradio", "train_part"), LIFT = new NamespacedKey("defenderlift", "part");
    /** The seats of the train: to the side, up from the rails, from the front of the car. The same as Train.seats() and Shape in DefenderTrain 1.2.1. */
    private static final double LONG = 20, SEAT_UP = 1.144 + 0.58;
    private static final double[] SIDES = {-1.05, 1.05, -1.95, 1.95}, NOSE = {13.4, 15.0, 16.6, 18.2}, MIDDLE = {2.0, 3.6, 5.2, 6.8, 13.2, 14.8, 16.4, 18.0};
    /** The four corners of the cabin of the lift. */
    private static final double[][] CORNERS = {{0.95, 0.95}, {-0.95, 0.95}, {0.95, -0.95}, {-0.95, -0.95}};

    /** The car or the cabin that somebody is on. seat is their own place, or null in the lift and for a driver. */
    record On(ItemDisplay base, boolean lift, double[] seat) {}
    /** x is to the side, z to the front of the car (or simply south in the lift). */
    record Place(double x, double z) {}

    private final Player boss;
    private On on;
    private Place place;
    private ItemDisplay holder;
    private Location last;
    private float yaw = Float.NaN;
    private int still;
    /** The owner left the server. The dog stays until everything stands, then waits there. */
    boolean alone;

    Ride(DefenderPets plugin, Dog dog, Player boss, On on, Place place) { super(plugin, dog); this.boss = boss; this.on = on; this.place = place; }
    @Override boolean scared() { return false; }
    ItemDisplay holder() { return holder; }

    // ---- what is there

    private static String model(ItemDisplay d) {
        ItemStack i = d.getItemStack();
        NamespacedKey k = i == null || !i.hasItemMeta() || !i.getItemMeta().hasItemModel() ? null : i.getItemMeta().getItemModel();
        return k == null ? "" : k.getKey();
    }
    /** What this player rides on, or null. */
    static On of(Player p) {
        if (p.getGameMode() == GameMode.SPECTATOR || p.isDead()) return null;
        Entity v = p.getVehicle();
        if (v instanceof ItemDisplay seat && Pets.has(seat, TRAIN)) {
            Location at = seat.getLocation();
            for (Entity e : seat.getNearbyEntities(13, 6, 13)) if (e instanceof ItemDisplay car && Pets.has(car, TRAIN)) {
                String m = model(car);
                if (!m.startsWith("train_nose_") && !m.startsWith("train_mid_")) continue;
                double[] l = local(car, at);
                for (double z : m.startsWith("train_mid_") ? MIDDLE : NOSE) for (double x : SIDES) if (Math.abs(l[0] - x) < 0.25 && Math.abs(l[1] - z) < 0.25) return new On(car, false, new double[]{x, z});
                // The driver.
                if (m.startsWith("train_nose_") && Math.abs(l[0]) < 0.25 && Math.abs(l[1] - 8.1) < 0.25) return new On(car, false, new double[]{0, 8.1});
            }
            return null;
        }
        // Whoever is held in the lift sits on a part of it.
        if (v != null && !Pets.has(v, LIFT)) return null;
        for (Entity e : p.getNearbyEntities(1.6, 3.5, 1.6)) if (e instanceof ItemDisplay d && Pets.has(d, LIFT) && model(d).contains("_cabin_") && in(d, p.getLocation())) return new On(d, true, null);
        return null;
    }
    private static boolean in(ItemDisplay cabin, Location l) { Location c = cabin.getLocation(); double up = l.getY() - c.getY(); return Math.abs(l.getX() - c.getX()) <= 1.5 && Math.abs(l.getZ() - c.getZ()) <= 1.5 && up > -0.7 && up < 2.8; }

    private static Vector front(ItemDisplay car) { Vector3f f = car.getTransformation().getLeftRotation().transform(new Vector3f(0, 0, 1)); return new Vector(f.x, f.y, f.z); }
    /** The same sums as Pose.at in the train. */
    static Location seat(ItemDisplay car, double x, double z) {
        Vector f = front(car);
        double flat = Math.hypot(f.getX(), f.getZ()), a = f.getX() / flat, b = f.getZ() / flat, way = LONG / 2 - z, along = way * flat - SEAT_UP * f.getY(), up = way * f.getY() + SEAT_UP * flat;
        Location l = car.getLocation().add(a * along - b * x, up, b * along + a * x);
        l.setYaw((float) Math.toDegrees(Math.atan2(-f.getX(), f.getZ()))); l.setPitch(0);
        return l;
    }
    /** To the side and from the front. Good enough on every ramp of the train. */
    private static double[] local(ItemDisplay car, Location l) {
        Vector f = front(car);
        double flat = Math.hypot(f.getX(), f.getZ()), a = f.getX() / flat, b = f.getZ() / flat, dx = l.getX() - car.getLocation().getX(), dz = l.getZ() - car.getLocation().getZ();
        return new double[]{dz * a - dx * b, LONG / 2 - (dx * a + dz * b + SEAT_UP * f.getY()) / flat};
    }

    private static Location where(On on, Place p) {
        if (!on.lift) return seat(on.base, p.x, p.z);
        Location l = on.base.getLocation().add(p.x, 0.02, p.z);
        // It looks to the middle.
        l.setYaw((float) Math.toDegrees(Math.atan2(p.x, -p.z))); l.setPitch(0);
        return l;
    }
    private static boolean free(On on, Place p, Dog me, Collection<Dog> dogs) {
        Location l = where(on, p);
        for (Dog d : dogs) if (d != me && d.act instanceof Ride r && r.on.base.equals(on.base) && r.place.equals(p)) return false;
        for (Player q : l.getWorld().getPlayers()) if (q.getGameMode() != GameMode.SPECTATOR && (on.lift || q.isInsideVehicle())) {
            Location o = on.lift ? q.getLocation() : q.getVehicle().getLocation();
            if (Math.hypot(o.getX() - l.getX(), o.getZ() - l.getZ()) < (on.lift ? 0.45 : 0.4) && Math.abs(o.getY() - l.getY()) < 2) return false;
        }
        return true;
    }
    /** The nearest free place: in the train the seat beside the owner first, in the lift the corner that is the furthest away. */
    static Place find(On on, Player p, Dog me, Collection<Dog> dogs) {
        List<Place> all = new ArrayList<>();
        if (on.lift) { for (double[] c : CORNERS) all.add(new Place(c[0], c[1])); all.sort(Comparator.comparingDouble(c -> -where(on, c).distanceSquared(p.getLocation()))); }
        else {
            for (double z : model(on.base).startsWith("train_mid_") ? MIDDLE : NOSE) for (double x : SIDES) if (x != on.seat[0] || z != on.seat[1]) all.add(new Place(x, z));
            // The other side of the aisle counts as further away than it is.
            all.sort(Comparator.comparingDouble(c -> Math.hypot(c.x - on.seat[0], c.z - on.seat[1]) + (c.x * on.seat[0] < 0 ? 0.5 : 0)));
        }
        for (Place c : all) if (free(on, c, me, dogs)) return c;
        return null;
    }

    // ---- riding

    @Override void start() {
        last = where(on, place);
        holder = Holder.put(last, "ride");
        holder.setTeleportDuration(on.base.getTeleportDuration());
        if (!holder.addPassenger(wolf)) { holder.remove(); holder = null; return; }
        wolf.setSitting(true);
        face(last.getYaw());
    }
    private void face(float y) { if (Float.isNaN(yaw) || Math.abs((y - yaw) % 360) > 1) { yaw = y; wolf.setRotation(y, 0); } }

    @Override boolean tick() {
        if (holder == null || !holder.isValid() || !holder.equals(wolf.getVehicle()) || !on.base.isValid()) return false;
        if (alone) return still < 20;
        if (tick % 10 != 0) return true;
        On now = boss.isOnline() && boss.getWorld() == wolf.getWorld() ? of(boss) : null;
        if (now == null || !now.base.equals(on.base)) return false;
        on = now;
        if (!free(on, place, dog, plugin.dogs())) { Place p = find(on, boss, dog, plugin.dogs()); if (p == null) return false; place = p; }
        return true;
    }
    /** After everything else in this tick has moved. */
    void follow() {
        if (holder == null || !holder.isValid() || !on.base.isValid()) return;
        Location to = where(on, place);
        if (to.distanceSquared(last) < 1e-8 && Math.abs(to.getYaw() - last.getYaw()) < 0.01) { still++; return; }
        still = 0;
        last = to;
        if (!Pets.loaded(to)) return;
        int glide = on.base.getTeleportDuration();
        if (holder.getTeleportDuration() != glide) holder.setTeleportDuration(glide);
        Pets.move(holder, to);
        face(to.getYaw());
    }
    /** Not on the track, where the next train comes, but beside it, where one can stand. */
    private Location aside() {
        if (on.lift || !on.base.isValid()) return last;
        for (double side : new double[]{3.5, -3.5, 4.5, -4.5, 5.5, -5.5}) for (int up : new int[]{1, 0, 2, -1, -2, -3}) {
            Location l = Pets.step(last, last.getYaw(), 0, side - place.x);
            l.setY(Math.floor(last.getY() - SEAT_UP + 0.5) + up);
            if (Pets.loaded(l) && l.getBlock().isPassable() && !l.getBlock().isLiquid() && l.clone().add(0, 1, 0).getBlock().isPassable() && l.clone().add(0, -1, 0).getBlock().isSolid()) return l;
        }
        return last;
    }
    @Override void end() {
        if (holder == null) return;
        boolean with = !alone && boss.isOnline() && boss.getWorld() == wolf.getWorld() && !boss.isDead();
        Holder.free(holder, wolf, with ? boss.getLocation() : aside());
        holder = null;
        if (!dog.there()) return;
        wolf.setSitting(!with);
        // It waits there, and comes as soon as the owner is back.
        if (!with) Pets.text(wolf, Dog.LEFT, "1");
    }
}
