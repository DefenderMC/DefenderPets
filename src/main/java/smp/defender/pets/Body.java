package smp.defender.pets;

import java.util.*;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.entity.*;
import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.inventory.*;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.*;

/**
 * The body of a real dog: seven pictures that ride on the wolf, so the game of every player carries them along and they can't fall behind.
 * The wolf below goes on like always and is only shown with nothing on it. The parts are never saved, so nothing can stay in the world:
 * whenever one of them is missing, all of them go and the wolf is seen again.
 */
final class Body {
    static final NamespacedKey KEY = Pets.key("part");
    /** How near a player has to be for everything, for a head that looks around, and for walking legs. */
    static final double CLOSE = 12, NEAR = 24, FAR = 56;
    private static final int HIDE = 2;

    final Pose.Kind kind;
    /** A puppy. When it grows up it gets another body, which starts as big as this one. */
    final boolean small;
    final ItemDisplay[] parts = new ItemDisplay[Pose.PARTS];
    private final DefenderPets plugin;
    private final Dog dog;
    private final Wolf wolf;
    private final Matrix4f[] told = new Matrix4f[Pose.PARTS];
    private final int[] glide = new int[Pose.PARTS];
    private Pose now, last;
    private Color collar, armour;
    private String face = "";
    private float turned = Float.NaN;
    private int age, turnedAt = -9, headAt = -9;
    private Location was;
    private double speed, near = 0;
    /** Walking: which foot is in front, when the next step is, and how far the legs go. */
    private int foot = 1, step;
    private float a, b, rock, nod, look, down, wag;
    private boolean walks;
    /** Until when it wags its tail, or its tongue is out, and when it blinks. */
    private int wags, pants, blink, ran, side = 1;
    private boolean dead;
    /** As big as its puppy was. */
    static float young(Pose.Kind k) { return k == Pose.Kind.DACHS ? 0.68f : 0.55f; }
    /** How big it is: less than 1 in the two seconds in which it grows up. */
    private float grown = 1;
    /** As it is drawn: this times the size from config.yml, the only place that says how big dogs are. */
    private float size;
    private boolean grew;
    /** The box to click, and the name if it has one. The game never draws the name of a wolf that carries something, and it carries its own body. */
    private Interaction box;
    private TextDisplay sign;
    private Component name;
    /** How high it is right now, and where its nose and its tail are, in blocks from its feet. */
    private float top, front, behind, signAt = Float.NaN;
    private boolean open, hidden;
    private int aimed = -99;
    static final int NAP = 2400;
    /** How long it sits already, and when it lies down. */
    private int sat, tired = 500 + (int) (java.lang.Math.random() * 700);

    private Body(DefenderPets plugin, Dog dog, Pose.Kind kind) { this.plugin = plugin; this.dog = dog; wolf = dog.wolf; this.kind = kind; small = kind.small; was = wolf.getLocation(); blink = 60 + (int) (java.lang.Math.random() * 60); size = plugin.set.size(); }

    /** @return null when the game doesn't want it. Then nothing is left of it either. */
    static Body put(DefenderPets plugin, Dog dog, Pose.Kind kind, Body before) {
        Body b = new Body(plugin, dog, kind);
        if (before != null) { b.age = HIDE; if (before.small && !b.small) b.size *= b.grown = young(kind); }
        Location at = dog.wolf.getLocation();
        at.setPitch(0); at.setYaw(b.turned = dog.wolf.getBodyYaw());
        b.now = b.pose();
        Matrix4f[] all = b.now.parts(kind, b.size);
        b.measure(all);
        try {
            for (int i = 0; i < Pose.PARTS; i++) {
                int n = i;
                ItemDisplay d = b.parts[i] = at.getWorld().spawn(at, ItemDisplay.class, x -> {
                    x.setPersistent(false);
                    Pets.text(x, KEY, kind.id);
                    x.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                    x.setItemStack(b.picture(n));
                    x.setTeleportDuration(3);
                    // The game doesn't draw it when this box is behind the player.
                    x.setDisplayWidth(3); x.setDisplayHeight(2.5f);
                    x.setTransformation(b.shape(all[n]));
                });
                b.told[i] = all[i];
                if (!b.on(d)) { b.away(); return null; }
            }
            b.box = at.getWorld().spawn(at, Interaction.class, x -> { x.setPersistent(false); Pets.text(x, KEY, "box"); x.setInteractionWidth(0); x.setInteractionHeight(0); x.setResponsive(true); });
            if (!b.on(b.box)) { b.away(); return null; }
            plugin.eyes.box(b.box, dog.wolf);
            if (!b.name()) { b.away(); return null; }
        } catch (RuntimeException e) { b.away(); throw e; }
        return b;
    }
    /** Onto the wolf. Players without the texture pack never see any of it. */
    private boolean on(Entity e) { for (Player p : wolf.getWorld().getPlayers()) if (plugin.eyes.bare(p)) p.hideEntity(plugin, e); return wolf.addPassenger(e); }
    /** Everything that rides on the wolf because of this body. */
    List<Entity> all() { List<Entity> l = new ArrayList<>(); for (ItemDisplay d : parts) if (d != null) l.add(d); if (box != null) l.add(box); if (sign != null) l.add(sign); return l; }

