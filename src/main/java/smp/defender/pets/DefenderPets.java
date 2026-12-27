package smp.defender.pets;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import io.papermc.paper.registry.*;
import java.io.IOException;
import java.util.*;
import java.util.function.Predicate;
import java.util.logging.Level;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.world.*;
import org.bukkit.inventory.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

/** More life for tame wolves. They stay the wolves of the game, and nothing here makes them stronger. */
public final class DefenderPets extends JavaPlugin implements Listener {
    Settings set;
    Eyes eyes = new Eyes() {};
    private Book book;
    private final Map<UUID, Dog> dogs = new LinkedHashMap<>();
    private final Map<UUID, Thing> things = new LinkedHashMap<>();
    private final Map<UUID, Ball> balls = new LinkedHashMap<>();
    /** Dogs that are on their way from land that has to load first, and to whom. */
    private final Map<UUID, UUID> called = new HashMap<>();
    /** When somebody did something last, so that nothing can be done too fast. */
    private final Map<UUID, Integer> last = new HashMap<>();
    private final Map<UUID, Integer> clicked = new HashMap<>();
    private int now;
    private boolean closing;
    private int followed = -1;
    Life life;
    /** For /pets stats: the time this plugin took in the last ticks. */
    private long spent, worst;
    private int counted;

