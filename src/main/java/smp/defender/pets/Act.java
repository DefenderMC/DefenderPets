package smp.defender.pets;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/** Something that a dog does for a while. Called in every tick. */
abstract class Act {
    final DefenderPets plugin;
    final Dog dog;
    final Wolf wolf;
    int tick;
    private Location goal;
    private double least;
    private int stuck, asked;
    /** After so many ticks without coming nearer there is no way. */
    int patience = 80;

    Act(DefenderPets plugin, Dog dog) { this.plugin = plugin; this.dog = dog; wolf = dog.wolf; }
    void start() {}
    /** @return false when it is done */
    abstract boolean tick();
    /** Always called once, however it ended. */
    void end() { forget(); }
    /** Lets go of what it had reserved. The only thing that happens when its land unloads. */
    void forget() {}
    /** Only for the fun of it: anything else is more important and may begin at once. */
    boolean light() { return false; }
    /** How a dog with its own body looks while it does this. Null: like it stands, walks or sits anyway. */
    Pose pose(Pose.Kind k) { return null; }
    /** How many ticks it takes to get there. */
    int glide() { return 5; }
    /** The end of the name of its head: "", "_pant" or "_shut". */
    String face() { return ""; }
    /** Does being hit or shot stop it? */
    boolean scared() { return true; }

    enum Way { GOING, THERE, NO }
    /** Walks to a place. Asks the game for a new way only when needed, because that is the expensive part. */
    Way walk(Location to, double near, double speed) {
        Location now = wolf.getLocation();
        if (now.getWorld() != to.getWorld()) return Way.NO;
        double far = Math.hypot(now.getX() - to.getX(), now.getZ() - to.getZ());
        if (far <= near && Math.abs(now.getY() - to.getY()) < 1.6) { wolf.getPathfinder().stopPathfinding(); goal = null; return Way.THERE; }
        boolean moved = goal == null || goal.distanceSquared(to) > 1;
        if (moved) { least = far; stuck = 0; }
        if (far < least - 0.3) { least = far; stuck = 0; } else if (++stuck > patience) { goal = null; return Way.NO; }
        if (tick >= asked && (moved || !wolf.getPathfinder().hasPath())) { asked = tick + 8; goal = to.clone(); wolf.getPathfinder().moveTo(to, speed); }
        return Way.GOING;
    }

    /** Runs after the ball and brings it back. */
    static final class Fetch extends Act {
        private final Ball ball;
        private final Player to;
        Fetch(DefenderPets plugin, Dog dog, Ball ball, Player to) { super(plugin, dog); this.ball = ball; this.to = to; }
        @Override void start() { ball.wanted = dog; }
        @Override boolean tick() {
            if (!ball.there() || !to.isOnline() || to.getWorld() != wolf.getWorld()) return false;
            if (dog.ball != ball) {
                if (ball.dog != null || ball.wanted != dog || tick > 600) return false;
                Location b = ball.at();
                double near = dog.wolf.getLocation().add(0, 0.4, 0).distance(b);
                if (near < 1.25 && (!ball.flies() || near < 0.9 || ball.speed.length() < 0.3)) {
                    if (!ball.take(dog)) return false;
                    wolf.getWorld().playSound(b, Sound.ENTITY_FOX_BITE, SoundCategory.NEUTRAL, 0.5f, 1.2f);
                    return true;
                }
                Way w = walk(b, 0.7, 1.45);
                if (w == Way.THERE && ball.flies()) return true;
                if (w != Way.GOING) { Pets.bar(to, dog.name() + " can't get to the ball", Pets.PLAIN); return false; }
                return true;
            }
            Way w = walk(to.getLocation(), 1.9, 1.3);
            if (w == Way.THERE) { plugin.handOver(dog, to); return false; }
            // With no way back it goes on like every wolf, with the ball in its mouth, until it is near again.
            return w == Way.GOING;
        }
        @Override void forget() { if (ball.wanted == dog) ball.wanted = null; }
    }

    /** To the whistle. */
    static final class Come extends Act {
        private final Player to;
        Come(DefenderPets plugin, Dog dog, Player to) { super(plugin, dog); this.to = to; }
        @Override boolean tick() {
            if (!to.isOnline() || tick > 300) return false;
            Way w = walk(to.getLocation(), 2, 1.4);
            if (w == Way.NO) plugin.bring(dog, to);
            return w == Way.GOING;
        }
    }