    // ---- the name

    /** Only dogs with a name have one more thing on them. @return false when the game doesn't want it */
    private boolean name() {
        Component now = wolf.customName();
        // Its house says it already.
        boolean hide = now != null && dog.act instanceof Act.Sleep s && s.lies() && s.bed().kind == Items.HOUSE && wolf.getUniqueId().equals(s.bed().dog());
        if (now == null) { if (sign != null) { sign.remove(); sign = null; } name = null; return true; }
        if (sign == null) {
            Location at = wolf.getLocation();
            at.setPitch(0); at.setYaw(0);
            sign = at.getWorld().spawn(at, TextDisplay.class, x -> {
                x.setPersistent(false);
                Pets.text(x, KEY, "name");
                x.setBillboard(Display.Billboard.CENTER);
                x.setLineWidth(1000);
                x.setViewRange(hide ? 0 : 0.6f);
                x.setTeleportDuration(3);
                x.text(now);
            });
            name = now; hidden = hide; signAt = Float.NaN;
            lift();
            return on(sign);
        }
        if (!now.equals(name)) sign.text(name = now);
        if (hide != hidden) sign.setViewRange((hidden = hide) ? 0 : 0.6f);
        return true;
    }
    /** Over the head, however it lies or sits. It stays over the middle of the dog, so it doesn't have to be turned with it. */
    private void lift() {
        if (sign == null) return;
        float y = top + 0.14f;
        // Over the roof when another dog's name is on the house.
        if (dog.act instanceof Act.Sleep s && s.lies() && s.bed().kind == Items.HOUSE) y = java.lang.Math.max(y, 1.65f);
        if (java.lang.Math.abs(y - signAt) < 0.07f) return;
        boolean first = Float.isNaN(signAt);
        signAt = y;
        if (!first) { sign.setInterpolationDuration(5); sign.setInterpolationDelay(0); }
        Pets.place(sign, 0, y - saddle(), 0);
    }
    /** Where the game puts a rider on a wolf (0.4375 on a puppy). Both numbers are from 26.3. */
    private float saddle() { return small ? 0.4375f : Ball.SADDLE_UP; }
    /** How far the dog goes up, to the front and to the back in this pose. */
    private void measure(Matrix4f[] all) {
        top = front = 0.1f; behind = -0.1f;
        float h = kind.high / 2, e = kind.ears(), n = kind.nose();
        for (float[] p : new float[][]{{Pose.HEAD, 0, e, 1}, {Pose.HEAD, 3.5f, 3, 3}, {Pose.HEAD, -3.5f, 3, 3}, {Pose.HEAD, 0, 1.5f, n}, {Pose.BODY, 3, h, kind.shoulder}, {Pose.BODY, -3, h, kind.shoulder}, {Pose.BODY, 3, h, kind.hip}, {Pose.BODY, -3, h, kind.hip}, {Pose.BODY, 0, -h, kind.hip - 2}, {Pose.LEGS, 0, -kind.leg, 0}, {Pose.LEGS + 2, 0, -kind.leg, 0}, {Pose.TAIL, 0, 0, -4}}) {
            Vector3f v = all[(int) p[0]].transformPosition(new Vector3f(p[1], p[2], p[3])).div(16);
            // A tail that goes up is no reason to lift the name.
            if (p[0] != Pose.TAIL) top = java.lang.Math.max(top, v.y);
            front = java.lang.Math.max(front, v.z); behind = java.lang.Math.min(behind, v.z);
        }
    }

