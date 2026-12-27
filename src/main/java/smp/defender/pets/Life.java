package smp.defender.pets;

import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.util.Vector;

/**
 * What a dog with its own body does because it is a dog. Everything here is only for the look: nothing is taken, given, hurt or dug, and whatever is
 * more important (bed, bowl, ball, whistle, train, a fight) begins at once. Wolves without such a body go on like always.
 */
final class Life {
    static final List<String> ALL = List.of("greet", "zoomies", "beg", "follow", "roll", "dig", "bark", "play");
    /** After so long without its owner a dog is happy to see them. */
    static final int AWAY = 1200;
    private final DefenderPets plugin;
    private final Random dice = new Random();
    Life(DefenderPets plugin) { this.plugin = plugin; }

    /** How an owner moves, looked at in every tenth tick. */
    static final class Walk { Location last; Vector way = new Vector(0, 0, 1); double speed; int still; }
    private final Map<UUID, Walk> walks = new HashMap<>();
    void left(Player p) { walks.remove(p.getUniqueId()); }
    Walk walk(Player p) { return walks.computeIfAbsent(p.getUniqueId(), x -> new Walk()); }

    private static int now() { return Bukkit.getCurrentTick(); }
    private boolean off() { return plugin.set.ideas().equals("off"); }
    /** Can it have fun right now? */
    private static boolean ready(Dog d, Player p) {
        return d.body != null && d.idle() && now() >= d.quiet && d.ball == null && Pets.text(d.wolf, Dog.LEFT) == null && p != null && !p.isDead() && p.getGameMode() != GameMode.SPECTATOR && p.getWorld() == d.wolf.getWorld()
            && !p.isInsideVehicle() && d.wolf.isOnGround() && Ride.of(p) == null;
    }
    static boolean meat(Player p) { return food(p.getInventory().getItemInMainHand()) || food(p.getInventory().getItemInOffHand()) || p.isHandRaised() && p.getActiveItem().hasData(DataComponentTypes.FOOD); }
    private static boolean food(ItemStack i) { return i != null && !i.isEmpty() && Items.of(i) == null && Tag.ITEMS_WOLF_FOOD.isTagged(i.getType()); }
    private static boolean holdsBall(Player p) { return Items.of(p.getInventory().getItemInMainHand()) == Items.BALL; }

