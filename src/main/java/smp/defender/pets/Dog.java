package smp.defender.pets;

import com.destroystokyo.paper.entity.ai.*;
import java.util.*;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.*;
import org.bukkit.entity.*;

/** One tame wolf whose land is loaded. It thinks for itself only once in two seconds, and does nothing else until it has an act. */
final class Dog {
    static final NamespacedKey FUR = Pets.key("fur"), TRICKS = Pets.key("tricks"), PICK = Pets.key("trick"), SAT = Pets.key("sat"), LEFT = Pets.key("left"), BED = Pets.key("asleep");
    final Wolf wolf;
    /** What it does right now, or null when it is a normal wolf. */
    Act act;
    /** What it has in its mouth, or null. */
    Ball ball;
    /** In these ticks it can go to bed, or be petted, again. */
    int bedtime, petted;
    /** The body of a real dog on top of the wolf, or null. When it may be tried again, and how often it went wrong. */
    Body body;
    int again, wrong;
    private boolean goal;
    /**
     * Where it sleeps: "sent" (by its owner, until they wake it) or "night" (by itself, until the morning), the id of the bed and its place. Written on the wolf too, so that it
     * sleeps on when its land or the server comes back. Null when it is awake.
     */
    String bed;
    /** How often its bed was not found, and until when it does nothing of its own because somebody just clicked it. */
    int missed, quiet;
    /** When its owner was last near, when it has the next idea of its own, and when it may bark, beg or walk beside its owner again. */
    int seen = -99999, free, bark, beg, heel;
    /** How often it was petted in a row. */
    int cuddles;

    Dog(Wolf wolf) { this.wolf = wolf; bed = Pets.text(wolf, BED); }
    void bed(String s) { if (Objects.equals(s, bed)) return; bed = s; missed = 0; Pets.text(wolf, BED, s); }
    /** Did its owner put it to bed? */
    boolean sent() { return bed != null && bed.startsWith("sent "); }

    UUID owner() { return wolf.getOwnerUniqueId(); }
    Player boss() { UUID o = owner(); return o == null ? null : Bukkit.getPlayer(o); }
    boolean of(Player p) { return p.getUniqueId().equals(owner()); }
    String name() { return wolf.customName() == null ? "Your dog" : PlainTextComponentSerializer.plainText().serialize(wolf.customName()); }
    /** The name on a house, or null. */
    String sign() { return wolf.customName() == null ? null : name(); }
    boolean there() { return wolf.isValid() && !wolf.isDead(); }
    /** Does it stand around, with nothing better to do? */
    boolean idle() { return (act == null || act.light()) && bed == null && there() && wolf.getTarget() == null && !wolf.isInsideVehicle() && !wolf.isLeashed(); }
    double far(Location l) { Location a = wolf.getLocation(); return a.getWorld() == l.getWorld() ? a.distance(l) : 1e9; }

    /** Tricks it knows and how many treats it got: spin=3,jump=1 */
    Map<Trick, Integer> tricks() {
        Map<Trick, Integer> m = new EnumMap<>(Trick.class);
        String s = Pets.text(wolf, TRICKS);
        if (s != null) for (String p : s.split(",")) for (Trick t : Trick.values()) if (p.startsWith(t.id() + "=")) try { m.put(t, Integer.parseInt(p.substring(t.id().length() + 1))); } catch (NumberFormatException ignored) { }
        return m;
    }
    void learn(Trick t) { Map<Trick, Integer> m = tricks(); m.merge(t, 1, Integer::sum); Pets.text(wolf, TRICKS, String.join(",", m.entrySet().stream().map(e -> e.getKey().id() + "=" + e.getValue()).toList())); }
    Trick pick() { String s = Pets.text(wolf, PICK); for (Trick t : Trick.values()) if (t.name().equals(s)) return t; return Trick.SPIN; }
    void pick(Trick t) { Pets.text(wolf, PICK, t.name()); }

    void start(Act a) {
        // Whoever wakes up may want to walk back first. This is more important.
        while (act != null) stop();
        if (!goal) { Bukkit.getMobGoals().addGoal(wolf, 3, new Busy()); goal = true; }
        act = a;
        a.start();
    }
    void stop() { Act a = act; act = null; if (a != null) a.end(); }

    /** While it has an act, the wolf of the game doesn't walk or look around by itself. It still swims, runs from fire and so on. */
    private final class Busy implements Goal<Wolf> {
        @Override public boolean shouldActivate() { return act != null; }
        @Override public GoalKey<Wolf> getKey() { return GoalKey.of(Wolf.class, Pets.key("busy")); }
        @Override public EnumSet<GoalType> getTypes() { return EnumSet.of(GoalType.MOVE, GoalType.LOOK); }
    }
}