    // ---- the box

    /** How far away this player looks at the body, or 1e9. The body is a box that is turned like the dog. */
    double reach(Player p, double more) {
        Location eye = p.getEyeLocation(), l = wolf.getLocation();
        Vector d = eye.getDirection();
        double a = java.lang.Math.toRadians(turned), s = -java.lang.Math.sin(a), c = java.lang.Math.cos(a), x = eye.getX() - l.getX(), z = eye.getZ() - l.getZ();
        double[] from = {x * c - z * s, eye.getY() - l.getY(), x * s + z * c}, way = {d.getX() * c - d.getZ() * s, d.getY(), d.getX() * s + d.getZ() * c}, least = {-0.28 - more, -more, behind - more}, most = {0.28 + more, top + more, front + more};
        double in = 0, out = 1e9;
        for (int i = 0; i < 3; i++) {
            if (java.lang.Math.abs(way[i]) < 1e-9) { if (from[i] < least[i] || from[i] > most[i]) return 1e9; continue; }
            double one = (least[i] - from[i]) / way[i], two = (most[i] - from[i]) / way[i];
            in = java.lang.Math.max(in, java.lang.Math.min(one, two)); out = java.lang.Math.min(out, java.lang.Math.max(one, two));
        }
        return in <= out ? in : 1e9;
    }
    /**
     * The box is only there while somebody near looks at the body (or almost), and never in a fight, on the train or in a house: one that is always there would be in front of the
     * blocks beside the dog. The small box of the wolf itself is always there.
     */
    private void aim() {
        boolean may = near < 14 && wolf.getTarget() == null && !(dog.act instanceof Ride) && !(dog.act instanceof Act.Sleep s && s.lies() && s.bed().kind == Items.HOUSE);
        if (!may) { open(false); return; }
        Location l = wolf.getLocation();
        for (Player p : l.getWorld().getPlayers()) if (p.getGameMode() != GameMode.SPECTATOR && p.getLocation().distanceSquared(l) < 49 && reach(p, 0.25) < 6.5) { aimed = age; break; }
        open(age - aimed < 10);
    }
    private void open(boolean yes) {
        if (open == yes) return;
        open = yes;
        // It goes down from the place where the rider sits. Below zero is fine for the game.
        box.setInteractionWidth(yes ? 2 * java.lang.Math.max(front, -behind) + 0.4f : 0);
        box.setInteractionHeight(yes ? -saddle() : 0);
    }

    private ItemStack picture(int part) {
        if (part == Pose.HEAD) return Pets.picture(kind.model(part) + face);
        if (part != Pose.BODY) return Pets.picture(kind.model(part));
        collar = wolf.getCollarColor().getColor();
        armour = armour();
        ItemStack i = Pets.picture(kind.model(part) + (armour == null ? "" : "_armor"));
        i.editMeta(m -> { var c = m.getCustomModelDataComponent(); c.setColors(armour == null ? List.of(collar) : List.of(collar, armour)); m.setCustomModelDataComponent(c); });
        return i;
    }
    /** The colour of its wolf armour, or null when it wears none. */
    private Color armour() {
        if (small) return null;
        ItemStack i = wolf.getEquipment() == null ? null : wolf.getEquipment().getItem(EquipmentSlot.BODY);
        if (i == null || i.getType() != Material.WOLF_ARMOR) return null;
        var c = i.getData(DataComponentTypes.DYED_COLOR);
        return c == null ? PLATES : c.color();
    }
    static final Color PLATES = Color.fromRGB(186, 150, 142);
    /** From the feet of the dog to the place where the game puts what rides on it. */
    private Transformation shape(Matrix4f m) {
        return new Transformation(seat(m.getTranslation(new Vector3f())), m.getNormalizedRotation(new Quaternionf()), m.getScale(new Vector3f()), new Quaternionf());
    }
    private Vector3f seat(Vector3f p) { return p.div(16).sub(0, saddle(), small ? 0 : Ball.SADDLE_FRONT); }
    /** Where the ball goes, seen from the same place. */
    Vector mouth() { Vector3f p = seat(now.parts(kind, size)[Pose.HEAD].transformPosition(new Vector3f(0, 1.4f, 9.4f))); return new Vector(p.x, p.y, p.z); }