    /** To the bowl, and eats until it is healthy or the bowl is empty. One piece heals as much as from the hand. */
    static final class Eat extends Act {
        private final Thing bowl;
        private int next = -1;
        Eat(DefenderPets plugin, Dog dog, Thing bowl) { super(plugin, dog); this.bowl = bowl; }
        @Override void start() { bowl.user = dog; plugin.stand(dog); }
        @Override boolean tick() {
            if (!bowl.there() || bowl.level() == 0 || wolf.getHealth() >= wolf.getMaxHealth()) return false;
            Location at = bowl.at();
            if (next < 0) {
                Way w = walk(at, 0.95, 1);
                if (w == Way.THERE) next = tick + 10;
                return w != Way.NO;
            }
            if (dog.far(at) > 2) return false;
            wolf.lookAt(at.getX(), at.getY(), at.getZ(), 30, 90);
            if (tick < next) return true;
            next = tick + 20;
            ItemStack one = bowl.bite();
            if (one == null) return false;
            plugin.feed(wolf, one);
            wolf.getWorld().spawnParticle(Particle.ITEM, at.clone().add(0, 0.2, 0), 8, 0.08, 0.05, 0.08, 0.04, one);
            wolf.getWorld().playSound(at, Sound.ENTITY_GENERIC_EAT, SoundCategory.NEUTRAL, 0.5f, 1.1f);
            return true;
        }
        @Override void forget() { if (bowl.user == dog) bowl.user = null; }
        @Override void end() { forget(); if (dog.there()) plugin.woke(dog); }
    }

    /** Back to where it sat before the night. */
    static final class Back extends Act {
        private final Location to;
        Back(DefenderPets plugin, Dog dog, Location to) { super(plugin, dog); this.to = to; }
        @Override boolean tick() { return tick < 600 && walk(to, 0.8, 1) == Way.GOING; }
        @Override void end() { if (dog.there()) wolf.setSitting(true); Pets.text(wolf, Dog.SAT, null); }
    }

    /** To the bed, and sleeps in it until the morning. */
    static final class Sleep extends Act {
        /** How high the ground of a lying wolf is over its feet: its legs then are inside the cushion and nobody sees them. */
        static final double LEGS = 0.4375, SMALL_LEGS = 0.1875, CUSHION = 0.15;
        private final Thing bed;
        private ItemDisplay holder;
        private Location place;
        private String way;
        /** By hand: also at day, and until somebody wakes it, wherever its owner is. */
        final boolean sent;
        /** It only goes on with a sleep from before. */
        boolean again;
        Sleep(DefenderPets plugin, Dog dog, Thing bed, boolean sent) { super(plugin, dog); this.bed = bed; this.sent = sent; if (sent) patience = 40; }

        static double low(String way, boolean baby) { return switch (way) { case "low" -> CUSHION - (baby ? SMALL_LEGS : LEGS) + 0.01; case "curl" -> CUSHION - (baby ? 0.06 : 0.2); default -> CUSHION; }; }
        boolean lies() { return holder != null; }
        /** It has another body now, and that lies at another height. */
        void again() { if (holder != null) way = ""; }
        Thing bed() { return bed; }