    @Override public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
        Commands c = new Commands(this);
        registerCommand("pets", "Everything about dogs, for admins", c.pets());
        registerCommand("dog", "Your dog does a trick", c.dog());
        if (getServer().getPluginManager().isPluginEnabled("packetevents")) try { eyes = PacketEyes.start(getLogger()); } catch (LinkageError | RuntimeException e) { getLogger().log(Level.WARNING, "PacketEvents is another version. Dogs sleep with open eyes", e); }
        if (variant("husky") == null) getLogger().warning("The new fur is not there. It comes with the next full restart of the server (not with /reload)");
        begin(Settings.of(getConfig()), getDataFolder().toPath());
    }
    /** Everything that also happens in the tests. */
    void begin(Settings s, java.nio.file.Path folder) {
        set = s;
        life = new Life(this);
        book = new Book(folder.resolve("dogs.yml"));
        Items.recipes(this);
        for (World w : getServer().getWorlds()) meet(w.getEntities());
        getServer().getScheduler().runTaskTimer(this, this::tick, 1, 1);
        getServer().getScheduler().runTaskTimer(this, () -> save(true), 1200, 1200);
    }
    @Override public void onDisable() {
        closing = true;
        // Everybody gets up, so that nothing of this is in the saved world.
        for (Dog d : List.copyOf(dogs.values())) { try { while (d.act != null) d.stop(); } catch (RuntimeException e) { getLogger().log(Level.WARNING, "A dog could not get up", e); } try { strip(d); } catch (RuntimeException e) { getLogger().log(Level.WARNING, "A body could not be taken away", e); } if (book != null) book.put(d); }
        eyes.stop();
        if (book != null) save(false);
    }
    private void save(boolean later) {
        for (Dog d : dogs.values()) book.put(d);
        String s = book.text();
        if (s == null) return;
        Runnable r = () -> { try { book.write(s); } catch (IOException e) { getLogger().warning("dogs.yml could not be written: " + e); } };
        if (later) getServer().getScheduler().runTaskAsynchronously(this, r); else r.run();
    }

    boolean closing() { return closing; }
    Collection<Dog> dogs() { return dogs.values(); }
    Collection<Thing> things() { return things.values(); }
    Collection<Ball> balls() { return balls.values(); }
    /** After the event or the task that runs now, often still in the same tick. So nothing that is done like this may lead to itself again. */
    void later(Runnable r) { getServer().getScheduler().runTask(this, r); }

    // ---- who and what is there

    /** Looks at everything that just loaded. */
    void meet(Collection<? extends Entity> all) {
        for (Entity e : all) {
            if (e instanceof Wolf w) meet(w);
            else if (e instanceof ItemDisplay) {
                Thing t = Thing.of(e);
                if (t != null) { things.put(e.getUniqueId(), t); continue; }
                Ball b = Ball.of(e);
                if (b != null && !balls.containsKey(e.getUniqueId())) balls.put(e.getUniqueId(), b);
            }
        }
        // After a crash, or when the land went away under a sleeping dog.
        for (Entity e : List.copyOf(all)) if (Holder.is(e)) release((ItemDisplay) e);
        for (Ball b : balls.values()) if (b.dog == null && b.look.getVehicle() instanceof Wolf w && dogs.get(w.getUniqueId()) instanceof Dog d) { b.dog = d; d.ball = b; }
    }
    private void meet(Wolf w) {
        if (!w.isTamed() || w.getOwnerUniqueId() == null || !w.isValid()) return;
        Dog old = dogs.get(w.getUniqueId());
        if (old != null && old.wolf.equals(w) && old.there()) return;
        if (old != null) strip(old);
        // From before it went through a portal.
        for (Entity e : List.copyOf(w.getPassengers())) if (Pets.has(e, Body.KEY)) e.remove();
        Dog d = new Dog(w);
        if (old != null) d.seen = old.seen;
        dogs.put(w.getUniqueId(), d);
        // Until it sleeps again it sits there, or it would run to its owner first.
        if (d.bed != null) { w.setSitting(true); later(() -> back(d)); }
        else if (Pets.text(w, Dog.SAT) != null && !w.isInsideVehicle()) { Pets.text(w, Dog.SAT, null); w.setSitting(true); }
        UUID to = called.remove(w.getUniqueId());
        Player p = to == null ? null : getServer().getPlayer(to);
        if (p != null) later(() -> { if (d.there()) bring(d, p); });
    }
    private void release(ItemDisplay h) {
        for (Dog d : dogs.values()) if (d.act instanceof Ride r && h.equals(r.holder()) || d.act instanceof Act.Sleep s && s.lies() && h.equals(d.wolf.getVehicle())) return;
        boolean ride = "ride".equals(Pets.text(h, Holder.KEY));
        for (Entity e : List.copyOf(h.getPassengers())) if (e instanceof Wolf w) {
            Holder.free(h, w, h.getLocation().add(0, 0.3, 0));
            boolean slept = Pets.text(w, Dog.BED) != null;
            w.setSitting(ride || slept || Pets.text(w, Dog.SAT) != null);
            if (!slept) Pets.text(w, Dog.SAT, null);
            if (ride) Pets.text(w, Dog.LEFT, "1");
        }
        if (h.isValid()) h.remove();
    }
    /** Its land goes away, and the parts of its body go with it. */
    private void forget(Dog d) { if (d.body != null) { eyes.hide(d.wolf, false); d.body.forget(); d.body = null; } if (d.act != null) d.act.forget(); d.act = null; dogs.remove(d.wolf.getUniqueId(), d); }

    @EventHandler public void onLoad(EntitiesLoadEvent e) { meet(e.getEntities()); }
    @EventHandler public void onUnload(EntitiesUnloadEvent e) {
        for (Entity x : e.getEntities()) {
            Dog d = dogs.get(x.getUniqueId());
            if (d != null && d.wolf.equals(x)) { book.put(d); forget(d); }
            things.remove(x.getUniqueId());
            balls.remove(x.getUniqueId());
        }
    }
    /** New puppies, and dogs that came through a portal. */
    @EventHandler public void onAdd(EntityAddToWorldEvent e) { 
        if (e.getEntity() instanceof Wolf w) later(() -> meet(w));
        // A part of a body without its dog.
        if ((e.getEntity() instanceof Display || e.getEntity() instanceof Interaction) && Pets.has(e.getEntity(), Body.KEY)) later(() -> { if (dogs.values().stream().noneMatch(d -> d.body != null && d.body.owns(e.getEntity()))) e.getEntity().remove(); });
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onTame(EntityTameEvent e) { if (e.getEntity() instanceof Wolf w) later(() -> meet(w)); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onDeath(EntityDeathEvent e) {
        Dog d = dogs.get(e.getEntity().getUniqueId());
        if (d == null) return;
        if (d.ball != null) d.ball.drop(new Vector(0, 0.1, 0));
        while (d.act != null) d.stop();
        if (d.body != null) { Body b = d.body; d.body = null; b.die(); getServer().getScheduler().runTaskLater(this, b::away, 20); }
        dogs.remove(d.wolf.getUniqueId());
        book.drop(d.wolf.getUniqueId());
        for (Thing t : things.values()) if (d.wolf.getUniqueId().equals(t.dog())) t.sign(null, null);
    }

    // ---- the clock

    void tick() {
        long t0 = System.nanoTime();
        now = getServer().getCurrentTick();
        boolean rides = false;
        for (Dog d : List.copyOf(dogs.values())) {
            if (!d.there()) { if (!d.wolf.isValid()) { strip(d); if (d.ball != null) d.ball.dog = null; forget(d); } continue; }
            try {
                if (d.act != null) { d.act.tick++; if (!d.act.tick()) d.stop(); }
                if (d.ball != null) d.ball.turn();
                if ((now + d.wolf.getEntityId()) % 40 == 0) { think(d); life.think(d); }
                rides |= d.act instanceof Ride;
            } catch (RuntimeException e) { getLogger().log(Level.WARNING, "A dog did something wrong and is a normal wolf again", e); if (d.act != null) d.act.forget(); d.act = null; d.bed(null); }
            body(d);
        }
        if (rides) later(this::follow);
        fly();
        if (now % 10 == 0) { board(); life.owners(); }
        if (now % 100 == 0) for (Thing t : List.copyOf(things.values())) if (!t.there()) things.remove(t.look.getUniqueId()); else if (t.hangs()) { Location l = t.at(); take(t).forEach(i -> l.getWorld().dropItem(l, i)); }
        long t = System.nanoTime() - t0;
        spent += t; worst = Math.max(worst, t); counted++;
    }
    /**
     * Moves the rides, once in a tick. Only tick() may ask for it. The server runs a task that is made while others run still in the same tick, after all
     * that are due, so this comes after the train and the lift, whenever those started their own. For the same reason it must never ask for itself again:
     * that tick would not end.
     */
    private void follow() {
        int t = getServer().getCurrentTick();
        if (followed == t) return;
        followed = t;
        long t0 = System.nanoTime();
        for (Dog d : List.copyOf(dogs.values())) if (d.act instanceof Ride r) try { r.follow(); }
        catch (RuntimeException e) { getLogger().log(Level.WARNING, "A dog can't ride along and gets off", e); d.act = null; if (r.holder() != null) release(r.holder()); }
        spent += System.nanoTime() - t0;
    }
    /** Milliseconds in a tick: average and worst since the last time somebody asked. */
    double[] cost() { double[] c = {counted == 0 ? 0 : spent / 1e6 / counted, worst / 1e6}; spent = worst = 0; counted = 0; return c; }

    // ---- the body

    /** Gives it the body of its kind, keeps it moving, and takes it away when anything is wrong with it: then the wolf is seen again. */
    private void body(Dog d) {
        try {
            if (d.body != null) { if (d.body.parts[0].isValid() && d.wolf.equals(d.body.parts[0].getVehicle())) d.body.tick(); else { strip(d); fail(d); } }
            if ((now + d.wolf.getEntityId()) % 20 == 0) dress(d);
        } catch (RuntimeException e) { getLogger().log(Level.WARNING, "A dog lost its body and looks like a wolf", e); fail(d); try { strip(d); } catch (RuntimeException x) { d.body = null; } }
    }
    /** After three times it stays a wolf for ten minutes. */
    private void fail(Dog d) { d.again = now + (++d.wrong % 3 == 0 ? 12000 : 40); }
    private void dress(Dog d) {
        Pose.Kind want = !set.bodies() || closing || !eyes.hides() || !d.there() || d.wolf.isInvisible() ? null : Pose.Kind.of(d.wolf.getVariant().getKey().toString(), d.wolf.isAdult());
        if (d.body != null && !d.body.whole()) { strip(d); fail(d); }
        if (d.body != null && want != null && d.body.kind != want && now >= d.again) {
            // It grew up. The new body comes first, so nobody sees the wolf for a moment.
            Body old = d.body;
            Body b = Body.put(this, d, want, old);
            old.parts();
            d.body = b;
            if (b == null) { eyes.hide(d.wolf, false); fail(d); }
            if (d.act instanceof Act.Sleep s) s.again();
            return;
        }
        if (d.body != null && d.body.kind != want) strip(d);
        if (d.body != null || want == null || now < d.again) return;
        d.body = Body.put(this, d, want, null);
        if (d.body == null) fail(d); else if (d.act instanceof Act.Sleep s) s.again();
    }
    /** The wolf is seen again. */
    private void strip(Dog d) {
        if (d.body == null) return;
        Body b = d.body;
        d.body = null;
        b.away();
        if (d.act instanceof Act.Sleep s) s.again();
    }
    int bodies() { return (int) dogs.values().stream().filter(d -> d.body != null).count(); }
    /** Players without the texture pack see the wolf, so they must not see the parts too. */
    private void pack(Player p, boolean has) {
        eyes.pack(p, has);
        for (Dog d : dogs.values()) if (d.body != null) for (Entity x : d.body.all()) if (has) p.showEntity(this, x); else p.hideEntity(this, x);
    }

    private void think(Dog d) {
        if (d.bed != null) { back(d); return; }
        Player p = d.boss();
        if (Pets.text(d.wolf, Dog.LEFT) != null) {
            if (d.act == null && p != null && p.getWorld() == d.wolf.getWorld() && !p.isInsideVehicle() && p.isOnGround() && Ride.of(p) == null) bring(d, p);
            return;
        }
        if (d.ball != null) { if (d.act == null && p != null && d.far(p.getLocation()) < 4) handOver(d, p); return; }
        if (!d.idle()) return;
        if (d.wolf.getHealth() < d.wolf.getMaxHealth() - 0.5) {
            Thing b = near(d, set.bowl(), t -> t.kind == Items.BOWL && t.level() > 0);
            if (b != null) { d.start(new Act.Eat(this, d, b)); return; }
        }
        if (!Pets.night(d.wolf.getWorld()) || now < d.bedtime || d.wolf.isSitting() && !set.sitters()) return;
        Thing b = bed(d);
        if (b == null || !d.wolf.isSitting() && p != null && p.getWorld() == d.wolf.getWorld() && p.getLocation().distance(b.at()) > 28) return;
        d.start(new Act.Sleep(this, d, b, false));
    }
    /** Its land or the server came back while it slept: into the same bed again. Without that bed it stands there and is free. */
    private void back(Dog d) {
        if (d.bed == null || d.act != null || closing || !d.there() || d.wolf.isInsideVehicle()) return;
        String[] s = d.bed.split(" ");
        boolean sent = d.sent();
        if (!sent && !Pets.night(d.wolf.getWorld())) { up(d); return; }
        Thing t = things.get(UUID.fromString(s[1]));
        if (t == null || !t.there()) {
            // The things of a place can come some moments after the dog.
            Location at = new Location(d.wolf.getWorld(), Double.parseDouble(s[2]), Double.parseDouble(s[3]), Double.parseDouble(s[4]));
            if (Pets.loaded(at) && ++d.missed > 5) up(d);
            return;
        }
        if (t.user != null && t.user != d) { if (t.user.sent()) { up(d); return; } t.user.stop(); }
        Act.Sleep a = new Act.Sleep(this, d, t, sent);
        a.again = true;
        d.start(a);
    }
    /** Awake, without its bed. */
    private void up(Dog d) { d.bed(null); if (Pets.text(d.wolf, Dog.SAT) != null) woke(d); else d.wolf.setSitting(false); }
    /** Its own house first, then the nearest bed or house of nobody. */
    Thing bed(Dog d) {
        UUID id = d.wolf.getUniqueId();
        Thing own = near(d, set.bed(), t -> id.equals(t.dog()));
        return own != null ? own : near(d, set.bed(), t -> t.bed() && t.dog() == null);
    }
    private Thing near(Dog d, double most, Predicate<Thing> which) {
        Thing best = null;
        Location at = d.wolf.getLocation();
        for (Thing t : things.values()) {
            if (t.user != null || !t.owner.equals(d.owner()) || t.look.getWorld() != at.getWorld()) continue;
            Location l = t.at();
            double far = l.distance(at);
            if (far <= most && Math.abs(l.getY() - at.getY()) < 8 && t.there() && which.test(t)) { most = far; best = t; }
        }
        return best;
    }

    /** Does it sit? Then it remembers where, and gets up. */
    void stand(Dog d) { if (!d.wolf.isSitting()) return; Location l = d.wolf.getLocation(); Pets.text(d.wolf, Dog.SAT, l.getX() + " " + l.getY() + " " + l.getZ()); d.wolf.setSitting(false); }
    /** After sleeping or eating: one that sat before goes back there. */
    void woke(Dog d) {
        String s = Pets.text(d.wolf, Dog.SAT);
        if (s == null) return;
        String[] p = s.split(" ");
        Location to = new Location(d.wolf.getWorld(), Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]));
        if (closing && d.far(to) <= 64 && Pets.loaded(to)) Pets.move(d.wolf, to);
        if (closing || d.far(to) < 1 || d.far(to) > 64) { d.wolf.setSitting(true); Pets.text(d.wolf, Dog.SAT, null); }
        else d.start(new Act.Back(this, d, to));
    }
    /** It gets up and is not told to sit anymore. */
    void rouse(Dog d) { d.bed(null); Pets.text(d.wolf, Dog.SAT, null); Pets.text(d.wolf, Dog.LEFT, null); while (d.act != null) d.stop(); d.wolf.setSitting(false); d.bedtime = now + 1200; }
    /** To its owner at once. */
    void bring(Dog d, Player p) {
        if (!p.isOnline() || p.isDead() || p.getGameMode() == GameMode.SPECTATOR) return;
        Location l = p.getLocation(), to = Pets.step(l, l.getYaw(), -1, 0);
        // Behind the player when one can stand there.
        if (!to.getBlock().isPassable() || !to.clone().add(0, -0.6, 0).getBlock().isSolid()) to = l;
        rouse(d);
        d.wolf.setFallDistance(0);
        Pets.move(d.wolf, to);
    }

    // ---- the ball

    private boolean soon(Player p, int ticks) { Integer t = last.get(p.getUniqueId()); if (t != null && now - t < ticks && now >= t) return true; last.put(p.getUniqueId(), now); return false; }

    Ball toss(Player p, boolean soft) {
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection();
        Location from = eye.clone().add(dir.clone().multiply(0.4)).add(0, -0.15, 0);
        if (!from.getBlock().isPassable()) from = eye;
        Ball b = Ball.put(from, p.getUniqueId(), p.getGameMode() == GameMode.CREATIVE);
        b.speed = dir.multiply(soft ? 0.45 : 0.95).add(new Vector(0, 0.1, 0));
        b.free = now + 15;
        balls.put(b.look.getUniqueId(), b);
        limit(p, b);
        p.getWorld().playSound(eye, Sound.ENTITY_SNOWBALL_THROW, SoundCategory.PLAYERS, 0.5f, 0.6f);
        Dog best = null;
        double least = 24;
        for (Dog d : dogs.values()) if (d.of(p) && d.idle() && d.ball == null && d.wolf.isAdult() && !d.wolf.isSitting() && d.far(from) < least) { least = d.far(from); best = d; }
        if (best != null) best.start(new Act.Fetch(this, best, b, p));
        return b;
    }
    void handOver(Dog d, Player p) {
        Ball b = d.ball;
        Vector to = p.getLocation().toVector().subtract(d.wolf.getLocation().toVector()).setY(0);
        b.drop(to.lengthSquared() < 0.01 ? new Vector(0, 0.08, 0) : to.normalize().multiply(0.07).setY(0.08));
        b.free = now + 20;
        hearts(d.wolf, 1);
        d.wolf.getWorld().playSound(d.wolf.getLocation(), Sound.ENTITY_WOLF_PANT, SoundCategory.NEUTRAL, 0.7f, 1.2f);
    }
    private void fly() {
        if (balls.isEmpty()) return;
        if (now % 20 == 0) tidy();
        for (Ball b : List.copyOf(balls.values())) {
            if (!b.there()) { balls.remove(b.look.getUniqueId()); if (b.dog != null) b.dog.ball = null; continue; }
            if (b.dog != null) continue;
            if (b.flies()) {
                Ball.Went w = b.fly();
                Player p = getServer().getPlayer(b.by);
                if (w == Ball.Went.LOST || p != null && b.wanted != null && b.at().getWorld() == p.getWorld() && b.at().distance(p.getLocation()) > set.fetch() + 32) back(b, p);
                continue;
            }
            // Somebody took the ground away.
            if ((now + b.look.getEntityId()) % 40 == 0 && b.at().subtract(0, 0.25, 0).getBlock().isEmpty()) { b.drop(new Vector()); continue; }
            if (now % 5 != 0 || now < b.free) continue;
            Location at = b.at();
            for (Player p : at.getWorld().getPlayers()) {
                if (p.isDead() || p.getGameMode() == GameMode.SPECTATOR || b.wanted != null && !p.getUniqueId().equals(b.by) || p.getLocation().add(0, 0.4, 0).distanceSquared(at) > 1.3 * 1.3) continue;
                // In creative the one in the hand was never used up.
                if (!(p.getGameMode() == GameMode.CREATIVE && Boolean.TRUE.equals(b.gift())) && !p.getInventory().addItem(Items.BALL.make(1)).isEmpty()) continue;
                balls.remove(b.look.getUniqueId());
                b.look.remove();
                p.getWorld().playSound(at, Sound.ENTITY_ITEM_PICKUP, SoundCategory.PLAYERS, 0.2f, 1.6f);
                break;
            }
        }
    }
    /** It would be gone: in lava, under the world or where no land is loaded. */
    private void back(Ball b, Player p) {
        if (home(b, p)) Pets.bar(p, "The ball was out of reach, so you have it again", Pets.PLAIN);
        else if (balls.containsValue(b)) { b.speed = null; Pets.move(b.look, b.start()); b.drop(new Vector()); }
    }
    /**
     * Back to whom it belongs: into the pocket, or away when it was thrown in creative. A ball that cost an item stays where it is while its owner
     * can't take it (not here, or dead), and goes back when they can. So it is always exactly one thing and never lost.
     * @return did they get an item?
     */
    private boolean home(Ball b, Player p) {
        boolean can = p != null && !p.isDead();
        Boolean gift = b.gift();
        if (gift == null) gift = can && p.getGameMode() == GameMode.CREATIVE;
        if (!gift && !can) return false;
        Dog d = b.wanted != null ? b.wanted : b.dog;
        balls.remove(b.look.getUniqueId());
        if (b.dog != null) b.dog.ball = null;
        b.look.remove();
        // The dog that had it or ran after it is free for the next one.
        if (d != null && d.act instanceof Act.Fetch) d.stop();
        if (gift) return false;
        Items.give(p, Items.BALL.make(1));
        return true;
    }
    /** Not more balls of one player than allowed. The oldest goes first, but one in a mouth only when no other is left. */
    private void limit(Player p, Ball fresh) {
        List<Ball> own = new ArrayList<>(balls.values().stream().filter(b -> b != fresh && b.by.equals(p.getUniqueId())).toList());
        own.sort(java.util.Comparator.comparing(b -> b.dog != null));
        for (int i = 0; i < own.size() + (fresh == null ? 0 : 1) - set.balls(); i++) home(own.get(i), p);
    }
    /** Balls that nobody needs anymore. Also those that lie around since an older version. */
    private void tidy() {
        Set<Player> all = new HashSet<>();
        for (Ball b : List.copyOf(balls.values())) {
            if (!b.there()) continue;
            Player p = getServer().getPlayer(b.by);
            if (p != null) all.add(p);
            // A dog brings it when it can. If it only stands somewhere with it, that ends too.
            if (b.dog != null && now - b.touched <= FORGOTTEN) continue;
            if (p == null || b.at().getWorld() != p.getWorld() || b.at().distance(p.getLocation()) > 96 || now - b.touched > FORGOTTEN) home(b, p);
        }
        for (Player p : all) limit(p, null);
    }
    static final int FORGOTTEN = 5 * 60 * 20;

    // ---- the train and the lift

    private void board() {
        if (set.riding() == 0 || dogs.isEmpty()) return;
        for (Player p : getServer().getOnlinePlayers()) {
            List<Dog> own = dogs.values().stream().filter(d -> d.of(p) && d.wolf.getWorld() == p.getWorld()).toList();
            if (own.isEmpty()) continue;
            Ride.On on = Ride.of(p);
            if (on == null) continue;
            int with = (int) own.stream().filter(d -> d.act instanceof Ride).count();
            for (Dog d : own) {
                if (with >= set.riding()) break;
                if (!d.idle() || d.wolf.isSitting() || d.far(p.getLocation()) > 12) continue;
                Ride.Place at = Ride.find(on, p, d, dogs.values());
                if (at == null) break;
                if (d.ball != null) handOver(d, p);
                d.start(new Ride(this, d, p, on, at));
                with++;
            }
        }
    }
    @EventHandler public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        for (Dog d : List.copyOf(dogs.values())) if (d.of(p)) { if (d.act instanceof Ride r) r.alone = true; else if (d.act instanceof Act.Come) d.stop(); }
        for (Ball b : List.copyOf(balls.values())) if (b.by.equals(p.getUniqueId()) && b.there()) home(b, p);
        last.remove(p.getUniqueId());
        clicked.remove(p.getUniqueId());
        life.left(p);
        eyes.left(p);
    }
    @EventHandler public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        PlayerResourcePackStatusEvent.Status s = p.getResourcePackStatus();
        if (s == PlayerResourcePackStatusEvent.Status.DECLINED || s == PlayerResourcePackStatusEvent.Status.FAILED_DOWNLOAD) pack(p, false);
        // Dogs that were left behind on a train.
        getServer().getScheduler().runTaskLater(this, () -> { if (p.isOnline()) fetchFar(p, true, false); }, 80);
    }
    @EventHandler public void onPack(PlayerResourcePackStatusEvent e) {
        switch (e.getStatus()) { case SUCCESSFULLY_LOADED -> pack(e.getPlayer(), true); case DECLINED, FAILED_DOWNLOAD, FAILED_RELOAD, INVALID_URL, DISCARDED -> pack(e.getPlayer(), false); default -> {} }
    }

    // ---- the whistle

    void whistle(Player p, boolean all) {
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_FLUTE, SoundCategory.PLAYERS, 1.2f, 1.9f);
        getServer().getScheduler().runTaskLater(this, () -> { if (p.isOnline()) p.getWorld().playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_FLUTE, SoundCategory.PLAYERS, 1.2f, 1.5f); }, 4);
        int come = 0, sit = 0, sleep = 0;
        for (Dog d : List.copyOf(dogs.values())) {
            if (!d.of(p) || !d.there() || d.wolf.getWorld() != p.getWorld() || d.act instanceof Ride) continue;
            // Whom you put to bed stays there. Sneak and whistle to call them too.
            if (d.sent() && !all) { sleep++; continue; }
            boolean waits = d.bed == null && (d.wolf.isSitting() && !(d.act instanceof Act.Sleep) || Pets.text(d.wolf, Dog.SAT) != null) && Pets.text(d.wolf, Dog.LEFT) == null;
            if (waits && (!all || d.far(p.getLocation()) > 64)) { sit++; continue; }
            come++;
            if (d.act instanceof Act.Fetch || d.act instanceof Act.Come) continue;
            rouse(d);
            if (d.wolf.isLeashed()) continue;
            if (d.far(p.getLocation()) < 16) d.start(new Act.Come(this, d, p)); else bring(d, p);
        }
        if (set.far()) come += fetchFar(p, false, all);
        Pets.bar(p, come == 0 && sit == 0 && sleep == 0 ? "You have no dog here" : (come == 1 ? "1 dog comes" : come + " dogs come") + (sit == 0 ? "" : sit == 1 ? ", 1 sits" : ", " + sit + " sit") + (sleep == 0 ? "" : ", " + sleep + (sleep == 1 ? " sleeps" : " sleep") + " (sneak + whistle calls)"), come > 0 ? Pets.GOOD : Pets.PLAIN);
    }
    /** Loads the land of dogs that are far away. They come as soon as they are there. */
    private int fetchFar(Player p, boolean onlyLeft, boolean all0) {
        int n = 0;
        Map<UUID, Book.Page> all = new LinkedHashMap<>();
        for (Map.Entry<UUID, Book.Page> e : List.copyOf(book.pages.entrySet())) {
            Book.Page b = e.getValue();
            if (!b.owner().equals(p.getUniqueId()) || dogs.containsKey(e.getKey()) || !b.world().equals(p.getWorld().getName()) || !b.left() && (onlyLeft || b.waits() || b.sleeps() && !all0) || n >= 10) continue;
            called.put(e.getKey(), p.getUniqueId());
            all.put(e.getKey(), b);
            n++;
        }
        // Only now: the first land that comes may bring several of them.
        World w = p.getWorld();
        all.forEach((id, b) -> {
            int x = b.x() >> 4, z = b.z() >> 4;
            w.getChunkAtAsync(x, z).thenAccept(c -> { if (c == null || !isEnabled()) return; c.addPluginChunkTicket(this); getServer().getScheduler().runTaskLater(this, () -> { c.removePluginChunkTicket(this); called.remove(id); }, 200); });
        });
        return n;
    }

    // ---- hands

    void hearts(Wolf w, int n) { w.getWorld().spawnParticle(Particle.HEART, w.getLocation().add(0, w.getHeight() + 0.25, 0), n, 0.25, 0.15, 0.25, 0); }
    /** As much as from the hand of a player: two half hearts for each point of the food. */
    void feed(Wolf w, ItemStack food) {
        var f = food.getData(DataComponentTypes.FOOD);
        w.heal(f == null ? 2 : 2.0 * f.nutrition(), EntityRegainHealthEvent.RegainReason.EATING);
    }
    static Wolf.Variant variant(String name) { return RegistryAccess.registryAccess().getRegistry(RegistryKey.WOLF_VARIANT).get(name.contains(":") ? NamespacedKey.fromString(name) : new NamespacedKey("stalin", "pets_" + name)); }

    void pet(Player p, Dog d) {
        if (now < d.petted) return;
        d.cuddles = now < d.petted + 60 ? d.cuddles + 1 : 1;
        d.petted = now + 12;
        hearts(d.wolf, 4);
        if (d.body != null) { d.body.wag(80); d.body.pant(60); }
        p.swingMainHand();
        boolean sleeps = d.act instanceof Act.Sleep s && s.lies();
        d.wolf.getWorld().playSound(d.wolf.getLocation(), sleeps ? Sound.ENTITY_WOLF_WHINE : Sound.ENTITY_WOLF_PANT, SoundCategory.NEUTRAL, sleeps ? 0.25f : 0.7f, sleeps ? 0.7f : 1.15f);
        if (d.ball != null && d.act == null && d.of(p)) handOver(d, p);
        if (d.body != null && d.cuddles >= 4 && d.idle() && d.of(p)) { d.cuddles = 0; d.start(new Life.Roll(this, d)); return; }
        if (d.act != null) return;
        // It tilts its head.
        d.wolf.setInterested(true);
        Location l = p.getEyeLocation();
        d.wolf.lookAt(l.getX(), l.getY(), l.getZ(), 30, 40);
        getServer().getScheduler().runTaskLater(this, () -> { if (d.there() && now >= d.petted) d.wolf.setInterested(false); }, 30);
    }
    /** @param next false gives it its first fur back */
    void brush(Player p, Dog d, boolean next) {
        String is = d.wolf.getVariant().getKey().toString(), first = Pets.text(d.wolf, Dog.FUR);
        String want;
        if (next) { int i = is.startsWith("stalin:pets_") ? Fur.NEW.indexOf(is.substring(12)) + 1 : 0; want = "stalin:pets_" + Fur.NEW.get(i % Fur.NEW.size()); }
        else if (first == null) { Pets.bar(p, "It has its own fur already", Pets.PLAIN); return; }
        else want = first;
        if (fur(d, want)) { d.wolf.getWorld().playSound(d.wolf.getLocation(), Sound.ITEM_BRUSH_BRUSHING_GENERIC, SoundCategory.NEUTRAL, 0.7f, 1.2f); Pets.bar(p, next ? "New fur: " + Fur.NAMES.get(want.substring(12)) : "Its old fur is back", Pets.GOOD); }
        else Pets.bar(p, "The new fur comes with the next restart of the server", Pets.BAD);
    }
    /**
     * Another fur for one dog by its name or its id, wherever it is: land that isn't loaded is loaded for some seconds. Only the fur changes, it stays
     * the same wolf with its name, collar, bed, house and tricks. When two dogs have this name, none is changed.
     */
    void change(String who, String fur, java.util.function.Consumer<String> say) {
        if (variant(fur) == null) { say.accept("The new fur comes with the next restart of the server. Nothing was changed"); return; }
        UUID id = null;
        try { id = UUID.fromString(who); } catch (IllegalArgumentException ignored) { }
        List<UUID> open = new ArrayList<>();
        int no = 0;
        for (Map.Entry<UUID, Book.Page> e : List.copyOf(book.pages.entrySet())) {
            if (dogs.containsKey(e.getKey()) || id != null && !id.equals(e.getKey())) continue;
            World w = getServer().getWorld(e.getValue().world());
            if (w == null) { no++; continue; }
            open.add(e.getKey());
            w.getChunkAtAsync(e.getValue().x() >> 4, e.getValue().z() >> 4).thenAccept(c -> { if (c == null || !isEnabled()) return; c.addPluginChunkTicket(this); getServer().getScheduler().runTaskLater(this, () -> c.removePluginChunkTicket(this), 240); });
        }
        if (!open.isEmpty()) say.accept("Looking for " + open.size() + " dogs in land that is not loaded. This takes up to 10 seconds");
        look(who, id, fur, open, no, 10, say);
    }
    private void look(String who, UUID id, String fur, List<UUID> open, int no, int more, java.util.function.Consumer<String> say) {
        open.removeIf(dogs::containsKey);
        if (!open.isEmpty() && more > 0) { getServer().getScheduler().runTaskLater(this, () -> look(who, id, fur, open, no, more - 1, say), 20); return; }
        List<Dog> all = dogs.values().stream().filter(d -> d.there() && (id != null ? id.equals(d.wolf.getUniqueId()) : who.equalsIgnoreCase(d.sign()))).toList();
        String missing = open.size() + no == 0 ? "" : ". " + (open.size() + no) + " dogs could not be looked at";
        if (all.size() != 1) {
            say.accept((all.isEmpty() ? "No dog has the name or id " + who : all.size() + " dogs have the name " + who + ". Use the id of one") + ". Nothing was changed" + missing);
            for (Dog d : all) say.accept("  " + where(d));
            return;
        }
        Dog d = all.getFirst();
        String was = d.wolf.getVariant().getKey().toString();
        if (!fur(d, "stalin:pets_" + fur)) { say.accept("Nothing was changed"); return; }
        say.accept("Done: " + where(d) + ", before " + was + missing);
    }
    private static String where(Dog d) { Location l = d.wolf.getLocation(); return d.name() + " (" + d.wolf.getUniqueId() + ") at " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ() + " in " + l.getWorld().getName() + ", fur " + d.wolf.getVariant().getKey(); }
    boolean fur(Dog d, String key) {
        Wolf.Variant v = variant(key);
        if (v == null) return false;
        String first = Pets.text(d.wolf, Dog.FUR);
        if (first == null) Pets.text(d.wolf, Dog.FUR, d.wolf.getVariant().getKey().toString()); else if (first.equals(key)) Pets.text(d.wolf, Dog.FUR, null);
        d.wolf.setVariant(v);
        dress(d);
        if (d.act instanceof Act.Sleep s && s.lies()) eyes.shut(d.wolf, true);
        return true;
    }
    private void treat(Player p, Dog d, ItemStack hand) {
        if (p.isSneaking()) { Trick t = Trick.values()[(d.pick().ordinal() + 1) % Trick.values().length]; if (t == Trick.ROLL && d.body == null) t = Trick.SPIN; d.pick(t); Pets.bar(p, "Trick: " + t.label, Pets.GOOD); return; }
        if (!d.idle()) { Pets.bar(p, d.name() + " is busy", Pets.PLAIN); return; }
        if (!d.wolf.isAdult()) { Pets.bar(p, "A puppy is too small for tricks", Pets.PLAIN); return; }
        Trick t = d.pick() == Trick.ROLL && d.body == null ? Trick.SPIN : d.pick();
        int had = d.tricks().getOrDefault(t, 0);
        if (had < set.treats()) {
            if (p.getGameMode() != GameMode.CREATIVE) hand.subtract();
            d.learn(t);
            d.wolf.getWorld().playSound(d.wolf.getLocation(), Sound.ENTITY_GENERIC_EAT, SoundCategory.NEUTRAL, 0.5f, 1.3f);
            Pets.bar(p, had + 1 >= set.treats() ? d.name() + " knows a trick: " + t.label + ". Try /dog " + t.id() : t.label + ": " + (had + 1) + " of " + set.treats() + " treats", Pets.GOOD);
        }
        d.start(trick(d, t, p, had + 1 >= set.treats()));
    }
    private Act trick(Dog d, Trick t, Player p, boolean knows) { return t == Trick.ROLL && knows ? new Life.Roll(this, d) : new Act.Show(this, d, t, p, knows); }
    /** /dog spin: every dog near that knows it. */
    int show(Player p, Trick t) {
        int n = 0;
        for (Dog d : List.copyOf(dogs.values())) if (d.of(p) && d.idle() && d.ball == null && d.wolf.isAdult() && d.far(p.getLocation()) < 10 && d.tricks().getOrDefault(t, 0) >= set.treats() && (t != Trick.ROLL || d.body != null)) { d.start(trick(d, t, p, true)); n++; }
        return n;
    }

    @EventHandler(priority = EventPriority.HIGH) public void onUse(PlayerInteractEvent e) {
        if (e.getHand() == null || !e.getAction().isRightClick() || e.useItemInHand() == Event.Result.DENY) return;
        Items kind = Items.of(e.getItem());
        if (kind == null) return;
        Player p = e.getPlayer();
        Block b = e.getClickedBlock();
        // Chests and doors still open.
        if (b != null && e.useInteractedBlock() != Event.Result.DENY && b.getType().isInteractable() && !p.isSneaking()) return;
        e.setCancelled(true);
        ItemStack hand = e.getItem();
        switch (kind) {
            case BALL -> { if (!soon(p, 10)) { if (p.getGameMode() != GameMode.CREATIVE) hand.subtract(); toss(p, p.isSneaking()); } }
            case WHISTLE -> { if (!soon(p, 30)) whistle(p, p.isSneaking()); }
            case BED, BOWL, HOUSE -> { if (b != null && !soon(p, 4)) place(p, kind, hand, b, e.getBlockFace(), e.getInteractionPoint()); }
            default -> Pets.bar(p, "Right-click your dog with it", Pets.PLAIN);
        }
    }
    void place(Player p, Items kind, ItemStack hand, Block b, BlockFace face, Location hit) {
        if (face != BlockFace.UP || hit == null) { Pets.bar(p, "Put it on the ground", Pets.PLAIN); return; }
        double y = b.isPassable() ? b.getY() : hit.getY();
        Location at = new Location(b.getWorld(), b.getX() + 0.5, y, b.getZ() + 0.5);
        if (!at.clone().add(0, 0.1, 0).getBlock().isPassable() || !at.clone().subtract(0, 0.1, 0).getBlock().isSolid()) { Pets.bar(p, "There is no room for it", Pets.BAD); return; }
        double room = kind == Items.BOWL ? 0.7 : 1.2;
        for (Thing t : things.values()) if (t.look.getWorld() == at.getWorld() && t.at().distance(at) < (t.kind == Items.BOWL ? 0.7 : room)) { Pets.bar(p, "Too near to another one", Pets.BAD); return; }
        // Its front looks at the player.
        float step = kind == Items.HOUSE ? 90 : 45;
        at.setYaw(Math.round((p.getLocation().getYaw() + 180) / step) * step);
        Thing t = Thing.put(at, kind, kind == Items.BED ? Items.colour(hand) : DyeColor.RED, p.getUniqueId());
        things.put(t.look.getUniqueId(), t);
        if (p.getGameMode() != GameMode.CREATIVE) hand.subtract();
        p.getWorld().playSound(at, kind == Items.BED ? Sound.BLOCK_WOOL_PLACE : kind == Items.BOWL ? Sound.BLOCK_LANTERN_PLACE : Sound.BLOCK_WOOD_PLACE, SoundCategory.BLOCKS, 0.8f, 1);
        if (kind == Items.HOUSE) next(p, t);
    }
    /** The house belongs to the next dog of its owner. */
    private void next(Player p, Thing t) {
        List<Dog> own = dogs.values().stream().filter(d -> d.of(p) && d.far(t.at()) < 48).toList();
        if (own.isEmpty()) { t.sign(null, null); Pets.bar(p, "Bring a dog near, then sneak + right-click the house", Pets.PLAIN); return; }
        int i = 0;
        for (int k = 0; k < own.size(); k++) if (own.get(k).wolf.getUniqueId().equals(t.dog())) i = k + 1;
        if (t.dog() != null && i == own.size()) { t.sign(null, null); Pets.bar(p, "This house is for every dog of yours", Pets.GOOD); return; }
        Dog d = own.get(i % own.size());
        t.sign(d.wolf.getUniqueId(), d.sign());
        // Another one lies in it already.
        if (t.user != null && t.user != d) t.user.stop();
        Pets.bar(p, "The house of " + (d.sign() == null ? "a dog without a name. A name tag helps" : d.sign()), Pets.GOOD);
    }

    /** Can it be sent somewhere right now? */
    private static boolean ready(Dog d) { return d.there() && !d.wolf.isInsideVehicle() && !d.wolf.isLeashed() && d.wolf.getTarget() == null && !(d.act instanceof Act.Sleep) && !(d.act instanceof Ride); }
    /** Right-click on a bed or a house of their own: its dog goes in now, or out again. */
    void send(Player p, Thing t) {
        Dog d = t.user;
        if (d != null && d.act instanceof Act.Sleep s && (s.lies() || s.sent)) { rouse(d); Pets.bar(p, d.name() + " is awake", Pets.PLAIN); return; }
        UUID id = t.dog();
        if (d == null && id != null) {
            d = dogs.get(id);
            if (d == null && book.pages.containsKey(id) || d != null && d.far(t.at()) > 48) { Pets.bar(p, (d == null ? "The dog of this house" : d.name()) + " is too far away. Use the whistle first", Pets.BAD); return; }
        }
        if (d == null) {
            for (Dog x : dogs.values()) if (x.of(p) && ready(x) && x.far(t.at()) <= 48 && (d == null || x.far(t.at()) < d.far(t.at()))) d = x;
            if (d == null) { Pets.bar(p, "No free dog of yours is near", Pets.BAD); return; }
            if (t.kind == Items.HOUSE) t.sign(d.wolf.getUniqueId(), d.sign());
        }
        // Its own house is better than the bed it lies in.
        if (!ready(d) && !(d.act instanceof Act.Sleep)) { Pets.bar(p, d.name() + (d.wolf.isLeashed() ? " is on a lead" : " is busy"), Pets.BAD); return; }
        d.start(new Act.Sleep(this, d, t, true));
        Pets.bar(p, d.name() + (t.kind == Items.HOUSE ? " goes into its house" : " goes to bed"), Pets.GOOD);
    }

    private Thing thing(Entity e) { return e.getVehicle() == null ? null : things.get(e.getVehicle().getUniqueId()); }
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true) public void onClick(PlayerInteractEntityEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        boolean main = e.getHand() == EquipmentSlot.HAND;
        // The game asks the other hand too when the first one was refused. That would make the dog sit.
        if (!main && now - clicked.getOrDefault(id, -9) < 3) { e.setCancelled(true); return; }
        click(e);
        // The game of the player takes a dog with a body for a wild wolf, because nothing of its collar is sent. For those it always asks with both hands, also when the first one did
        // something here. So every click came twice, and a dog sat down and stood up again at once.
        Dog d = dogs.get(e.getRightClicked().getUniqueId());
        if (main && (e.isCancelled() || d != null && d.of(e.getPlayer()))) clicked.put(id, now);
    }
    private void click(PlayerInteractEntityEvent e) {
        Entity x = e.getRightClicked();
        Player p = e.getPlayer();
        Thing t = x instanceof Interaction ? thing(x) : null;
        // The bed is in front of the dog that lies in it.
        Dog d = t == null ? dog(x) : t.user != null && t.user.act instanceof Act.Sleep s && s.lies() ? t.user : null;
        if (t == null && d == null) return;
        ItemStack hand = p.getInventory().getItem(e.getHand());
        Items kind = Items.of(hand);
        boolean main = e.getHand() == EquipmentSlot.HAND, empty = hand.isEmpty();
        // The other hand would do something of its own after the first one was done.
        if (!main) { if (t != null || p.isSneaking() || kind != null || Items.of(p.getInventory().getItemInMainHand()) != null || d != null && d.act != null) e.setCancelled(true); return; }
        boolean own = t != null && t.owner.equals(p.getUniqueId());
        // The house is around the dog in it, so this has to be asked first.
        if (own && t.kind == Items.HOUSE && p.isSneaking()) { e.setCancelled(true); if (!soon(p, 5)) next(p, t); return; }
        if (d != null) {
            if (p.isSneaking() && empty) { e.setCancelled(true); if (set.petAll() || d.of(p)) pet(p, d); return; }
            if (kind == Items.BALL) { e.setCancelled(true); if (!soon(p, 10)) { if (p.getGameMode() != GameMode.CREATIVE) hand.subtract(); toss(p, false); } return; }
            if (kind == Items.WHISTLE) { e.setCancelled(true); if (!soon(p, 30)) whistle(p, p.isSneaking()); return; }
            if (kind != null) {
                e.setCancelled(true);
                if (soon(p, 5)) return;
                if (!d.of(p)) Pets.bar(p, "That is not your dog", Pets.BAD);
                else if (kind == Items.BRUSH) brush(p, d, !p.isSneaking());
                else if (kind == Items.TREAT) treat(p, d, hand);
                return;
            }
            if ((d.act instanceof Act.Sleep s && s.lies() || d.act == null && d.bed != null) && (empty || t == null)) {
                e.setCancelled(true);
                if (d.of(p)) { rouse(d); Pets.bar(p, d.name() + " is awake", Pets.PLAIN); }
                return;
            }
            if (d.act instanceof Ride) { e.setCancelled(true); return; }
            if (t == null) {
                if (!d.of(p)) return;
                d.quiet = now + 10;
                if (!games(p, d.wolf, hand)) { e.setCancelled(true); sit(p, d); return; }
                // The game does this, and in the middle of something it stops with that first.
                if (d.act != null) { Pets.text(d.wolf, Dog.SAT, null); while (d.act != null) d.stop(); }
                if (x != d.wolf) { e.setCancelled(true); Pets.bar(p, "Aim at the middle of " + d.name(), Pets.PLAIN); }
                return;
            }
        }
        e.setCancelled(true);
        if (t.kind == Items.BOWL) {
            if (hand.isEmpty() || !Tag.ITEMS_WOLF_FOOD.isTagged(hand.getType())) { int n = Thing.count(t.food()); Pets.bar(p, n == 0 ? "Empty. Right-click it with meat" : n + " of " + Thing.HOLDS + " pieces of meat", Pets.PLAIN); return; }
            int n = t.fill(hand);
            if (n == 0) { Pets.bar(p, "The bowl is full", Pets.PLAIN); return; }
            if (p.getGameMode() != GameMode.CREATIVE) hand.subtract(n);
            p.getWorld().playSound(t.at(), Sound.ENTITY_ITEM_FRAME_ADD_ITEM, SoundCategory.BLOCKS, 0.7f, 0.8f);
            Pets.bar(p, Thing.count(t.food()) + " of " + Thing.HOLDS + " pieces of meat", Pets.GOOD);
        } else if (!own) Pets.bar(p, "That is not yours", Pets.PLAIN);
        else if (!soon(p, 5)) send(p, t);
    }

    /** The dog itself, or the one that this box is around. */
    private Dog dog(Entity e) { return dogs.get((e instanceof Interaction && e.getVehicle() instanceof Wolf w ? w : e).getUniqueId()); }
    /** Does the game do something with this item and a dog? */
    private static boolean games(Player p, Wolf w, ItemStack hand) {
        if (w.isLeashed() && p.equals(w.getLeashHolder())) return true;
        if (hand.isEmpty()) return false;
        Material m = hand.getType();
        String n = m.name();
        boolean armour = w.getEquipment() != null && w.getEquipment().getItem(EquipmentSlot.BODY).getType() == Material.WOLF_ARMOR;
        return Tag.ITEMS_WOLF_FOOD.isTagged(m) || n.endsWith("_DYE") && !n.equals(w.getCollarColor().name() + "_DYE") || n.endsWith("_SPAWN_EGG") || m == Material.LEAD || m == Material.NAME_TAG || n.equals("GOLDEN_DANDELION")
            || m == Material.WOLF_ARMOR && !armour || m == Material.SHEARS && (armour || w.isLeashed()) || n.equals("ARMADILLO_SCUTE") && armour;
    }
    /**
     * One click: sit, whatever it was doing. The next one: stand. It is done here and not by the game, because the game only gives the order and the dog sits a moment later:
     * in between it could start to play again.
     */
    void sit(Player p, Dog d) {
        boolean sat = d.act instanceof Act.Show s ? s.sat : d.wolf.isSitting();
        while (d.act != null) { Pets.text(d.wolf, Dog.SAT, null); d.stop(); }
        Pets.text(d.wolf, Dog.SAT, null);
        Pets.text(d.wolf, Dog.LEFT, null);
        d.quiet = now + 10;
        d.wolf.setSitting(!sat);
        if (!sat) { d.wolf.getPathfinder().stopPathfinding(); d.wolf.setTarget(null); }
        Pets.bar(p, d.name() + (sat ? " stands up" : " sits"), Pets.GOOD);
    }
    /** /dog sit: the nearest one that is not asleep and not on a train. */
    void sit(Player p) {
        Dog best = null;
        for (Dog d : dogs.values()) if (d.of(p) && d.there() && d.bed == null && !(d.act instanceof Act.Sleep) && !(d.act instanceof Ride) && d.far(p.getLocation()) <= 16 && (best == null || d.far(p.getLocation()) < best.far(p.getLocation()))) best = d;
        if (best == null) Pets.bar(p, "No dog of yours is near and awake", Pets.PLAIN); else sit(p, best);
    }

    /** Somebody hit the box around a dog. It is not there for a fight: whoever stands behind it is hit like without it, and beside the body it is only air. */
    private void hit(Player p, Dog d) {
        if (d.body == null || p.getGameMode() == GameMode.SPECTATOR) return;
        var a = p.getAttribute(org.bukkit.attribute.Attribute.ENTITY_INTERACTION_RANGE);
        double most = a == null ? 3 : a.getValue(), far = d.body.reach(p, 0.05);
        Location eye = p.getEyeLocation();
        var other = eye.getWorld().rayTraceEntities(eye, eye.getDirection(), most, x -> x instanceof LivingEntity && !x.equals(p) && !x.equals(d.wolf) && p.canSee(x));
        if (other != null && other.getHitEntity() != null) {
            double way = other.getHitPosition().distance(eye.toVector());
            var real = d.wolf.getBoundingBox().rayTrace(eye.toVector(), eye.getDirection(), most);
            if ((real == null || real.getHitPosition().distance(eye.toVector()) > way) && eye.getWorld().rayTraceBlocks(eye, eye.getDirection(), way, FluidCollisionMode.NEVER, true) == null) { p.attack(other.getHitEntity()); return; }
        }
        if (far <= most) p.attack(d.wolf);
    }

    List<ItemStack> take(Thing t) {
        Dog d = t.user;
        things.remove(t.look.getUniqueId());
        List<ItemStack> all = t.take();
        if (d != null) while (d.act != null && !(d.act instanceof Act.Back)) d.stop();
        return all;
    }
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true) public void onHit(PrePlayerAttackEntityEvent e) {
        if (e.getAttacked() instanceof Interaction && dog(e.getAttacked()) instanceof Dog d) { e.setCancelled(true); hit(e.getPlayer(), d); return; }
        Thing t = e.getAttacked() instanceof Interaction ? thing(e.getAttacked()) : null;
        if (t == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (p.getGameMode() == GameMode.SPECTATOR || p.getGameMode() == GameMode.ADVENTURE) return;
        if (!t.owner.equals(p.getUniqueId()) && !p.hasPermission("defenderpets.admin")) { Pets.bar(p, "That is not yours", Pets.BAD); return; }
        Location at = t.at();
        for (ItemStack i : take(t)) Items.give(p, i);
        at.getWorld().playSound(at, Sound.ENTITY_ITEM_PICKUP, SoundCategory.BLOCKS, 0.4f, 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onHurt(EntityDamageEvent e) {
        Dog d = dogs.get(e.getEntity().getUniqueId());
        if (d == null || d.act == null || !d.act.scared()) return;
        // The event comes in the middle of the hit.
        Act a = d.act;
        later(() -> { if (d.act == a && d.there()) { d.stop(); } });
    }
    /** It has to run after the enemy, like always. Only one that was sent to bed stays there. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void onTarget(EntityTargetLivingEntityEvent e) {
        Dog d = e.getTarget() == null ? null : dogs.get(e.getEntity().getUniqueId());
        if (d != null && d.act instanceof Act.Sleep s && s.sent) { e.setCancelled(true); return; }
        if (d != null && d.act != null && d.act.scared()) { Act a = d.act; later(() -> { if (d.act == a) d.stop(); }); }
    }
    /** Nothing can be crafted from them, though they are echo shards underneath. */
    @EventHandler public void onCraft(PrepareItemCraftEvent e) { for (ItemStack i : e.getInventory().getMatrix()) if (Items.of(i) != null) { e.getInventory().setResult(null); return; } }
}
