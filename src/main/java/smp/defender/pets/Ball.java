package smp.defender.pets;

import java.util.UUID;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.util.*;

/** One ball outside of the pockets. It is one entity all the way: flying, lying, in the mouth of a dog. So there is always exactly one. */
final class Ball {
    static final NamespacedKey KEY = Pets.key("ball"), COST = Pets.key("cost");
    /** Half of its size. The picture stands on its ground, the entity is its middle. */
    static final double R = 0.125;
    private static final float UP = 0.375f;
    /** The mouth of a grown wolf, seen from where the game puts what rides on it. Numbers of the 26.3 wolf. */
    static final float SADDLE_UP = 0.81875f, SADDLE_FRONT = -0.0625f, NECK_UP = 0.656f, NECK_FRONT = 0.4375f, MOUTH_UP = -0.151f, MOUTH_FRONT = 0.3625f;

    final ItemDisplay look;
    /** Who threw it. */
    final UUID by;
    /** Where it goes in one tick, or null when it lies still. */
    Vector speed;
    private Location at;
    private final Location start;
    /** The dog that has it in its mouth, or null. */
    Dog dog;
    /** The dog that runs after it, or null. */
    Dog wanted;
    /** From this tick on players can pick it up. */
    int free;
    private int age;
    /** Since when nobody touched it. */
    int touched = Bukkit.getCurrentTick();
    private float turned = Float.NaN, side, down;

    private Ball(ItemDisplay look, UUID by) { this.look = look; this.by = by; at = look.getLocation(); start = at.clone(); }
    static Ball of(Entity e) {
        if (!(e instanceof ItemDisplay d)) return null;
        String s = Pets.text(d, KEY);
        try { return s == null ? null : new Ball(d, UUID.fromString(s)); } catch (IllegalArgumentException x) { return null; }
    }
    /** @param free thrown in creative, so no item went away for it */
    static Ball put(Location at, UUID by, boolean free) {
        at = at.clone(); at.setYaw(0); at.setPitch(0);
        return new Ball(Pets.show(at, "ball", UP, 1, d -> { d.setTeleportDuration(2); Pets.text(d, KEY, by.toString()); Pets.text(d, COST, free ? "none" : "one"); }), by);
    }
    /** Is there no item behind it? Null for a ball of 1.0.2 or older: nobody wrote that down. */
    Boolean gift() { String s = Pets.text(look, COST); return s == null ? null : s.equals("none"); }

    Location at() { return look.getLocation(); }
    boolean there() { return look.isValid(); }
    boolean flies() { return speed != null; }

    enum Went { ON, LIES, LOST }

    /** One tick of flying. Only maths and one look for a block. */
    Went fly() {
        World w = at.getWorld();
        if (++age > 400) { speed = null; return Went.LIES; }
        Block b = at.getBlock();
        boolean wet = b.getType() == Material.WATER;
        if (b.getType() == Material.LAVA || at.getY() < w.getMinHeight() - 5) return Went.LOST;
        // On water it swims.
        if (wet) speed.multiply(0.8).add(new Vector(0, 0.05, 0)); else speed.multiply(0.985).add(new Vector(0, -0.045, 0));
        double way = speed.length();
        if (way > 1e-4) {
            Location to = at.clone().add(speed);
            if (!Pets.loaded(to)) return Went.LOST;
            RayTraceResult hit = w.rayTraceBlocks(at, speed.clone().normalize(), way + R, FluidCollisionMode.NEVER, true);
            if (hit != null && hit.getHitBlockFace() != null) {
                Vector n = hit.getHitBlockFace().getDirection();
                Vector p = hit.getHitPosition().add(n.clone().multiply(R + 0.002));
                at.set(p.getX(), p.getY(), p.getZ());
                double in = speed.dot(n);
                speed.subtract(n.clone().multiply(in * 1.55));
                speed.multiply(n.getY() > 0.5 ? 0.78 : 0.9);
                if (way > 0.12) w.playSound(at, Sound.ENTITY_SLIME_SQUISH_SMALL, SoundCategory.NEUTRAL, 0.35f, 1.7f);
                if (n.getY() > 0.5 && speed.length() < 0.07) { speed = null; Pets.move(look, at); return Went.LIES; }
            } else at = to;
        }
        if (wet && speed.length() < 0.06 && !at.clone().add(0, 0.3, 0).getBlock().isLiquid()) speed = null;
        Pets.move(look, at);
        return speed == null ? Went.LIES : Went.ON;
    }

    /** Into the mouth. The game itself then carries it along with the dog, so it can't fall behind. */
    boolean take(Dog d) {
        speed = null;
        wanted = null;
        float yaw = d.wolf.getBodyYaw();
        look.setTeleportDuration(3);
        look.setRotation(yaw, 0);
        if (!d.wolf.addPassenger(look)) return false;
        turned = yaw;
        touched = Bukkit.getCurrentTick();
        dog = d;
        d.ball = this;
        look.setInterpolationDuration(3);
        side = Float.NaN;
        held = null;
        turn();
        return true;
    }
    /** Turns it with the body, and moves it with the head when the dog looks somewhere else. */
    void turn() {
        float yaw = dog.wolf.getBodyYaw();
        if (Math.abs((yaw - turned) % 360) > 1.5) look.setRotation(turned = yaw, 0);
        if (dog.body != null) { Vector m = dog.body.mouth(); if (held == null || m.distanceSquared(held) > 0.0004) { held = m; side = Float.NaN; put(m); } return; }
        held = null;
        float s = (float) Math.IEEEremainder(dog.wolf.getYaw() - yaw, 360), d = dog.wolf.getPitch();
        if (Math.abs(s - side) < 3 && Math.abs(d - down) < 3) return;
        side = s; down = d;
        put(mouth(s, d));
    }
    private Vector held;
    private void put(Vector m) {
        look.setInterpolationDelay(0);
        Pets.place(look, (float) m.getX(), UP + (float) m.getY(), (float) m.getZ());
    }
    /** Where the mouth is, seen from the place on the back: x to the side, z to the front. The head turns around the neck. */
    static Vector mouth(float side, float down) {
        double a = Math.toRadians(side), p = Math.toRadians(down), out = MOUTH_FRONT * Math.cos(p) + MOUTH_UP * Math.sin(p), up = MOUTH_UP * Math.cos(p) - MOUTH_FRONT * Math.sin(p);
        return new Vector(-Math.sin(a) * out, NECK_UP - SADDLE_UP + up, NECK_FRONT - SADDLE_FRONT + Math.cos(a) * out);
    }
    /** Out of the mouth, rolling to somebody. Also when the dog is gone. */
    void drop(Vector to) {
        Location l = dog == null ? look.getLocation() : Pets.step(dog.wolf.getLocation(), dog.wolf.getBodyYaw(), 0.6, 0).add(0, 0.5, 0);
        // Never into a wall.
        if (dog != null && !l.getBlock().isPassable()) l = dog.wolf.getLocation().add(0, 0.3, 0);
        if (dog != null) dog.ball = null;
        dog = null;
        look.leaveVehicle();
        l.setYaw(0); l.setPitch(0);
        look.setTeleportDuration(2);
        look.setInterpolationDuration(0);
        Pets.place(look, 0, UP, 0);
        Pets.move(look, l);
        at = l;
        age = 0;
        touched = Bukkit.getCurrentTick();
        speed = to;
        turned = Float.NaN;
    }
    Location start() { return start; }
}