    /** Is all of it still there? */
    boolean whole() { for (ItemDisplay d : parts) if (d == null || !on0(d)) return false; return on0(box) && (sign == null || on0(sign)); }
    private boolean on0(Entity d) { return d != null && d.isValid() && wolf.equals(d.getVehicle()); }
    boolean owns(Entity e) { return all().contains(e); }
    /** Takes it out of the world. The wolf is seen again first. */
    void away() { plugin.eyes.hide(wolf, false); parts(); }
    /** Only the parts: another body is there already. */
    void parts() { extras(); for (ItemDisplay d : parts) if (d != null && d.isValid()) d.remove(); }
    /** Its land goes away with all of it. */
    void forget() { if (box != null) plugin.eyes.box(box, null); }
    private void extras() { if (box != null) { plugin.eyes.box(box, null); box.remove(); box = null; } if (sign != null) { sign.remove(); sign = null; } }
    /** It falls over. The game takes the wolf away a second later. */
    void die() { dead = true; extras(); send(kind.flank, 7); face("_shut"); }

    void wag(int ticks) { wags = java.lang.Math.max(wags, age + ticks); }
    void pant(int ticks) { pants = java.lang.Math.max(pants, age + ticks); }

    /** How it is right now, without anything that moves. */
    private Pose pose() {
        // In a bed on its side every second night. In a house there is no room for the legs.
        if (dog.act instanceof Act.Sleep s && s.lies()) return s.bed().kind == Items.BED && (wolf.getEntityId() + wolf.getWorld().getFullTime() / 24000) % 2 == 0 ? kind.flank : kind.sleep;
        if (wolf.isInsideVehicle()) return kind.sit;
        // One that sits for a while lies down, and later it takes a nap.
        return !wolf.isSitting() ? Pose.STAND : sat < tired ? kind.sit : sat < tired + NAP ? kind.lie : kind.sleep;
    }

    void tick() {
        age++;
        if (dead) return;
        if (grown < 1 && age % 4 == 0) grown = java.lang.Math.min(1, grown + 0.05f);
        if (size != grown * plugin.set.size()) { size = grown * plugin.set.size(); grew = true; }
        // First the new one, then the old one goes: a moment with both is better than one with none.
        if (age == HIDE) plugin.eyes.hide(wolf, true);
        if (age % 20 == 1) {
            near = 1e9;
            Location l = wolf.getLocation();
            for (Player p : l.getWorld().getPlayers()) near = java.lang.Math.min(near, p.getLocation().distance(l));
            Color c = wolf.getCollarColor().getColor();
            if (!c.equals(collar) || !Objects.equals(armour(), armour)) parts[Pose.BODY].setItemStack(picture(Pose.BODY));
        }
        if (age % 20 == 7 && !name()) { sign.remove(); sign = null; }
        lift();
        if (age % 2 == 0) aim();
        sat = wolf.isSitting() && dog.act == null && !wolf.isInsideVehicle() && !wolf.isInterested() ? sat + 1 : 0;
        Pose base = pose(), shown = dog.act == null ? null : dog.act.pose(kind);
        boolean sleeps = base == kind.sleep || base == kind.flank;
        turn();
        if (shown != null) { walks = false; a = b = rock = nod = look = down = wag = 0; if (near <= FAR) send(shown, dog.act.glide()); face(near <= NEAR ? dog.act.face() : ""); return; }
        if (near > FAR) { walks = false; a = b = rock = nod = look = down = 0; send(base, 0); face(sleeps ? "_shut" : ""); return; }
        // Asleep it lies still, and nothing is sent.
        if (sleeps) { walks = false; wags = pants = 0; send(base, 10); face("_shut"); return; }
        int time = walk(base);
        if (near > NEAR) { send(base.legs(a, b, legs2(true), legs2(false)).rock(rock, 0), time); return; }
        head();
        if (!walks) {
            if (age >= step) { step = age + 4; wag = age < wags ? (wag > 0 ? -26 : 26) : 0; }
        }
        Pose p = base.legs(a, b, legs2(true), legs2(false)).rock(rock, 0).lean(small && walks ? 5 * foot : 0).head(down + nod, look, wolf.isInterested() ? 16 : 0).tail(base.tail() + (age < wags ? 16 : 0) + (gallop() ? 12 : 0), wag);
        send(p, walks ? time : base != last ? 8 : 4);
        last = base;
        blink();
    }
    private boolean gallop() { return walks && speed > 0.2; }
    /** Trot: the legs across go together. Fast: both in front, then both behind. */
    private float legs2(boolean left) { return gallop() ? -(a + b) / 2 : left ? b : a; }