    /** In every tenth tick: what depends on the owner. */
    void owners() {
        if (off() || plugin.dogs().isEmpty()) return;
        Map<UUID, List<Dog>> own = new HashMap<>();
        for (Dog d : plugin.dogs()) if (d.body != null && d.owner() != null) own.computeIfAbsent(d.owner(), x -> new ArrayList<>()).add(d);
        for (Map.Entry<UUID, List<Dog>> e : own.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null) continue;
            Walk w = walk(p);
            Location l = p.getLocation();
            double far = w.last == null || w.last.getWorld() != l.getWorld() ? 0 : Math.hypot(l.getX() - w.last.getX(), l.getZ() - w.last.getZ());
            // Farther than that in half a second is a teleport or a pair of wings.
            boolean moves = far > 0.5 && far < 5;
            if (moves) w.way = new Vector(l.getX() - w.last.getX(), 0, l.getZ() - w.last.getZ()).normalize();
            w.speed = moves ? far / 10 : 0;
            w.still = moves ? 0 : w.still + 1;
            w.last = l;
            boolean meat = meat(p), ball = !meat && holdsBall(p);
            int begs = 0, side = 0;
            for (Dog d : e.getValue()) {
                double away = d.far(l);
                if (d.act instanceof Beg) begs++;
                if (d.act instanceof Heel h) h.place = side++;
                if (away > 16 || !ready(d, p)) continue;
                boolean free = d.act == null || d.act instanceof Heel;
                if (meat && free && begs < 3 && now() >= d.beg && away < 7) { d.start(new Beg(plugin, d, p)); begs++; }
                else if (ball && free && !d.wolf.isSitting() && now() >= d.beg && away < 8 && w.still > 1) d.start(new Play(plugin, d, p));
                else if (d.act == null && moves && !d.wolf.isSitting() && now() >= d.heel && away > 3.5 && away < 14 && p.isOnGround()) { Heel h = new Heel(plugin, d, p, w); h.place = side++; d.start(h); }
            }
        }
    }

    /** Once in two seconds for each dog. */
    void think(Dog d) {
        if (d.body == null || off()) return;
        Player p = d.boss();
        if (d.free == 0) d.free = now() + pause();
        if (p == null || p.getWorld() != d.wolf.getWorld()) return;
        double far = d.far(p.getLocation());
        int since = now() - d.seen;
        if (far < 16 && Math.abs(p.getLocation().getY() - d.wolf.getLocation().getY()) < 5) {
            if (since > AWAY && !ready(d, p) && since < AWAY + 400) return;
            d.seen = now();
            if (since > AWAY && ready(d, p)) { d.start(new Greet(plugin, d, p)); return; }
        }
        if (!ready(d, p) || !(d.act == null || d.act instanceof Heel h && h.still())) return;
        if (now() >= d.bark && d.wolf.isAdult()) { Monster m = monster(d); if (m != null) { d.bark = now() + 300 + dice.nextInt(300); d.start(new Bark(plugin, d, m)); return; } }
        if (plugin.set.ideas().equals("never") || now() < d.free || far > 16 || d.wolf.isSitting() || Pets.night(d.wolf.getWorld())) return;
        d.free = now() + pause();
        Act a = switch (dice.nextInt(6)) { case 0, 1 -> Zoom.make(plugin, d); case 2, 3 -> d.wolf.isAdult() ? Dig.make(plugin, d) : new Roll(plugin, d); case 4 -> new Roll(plugin, d); default -> new Play(plugin, d, p); };
        if (a == null) a = new Play(plugin, d, p);
        d.start(a);
    }
    private int pause() { return plugin.set.ideas().equals("often") ? 200 + dice.nextInt(400) : 2400 + dice.nextInt(3600); }
    /** The nearest monster that it can see too. So this is no radar for caves. */
    private static Monster monster(Dog d) {
        Monster best = null;
        double least = 12;
        for (Entity e : d.wolf.getNearbyEntities(12, 6, 12)) if (e instanceof Monster m && !m.isDead() && m.customName() == null) { double f = d.far(m.getLocation()); if (f < least && d.wolf.hasLineOfSight(m)) { least = f; best = m; } }
        return best;
    }

    /** /pets do: at once, to look at it. @return what to say */
    String now(Dog d, Player p, String what) {
        if (!ALL.contains(what)) return "/pets do <" + String.join("|", ALL) + ">: your nearest dog. The others come by themselves: it lies down when it sits for half a minute";
        if (d.body == null) return "This dog is still a wolf. Brush it until it is a husky, a labrador or a dachshund";
        if (!d.wolf.isAdult() && (what.equals("dig") || what.equals("bark"))) return "A puppy doesn't dig or bark at monsters yet";
        if (!ready(d, p)) return d.name() + " is busy, or one of you is on a train or in the air";
        if (d.wolf.isSitting() && List.of("zoomies", "follow", "play", "dig").contains(what)) return d.name() + " sits. Right-click it first";
        Act a = switch (what) {
            case "greet" -> new Greet(plugin, d, p);
            case "zoomies" -> Zoom.make(plugin, d);
            case "beg" -> new Beg(plugin, d, p);
            case "follow" -> new Heel(plugin, d, p, walk(p));
            case "roll" -> new Roll(plugin, d);
            case "dig" -> Dig.make(plugin, d);
            case "bark" -> new Bark(plugin, d, null);
            default -> new Play(plugin, d, p);
        };
        if (a == null) return what.equals("dig") ? "It digs only in grass, dirt, sand or snow" : "It needs a flat place, 11 blocks wide, without water, lava or an edge";
        d.start(a);
        return switch (what) { case "beg" -> "Hold meat in your hand. Without it, it stops soon"; case "follow" -> "Walk around, then stand still"; default -> d.name() + ": " + what; };
    }

    // ---- where it is safe

    private static final Set<String> BAD = Set.of("FIRE", "SOUL_FIRE", "MAGMA_BLOCK", "CACTUS", "CAMPFIRE", "SOUL_CAMPFIRE", "SWEET_BERRY_BUSH", "WITHER_ROSE", "POWDER_SNOW", "COBWEB", "POINTED_DRIPSTONE", "TRIPWIRE", "FARMLAND", "LAVA", "WATER", "BUBBLE_COLUMN", "END_PORTAL", "NETHER_PORTAL", "TURTLE_EGG", "SCULK_SENSOR", "LAVA_CAULDRON");
    private static boolean bad(Block b) { if (b.isLiquid()) return true; if (b.isEmpty()) return false; String n = b.getType().name(); return BAD.contains(n) || n.endsWith("PRESSURE_PLATE") || n.endsWith("RAIL"); }
    /** 1: one can walk here, 0: a wall, -1: water, lava, fire, rails or an edge. */
    static int ground(World w, int x, int y, int z) {
        if (!w.isChunkLoaded(x >> 4, z >> 4)) return -1;
        Block feet = w.getBlockAt(x, y, z);
        if (bad(feet)) return -1;
        if (!feet.isPassable()) return 0;
        Block below = w.getBlockAt(x, y - 1, z);
        if (bad(below)) return -1;
        if (below.isPassable()) { below = w.getBlockAt(x, y - 2, z); if (bad(below) || below.isPassable()) return -1; return 1; }
        Block head = w.getBlockAt(x, y + 1, z);
        return bad(head) ? -1 : head.isPassable() ? 1 : 0;
    }

    /** What all of it has in common: it ends as soon as something else happens. */
    private abstract static class Fun extends Act {
        Fun(DefenderPets plugin, Dog dog) { super(plugin, dog); }
        @Override boolean light() { return true; }
        @Override final boolean tick() { return dog.body != null && wolf.getTarget() == null && !wolf.isLeashed() && !wolf.isInsideVehicle() && !wolf.isInWater() && fun(); }
        abstract boolean fun();
        /** Turns to somebody, not all at once. */
        void face(Location to) {
            Location l = wolf.getLocation();
            double x = to.getX() - l.getX(), z = to.getZ() - l.getZ();
            if (x * x + z * z < 0.01) return;
            float is = wolf.getBodyYaw(), by = (float) Math.clamp(Math.IEEEremainder(Math.toDegrees(Math.atan2(-x, z)) - is, 360), -18, 18);
            if (Math.abs(by) < 3) return;
            wolf.setRotation(is + by, 0);
            wolf.setBodyYaw(is + by);
        }
        void sound(Sound s, float loud, float high) { wolf.getWorld().playSound(wolf.getLocation(), s, SoundCategory.NEUTRAL, loud, wolf.isAdult() ? high : high * 1.35f); }
        boolean gone(Player p) { return !p.isOnline() || p.isDead() || p.getWorld() != wolf.getWorld(); }
        /** Sitting stays sitting. */
        Pose base(Pose.Kind k) { return wolf.isSitting() ? k.sit : Pose.STAND; }
    }

    /** You come home: it runs to you, stands up on its hind legs and wags its tail. One that sat goes back to its place. */
    static final class Greet extends Fun {
        private final Player to;
        private int there = -1;
        Greet(DefenderPets plugin, Dog dog, Player to) { super(plugin, dog); this.to = to; }
        @Override boolean light() { return false; }
        @Override void start() { plugin.stand(dog); sound(Sound.ENTITY_WOLF_AMBIENT, 0.6f, 1.25f); }
        @Override boolean fun() {
            if (gone(to) || dog.far(to.getLocation()) > 24) return false;
            if (there < 0) {
                Way w = walk(to.getLocation(), 1.5, 1.45);
                if (w == Way.THERE) { there = tick; sound(Sound.ENTITY_WOLF_PANT, 0.7f, 1.2f); plugin.hearts(wolf, 3); }
                return w != Way.NO && tick < 240;
            }
            face(to.getLocation());
            if (tick - there == 24) sound(Sound.ENTITY_WOLF_WHINE, 0.35f, 1.4f);
            return tick - there < 56;
        }
        @Override Pose pose(Pose.Kind k) {
            if (there < 0) return null;
            int t = (tick - there) / 7;
            float s = t % 2 == 0 ? 1 : -1;
            // Up, down for a moment, and up once more.
            return t == 4 ? Pose.STAND.tail(40, 30 * s) : t >= 7 ? Pose.STAND.tail(35, -26) : k.hop.rock(4 * s, 0).legs(14 * s, -14 * s, 0, 0).tail(40, 32 * s);
        }
        @Override int glide() { return 6; }
        @Override String face() { return "_pant"; }
        @Override void end() { if (dog.body != null) { dog.body.wag(100); dog.body.pant(60); } if (dog.there()) plugin.woke(dog); }
    }

    /** Runs in circles as if it was mad. Only where 11 x 11 blocks are safe, and it looks again before every corner. */
    static final class Zoom extends Fun {
        static final int ROOM = 5, CORNERS = 8;
        private final Location middle;
        private int corner, since, trip = -99;
        private final int laps;
        private Zoom(DefenderPets plugin, Dog dog, Location middle) { super(plugin, dog); this.middle = middle; laps = CORNERS * 2 + 3; }
        static Zoom make(DefenderPets plugin, Dog dog) {
            Location l = dog.wolf.getLocation();
            World w = l.getWorld();
            int x = l.getBlockX(), y = (int) Math.floor(l.getY() + 0.1), z = l.getBlockZ();
            for (int i = -ROOM; i <= ROOM; i++) for (int k = -ROOM; k <= ROOM; k++) if (ground(w, x + i, y, z + k) < 0) return null;
            Zoom a = new Zoom(plugin, dog, new Location(w, x + 0.5, y, z + 0.5));
            int free = 0;
            for (int i = 0; i < CORNERS; i++) if (a.free(i)) free++;
            return free >= 6 ? a : null;
        }
        private Location corner(int i) { double a = i * Math.PI * 2 / CORNERS; return middle.clone().add(Math.cos(a) * 3.1, 0, Math.sin(a) * 3.1); }
        private boolean free(int i) { Location c = corner(i); return ground(c.getWorld(), c.getBlockX(), c.getBlockY(), c.getBlockZ()) > 0; }
        @Override void start() { sound(Sound.ENTITY_WOLF_AMBIENT, 0.6f, 1.35f); go(); }
        private void go() {
            for (int i = 0; i < CORNERS && !free(corner); i++) corner++;
            since = tick;
            wolf.getPathfinder().moveTo(corner(corner), wolf.isAdult() ? 1.75 : 1.4);
        }
        @Override boolean fun() {
            if (tick > 260 || dog.far(middle) > ROOM + 1 || corner >= laps) return false;
            // A puppy falls over its own paws, gets up and runs on.
            if (tick - trip < 14) { since = tick; return true; }
            if (tick - trip == 14) go();
            if (dog.far(corner(corner)) < 1.2 || tick - since > 24) { corner++; if (!free(corner)) corner++; if (!free(corner)) return false; if (!wolf.isAdult() && corner % 5 == 3) { trip = since = tick; wolf.getPathfinder().stopPathfinding(); sound(Sound.ENTITY_WOLF_WHINE, 0.25f, 1.3f); } else go(); }
            return true;
        }
        @Override Pose pose(Pose.Kind k) { int t = tick - trip; return t >= 14 ? null : t < 9 ? k.lie.lean(corner % 2 == 0 ? 38 : -38) : k.lie; }
        @Override int glide() { return 4; }
        @Override void end() { if (dog.there()) wolf.getPathfinder().stopPathfinding(); if (dog.body != null) dog.body.pant(160); }
    }

    /** You eat or hold meat: it sits in front of you, tilts its head and looks up. */
    static final class Beg extends Fun {
        private final Player to;
        private boolean sits;
        private int none;
        Beg(DefenderPets plugin, Dog dog, Player to) { super(plugin, dog); this.to = to; }
        @Override boolean fun() {
            if (gone(to) || tick > 600) return false;
            double far = dog.far(to.getLocation());
            if (tick % 10 == 0) none = meat(to) ? 0 : none + 10;
            if (none > 30 || far > 8) return false;
            if (!sits || far > 4 && !wolf.isSitting()) {
                sits = false;
                Location l = to.getLocation(), front = Pets.step(l, l.getYaw(), 1.7, 0);
                if (wolf.isSitting() || walk(ground(l.getWorld(), front.getBlockX(), front.getBlockY(), front.getBlockZ()) > 0 ? front : l, far < 2.2 ? 1.9 : 1, 1.1) != Way.GOING) { sits = true; wolf.getPathfinder().stopPathfinding(); }
                return true;
            }
            face(to.getLocation());
            if (tick % 110 == 60) sound(Sound.ENTITY_WOLF_WHINE, 0.3f, 1.3f);
            return true;
        }
        @Override Pose pose(Pose.Kind k) { return !sits ? null : (tick / 45) % 2 == 0 ? k.beg.tail(k.sit.tail(), 22) : k.sit.head(-18, 0, -14).tail(k.sit.tail(), -22); }
        @Override int glide() { return 9; }
        @Override void end() { dog.beg = now() + (tick > 500 ? 900 : 200); }
    }

    /** Beside you, as fast as you. When you stand still for a while it sits down, later it lies down. */
    static final class Heel extends Fun {
        private final Player to;
        private final Walk walk;
        /** Which of the dogs that walk along: left, right, left behind, right behind. */
        int place;
        private boolean waits;
        private int stood;
        Heel(DefenderPets plugin, Dog dog, Player to, Walk walk) { super(plugin, dog); this.to = to; this.walk = walk; patience = 60; }
        boolean still() { return waits && stood > 40; }
        @Override boolean fun() {
            if (gone(to) || wolf.isSitting() || to.isInsideVehicle()) return false;
            Location l = to.getLocation();
            double far = dog.far(l);
            // Then the wolf of the game does it better: it jumps to you.
            if (far > 15) return false;
            if (waits) {
                stood++;
                if (far < 4.5 && walk.still > 0 || far < 3) return true;
                waits = false; stood = 0;
            }
            if (walk.still >= 2 && far < 3.5) { waits = true; stood = 0; wolf.getPathfinder().stopPathfinding(); return true; }
            Vector w = walk.way;
            double side = place % 2 == 0 ? 1.4 : -1.4, back = 0.3 + place / 2 * 1.4;
            Location spot = l.clone().add(-w.getZ() * side - w.getX() * back + w.getX() * walk.speed * 6, 0, w.getX() * side - w.getZ() * back + w.getZ() * walk.speed * 6);
            if (ground(l.getWorld(), spot.getBlockX(), spot.getBlockY(), spot.getBlockZ()) <= 0) spot = l;
            if (walk(spot, spot == l ? 1.8 : 0.7, Math.clamp(walk.speed / 0.21 + (far - 1.5) * 0.12, 0.7, 1.5)) != Way.NO) return true;
            dog.heel = now() + 200;
            return false;
        }
        @Override Pose pose(Pose.Kind k) { return !waits || stood < 100 ? null : stood < 900 ? k.sit.tail(k.sit.tail(), stood / 40 % 4 == 0 ? 16 : 0) : k.lie.head(0, stood / 100 % 3 * 22 - 22, 0); }
        @Override int glide() { return 9; }
        @Override String face() { return waits && stood / 60 % 5 == 0 ? "_pant" : waits && stood % 90 < 3 ? "_shut" : ""; }
    }

    /** On its back, with the legs in the air. */
    static final class Roll extends Fun {
        Roll(DefenderPets plugin, Dog dog) { super(plugin, dog); }
        @Override void start() { wolf.getPathfinder().stopPathfinding(); }
        @Override boolean fun() { if (tick == 24) { sound(Sound.ENTITY_WOLF_PANT, 0.6f, 1.25f); plugin.hearts(wolf, 2); } return tick < 104; }
        @Override Pose pose(Pose.Kind k) {
            int t = tick / 8;
            float s = t % 2 == 0 ? 14 : -14;
            // A puppy can't keep still on its back.
            if (k.small && t > 1 && t < 11) return k.back.lean(s * 1.9f).legs(2 * s, -2 * s, -2 * s, 2 * s).head(0, 1.6f * s, 0).tail(k.back.tail(), 3 * s);
            return t == 0 || t == 12 ? k.lie : t == 1 || t == 11 ? k.flank : k.back.legs(s, -s, -s, s).head(0, s, 0).tail(k.back.tail(), 2 * s);
        }
        @Override int glide() { return 8; }
        @Override String face() { return tick < 16 || tick > 88 ? "" : "_pant"; }
    }

    /** Scratches the ground so that the dirt flies. There is no hole, and it finds nothing. */
    static final class Dig extends Fun {
        private Dig(DefenderPets plugin, Dog dog) { super(plugin, dog); }
        static Dig make(DefenderPets plugin, Dog dog) { return soft(below(dog)) ? new Dig(plugin, dog) : null; }
        /** By name: what is in the lists of the game changes with its versions (26.3 has no grass in "dirt"). */
        private static final Set<String> SOFT = Set.of("GRASS_BLOCK", "DIRT", "COARSE_DIRT", "ROOTED_DIRT", "PODZOL", "MYCELIUM", "MUD", "MOSS_BLOCK", "PALE_MOSS_BLOCK", "SAND", "RED_SAND", "GRAVEL", "SNOW_BLOCK");
        private static Block below(Dog d) { return Pets.step(d.wolf.getLocation(), d.wolf.getBodyYaw(), 0.5, 0).add(0, -0.3, 0).getBlock(); }
        private static boolean soft(Block b) { return SOFT.contains(b.getType().name()); }
        @Override void start() { wolf.getPathfinder().stopPathfinding(); }
        @Override boolean fun() {
            if (tick % 4 != 0) return true;
            Block b = below(dog);
            if (!soft(b)) return false;
            // To the back, between its legs.
            Location at = Pets.step(wolf.getLocation(), wolf.getBodyYaw(), 0.35, 0).add(0, 0.12, 0);
            double a = Math.toRadians(wolf.getBodyYaw());
            for (int i = 0; i < 3; i++) at.getWorld().spawnParticle(Particle.BLOCK, at, 0, Math.sin(a) + (Math.random() - 0.5) * 0.6, 0.9, -Math.cos(a) + (Math.random() - 0.5) * 0.6, 1.6, b.getBlockData());
            sound(Sound.BLOCK_GRAVEL_HIT, 0.35f, 1.3f);
            return tick < 72;
        }
        @Override Pose pose(Pose.Kind k) { float s = tick / 4 % 2 == 0 ? 26 : -26; return tick > 64 ? Pose.STAND.tail(35, 20) : k.dig.legs(s, -s, 0, 0).head(tick / 16 % 2 == 0 ? 0 : 8, 0, 0).tail(45, s); }
        @Override int glide() { return 4; }
    }

    /** Barks at a monster that it can see. It doesn't go there. */
    static final class Bark extends Fun {
        private final Monster at;
        Bark(DefenderPets plugin, Dog dog, Monster at) { super(plugin, dog); this.at = at; }
        private boolean loud() { int t = tick % 24; return tick < 60 && (t >= 6 && t < 9 || t >= 13 && t < 16); }
        @Override void start() { wolf.getPathfinder().stopPathfinding(); }
        @Override boolean fun() {
            if (at != null) { if (!at.isValid() || at.isDead()) return false; face(at.getLocation()); }
            if (tick < 60 && (tick % 24 == 6 || tick % 24 == 13)) sound(Sound.ENTITY_WOLF_AMBIENT, 0.9f, 0.95f);
            if (tick == 2) sound(Sound.ENTITY_WOLF_GROWL, 0.4f, 1);
            return tick < 70;
        }
        @Override Pose pose(Pose.Kind k) { Pose p = base(k); return loud() ? p.rock(-5, 0.6f).head(-16, 0, 0).tail(p.tail() + 14, 0) : p.head(4, 0, 0).tail(p.tail() + 14, 0); }
        @Override int glide() { return 2; }
        @Override String face() { return loud() ? "_pant" : ""; }
    }

    /** Front down, tail up: throw the ball! */
    static final class Play extends Fun {
        private final Player to;
        Play(DefenderPets plugin, Dog dog, Player to) { super(plugin, dog); this.to = to; }
        @Override void start() { wolf.getPathfinder().stopPathfinding(); }
        @Override boolean fun() {
            if (gone(to) || dog.far(to.getLocation()) > 12) return false;
            face(to.getLocation());
            if (tick == 8 || tick == 60) sound(Sound.ENTITY_WOLF_AMBIENT, 0.6f, 1.3f);
            return tick < (holdsBall(to) ? 120 : 60);
        }
        @Override Pose pose(Pose.Kind k) { float s = tick / 5 % 2 == 0 ? 28 : -28; return k.small && tick / 10 % 6 == 5 ? k.lie.lean(30) : tick / 10 % 5 == 4 ? Pose.STAND.rock(-6, 1).tail(40, s) : k.bow.tail(k.bow.tail(), s); }
        @Override int glide() { return 5; }
        @Override String face() { return "_pant"; }
        @Override void end() { dog.beg = now() + 200; if (dog.body != null) dog.body.wag(40); }
    }
}
