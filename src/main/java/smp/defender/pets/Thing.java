package smp.defender.pets;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.*;

/**
 * A bed, a bowl or a house that stands in the world: a picture, with the box to click (and the name of the house) riding on it. So the game saves them as one thing.
 * All that is known about it is in the picture itself.
 */
final class Thing {
    static final NamespacedKey KIND = Pets.key("kind"), OWNER = Pets.key("owner"), FOOD = Pets.key("food"), DOG = Pets.key("dog");
    static final int HOLDS = 16;
    final ItemDisplay look;
    final Items kind;
    final UUID owner;
    /** The dog that is on its way to it or lies in it. */
    Dog user;

    private Thing(ItemDisplay look, Items kind, UUID owner) { this.look = look; this.kind = kind; this.owner = owner; }

    static Thing of(Entity e) {
        if (!(e instanceof ItemDisplay d)) return null;
        String k = Pets.text(d, KIND), o = Pets.text(d, OWNER);
        if (k == null || o == null) return null;
        try { return new Thing(d, Items.valueOf(k), UUID.fromString(o)); } catch (IllegalArgumentException x) { return null; }
    }
    static Thing put(Location at, Items kind, DyeColor colour, UUID owner) {
        float wide = kind == Items.BOWL ? 0.55f : 1.3f, high = kind == Items.BOWL ? 0.3f : kind == Items.BED ? 0.4f : 1.5f;
        ItemDisplay d = Pets.show(at, kind == Items.BED ? "bed_" + colour.name().toLowerCase(Locale.ROOT) : kind == Items.BOWL ? "bowl_0" : "house", 0.5f, kind == Items.HOUSE ? 2.4f : 2, x -> {
            Pets.text(x, KIND, kind.name());
            Pets.text(x, OWNER, owner.toString());
            if (kind == Items.BED) Pets.text(x, Items.COLOUR, colour.name());
        });
        d.addPassenger(at.getWorld().spawn(at, Interaction.class, i -> { i.setPersistent(true); i.setInteractionWidth(wide); i.setInteractionHeight(high); i.setResponsive(true); }));
        if (kind == Items.HOUSE) d.addPassenger(at.getWorld().spawn(at, TextDisplay.class, t -> {
            t.setPersistent(true);
            t.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            t.setLineWidth(1000);
            t.setViewRange(0.4f);
        }));
        Thing t = new Thing(d, kind, owner);
        t.sign(null, null);
        return t;
    }

    Location at() { return look.getLocation(); }
    boolean there() { return look.isValid(); }
    boolean bed() { return kind != Items.BOWL; }

    // ---- the house

    UUID dog() { String s = Pets.text(look, DOG); return s == null ? null : UUID.fromString(s); }
    /** Whose house it is. Long names get smaller letters. */
    void sign(UUID dog, String name) {
        if (kind != Items.HOUSE) return;
        Pets.text(look, DOG, dog == null ? null : dog.toString());
        String s = name == null || name.isBlank() ? "DOG" : name;
        for (Entity e : look.getPassengers()) if (e instanceof TextDisplay t) {
            float size = java.lang.Math.min(0.8f, 0.8f * 7.5f / java.lang.Math.max(1, s.length()));
            // On the plank over the door. A line of letters is a quarter of a block high.
            t.setTransformation(new Transformation(new Vector3f(0, 0.95f - 0.125f * size, 0.9f), new Quaternionf(), new Vector3f(size), new Quaternionf()));
            t.text(Component.text(s, TextColor.color(0xF6E3B8)));
        }
    }

    // ---- the bowl

    List<ItemStack> food() {
        byte[] b = look.getPersistentDataContainer().get(FOOD, PersistentDataType.BYTE_ARRAY);
        return b == null ? new ArrayList<>() : new ArrayList<>(Arrays.asList(ItemStack.deserializeItemsFromBytes(b)));
    }
    static int count(List<ItemStack> l) { return l.stream().mapToInt(ItemStack::getAmount).sum(); }
    void food(List<ItemStack> l) {
        int was = level(), n = count(l), now = n == 0 ? 0 : n * 2 <= HOLDS ? 1 : 2;
        if (l.isEmpty()) look.getPersistentDataContainer().remove(FOOD); else look.getPersistentDataContainer().set(FOOD, PersistentDataType.BYTE_ARRAY, ItemStack.serializeItemsAsBytes(l));
        look.getPersistentDataContainer().set(LEVEL, PersistentDataType.INTEGER, now);
        if (was != now) look.setItemStack(Pets.picture("bowl_" + now));
    }
    private static final NamespacedKey LEVEL = Pets.key("level");
    int level() { return look.getPersistentDataContainer().getOrDefault(LEVEL, PersistentDataType.INTEGER, 0); }
    /** @return how many pieces it took out of this stack */
    int fill(ItemStack from) {
        List<ItemStack> l = food();
        int n = java.lang.Math.min(from.getAmount(), HOLDS - count(l));
        if (n <= 0) return 0;
        ItemStack in = from.asQuantity(n);
        for (ItemStack i : l) if (i.isSimilar(in)) { i.setAmount(i.getAmount() + n); in = null; break; }
        if (in != null) l.add(in);
        food(l);
        return n;
    }
    /** One piece out of it, or null. */
    ItemStack bite() {
        List<ItemStack> l = food();
        if (l.isEmpty()) return null;
        ItemStack first = l.getFirst(), one = first.asQuantity(1);
        if (first.getAmount() == 1) l.removeFirst(); else first.setAmount(first.getAmount() - 1);
        food(l);
        return one;
    }

    /** Away from the world. What it was made of and what was in it comes back. */
    List<ItemStack> take() {
        List<ItemStack> all = new ArrayList<>(food());
        String c = Pets.text(look, Items.COLOUR);
        all.addFirst(kind.make(1, Items.colour(c)));
        for (Entity e : List.copyOf(look.getPassengers())) e.remove();
        look.remove();
        return all;
    }
    /** Did somebody take the ground away? */
    boolean hangs() { return Pets.loaded(at()) && at().subtract(0, 0.1, 0).getBlock().isPassable(); }
}