    private void turn() {
        float y = wolf.getBodyYaw();
        if (age - turnedAt < 2 || java.lang.Math.abs(java.lang.Math.IEEEremainder(y - turned, 360)) < 2) return;
        turned = y; turnedAt = age;
        for (ItemDisplay d : parts) d.setRotation(y, 0);
    }
    /** One message for each leg in every step, the game does the rest. @return how long this step takes */
    private int walk(Pose base) {
        Location l = wolf.getLocation();
        double way = l.getWorld() == was.getWorld() ? java.lang.Math.hypot(l.getX() - was.getX(), l.getZ() - was.getZ()) : 0;
        was = l;
        // A jump to its owner is no step.
        speed = speed * 0.7 + (way > 1.5 ? 0 : way) * 0.3;
        boolean goes = base == Pose.STAND && speed > 0.025;
        if (!goes) { if (walks) { walks = false; a = b = rock = nod = wag = 0; step = age + 4; } ran = 0; return 4; }
        int time = speed < 0.09 ? 7 : small ? 4 : 5;
        if (walks && age < step) return time;
        walks = true;
        step = age + time;
        foot = -foot;
        // Shorter legs have to go further.
        float far = (float) java.lang.Math.clamp(speed * 230 / plugin.set.size(), 14, 42) * foot;
        if (gallop()) { a = far; b = far - 9; rock = near < CLOSE ? 5 * foot : 0; if (++ran > 8) pant(120); } else { a = far; b = -far; rock = 0; ran = 0; }
        nod = near < CLOSE ? 2.5f * foot : 0;
        wag = near < CLOSE ? 12 * foot : 0;
        return time;
    }
    /** It looks to where the wolf looks. */
    private void head() {
        if (age - headAt < 3) return;
        headAt = age;
        float s = (float) java.lang.Math.clamp(-java.lang.Math.IEEEremainder(wolf.getYaw() - wolf.getBodyYaw(), 360), -65, 65), d = java.lang.Math.clamp(wolf.getPitch(), -35, 58);
        if (java.lang.Math.abs(s - look) > 4) look = s;
        if (java.lang.Math.abs(d - down) > 4) down = d;
    }
    private void blink() {
        if (age >= blink) { face("_shut"); if (age >= blink + 3) blink = age + 70 + (int) (java.lang.Math.random() * 90); else return; }
        face(age < pants && dog.ball == null ? "_pant" : "");
    }
    private void face(String f) { if (f.equals(face)) return; face = f; parts[Pose.HEAD].setItemStack(picture(Pose.HEAD)); }

    /** Only what changed. */
    private void send(Pose p, int time) {
        if (p.equals(now) && !grew) return;
        now = p;
        grew = false;
        Matrix4f[] all = p.parts(kind, size);
        measure(all);
        for (int i = 0; i < all.length; i++) {
            if (all[i].equals(told[i], 0.004f)) continue;
            told[i] = all[i];
            ItemDisplay d = parts[i];
            if (glide[i] != time) d.setInterpolationDuration(glide[i] = time);
            d.setInterpolationDelay(0);
            d.setTransformation(shape(all[i]));
        }
    }
}