        @Override void start() {
            bed.user = dog;
            // One that is sent forgets where it sat, so that it comes when it is called.
            if (sent) { Pets.text(wolf, Dog.SAT, null); Pets.text(wolf, Dog.LEFT, null); wolf.setSitting(false); mark(); }
            // Going on: where it sat before is written down already.
            else if (again) wolf.setSitting(false); else plugin.stand(dog);
        }
        private void mark() { Location l = bed.at(); dog.bed((sent ? "sent " : "night ") + bed.look.getUniqueId() + " " + l.getX() + " " + l.getY() + " " + l.getZ()); }
        @Override boolean tick() {
            if (!bed.there()) return false;
            if (holder == null) {
                Location at = bed.at();
                // It slept here before the server stopped or its land went away.
                if (again && tick == 1 && dog.far(at) < 1.6) { lie(); return holder != null; }
                Way w = walk(bed.kind == Items.HOUSE ? Pets.step(at, at.getYaw(), 1.1, 0) : at, bed.kind == Items.HOUSE ? 0.8 : 1.1, 1);
                if (w == Way.THERE) { lie(); return holder != null; }
                if (w == Way.GOING && tick < 900) return true;
                if (!sent) return false;
                // Only the last steps don't work, like the step of a door: then it is put in.
                if (dog.far(at) <= 6) { Pets.move(wolf, at); lie(); return holder != null; }
                Player p = dog.boss();
                if (p != null) Pets.bar(p, dog.name() + " cannot get there. Is a door or a fence closed?", Pets.BAD);
                return false;
            }
            if (!holder.isValid() || !holder.equals(wolf.getVehicle())) return false;
            if (!way.equals(plugin.set.sleep())) lie();
            if (tick % 2 == 0 && !way.equals("sit")) { Location l = Pets.step(place, place.getYaw(), 3, 0); wolf.lookAt(l.getX(), place.getY() + wolf.getEyeHeight() - 3 * (way.equals("low") ? 0.7 : 0.62), l.getZ(), 20, 90); }
            // Wherever its owner is: nobody who sleeps runs after them.
            return sent || tick % 20 != 0 || Pets.night(wolf.getWorld());
        }
        private void lie() {
            way = plugin.set.sleep();
            wolf.getPathfinder().stopPathfinding();
            if (dog.ball != null) dog.ball.drop(new Vector(0, 0.05, 0));
            place = bed.at();
            // In a house it lies a little further back, or its nose looks out through the wall.
            Location at = bed.kind == Items.HOUSE ? Pets.step(place, place.getYaw(), -0.05, 0) : place.clone();
            at.add(0, dog.body != null ? CUSHION : low(way, !wolf.isAdult()), 0);
            if (holder == null) {
                holder = Holder.put(at, "bed");
                wolf.setRotation(place.getYaw(), 0);
                if (!holder.addPassenger(wolf)) { holder.remove(); holder = null; return; }
            } else Pets.move(holder, at);
            wolf.setSitting(!way.equals("low"));
            wolf.setRotation(place.getYaw(), 0);
            wolf.setBodyYaw(place.getYaw());
            mark();
            plugin.eyes.shut(wolf, true);
            wolf.getWorld().playSound(at, Sound.ENTITY_WOLF_PANT, SoundCategory.NEUTRAL, 0.35f, 0.7f);
        }
        @Override void forget() { if (bed.user == dog) bed.user = null; if (holder != null) plugin.eyes.shut(wolf, false); }
        @Override void end() {
            forget();
            dog.bedtime = Bukkit.getCurrentTick() + 1200;
            // The server stops: it sits at its bed, so that it can't run away, and sleeps on after the start. One that was told to sit somewhere goes back there, like always.
            boolean on = plugin.closing() && bed.there() && dog.there() && (sent || holder != null && Pets.text(wolf, Dog.SAT) == null);
            if (!on) dog.bed(null);
            if (holder != null) { Holder.free(holder, wolf, place); holder = null; if (dog.there()) wolf.setSitting(false); }
            if (on) wolf.setSitting(true); else if (dog.there()) plugin.woke(dog);
        }
    }

    /** Spin, jump, give paw. */
    static final class Show extends Act {
        private final Trick trick;
        private final Player to;
        private final boolean knows;
        final boolean sat;
        private float yaw;
        Show(DefenderPets plugin, Dog dog, Trick trick, Player to, boolean knows) { super(plugin, dog); this.trick = trick; this.to = to; this.knows = knows; sat = wolf.isSitting(); }
        @Override void start() { wolf.setSitting(trick == Trick.PAW); yaw = wolf.getBodyYaw(); }
        @Override boolean tick() {
            // One that still learns stops halfway.
            if (tick > (knows ? trick.ticks : trick.ticks / 2)) return false;
            if (trick != Trick.SPIN && to.isOnline() && to.getWorld() == wolf.getWorld()) { Location l = to.getEyeLocation(); wolf.lookAt(l.getX(), l.getY(), l.getZ(), 30, 40); }
            switch (trick) {
                // It runs in a very small circle, because then the whole body turns and not only the head.
                case SPIN -> { yaw += 22.5f; wolf.setRotation(yaw, 0); double a = Math.toRadians(yaw); if (wolf.isOnGround()) wolf.setVelocity(new Vector(-Math.sin(a) * 0.12, wolf.getVelocity().getY(), Math.cos(a) * 0.12)); }
                case JUMP -> { if (tick % 16 == 2 && wolf.isOnGround()) { wolf.setVelocity(new Vector(0, 0.44, 0)); wolf.getWorld().playSound(wolf.getLocation(), Sound.ENTITY_FOX_SNIFF, SoundCategory.NEUTRAL, 0.5f, 1.3f); } }
                case ROLL -> { }
                case PAW -> { if (tick == 6) wolf.setInterested(true); if (tick == 14 && knows) plugin.hearts(wolf, 3); }
            }
            return true;
        }
        @Override void end() { if (dog.there()) { wolf.setInterested(false); wolf.setSitting(sat); } }
    }
}
