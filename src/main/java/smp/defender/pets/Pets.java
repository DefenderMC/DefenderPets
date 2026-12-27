package smp.defender.pets;

import java.util.function.Consumer;
import io.papermc.paper.entity.TeleportFlag;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.*;
import org.bukkit.util.Transformation;
import org.joml.*;

/** Small helpers for everything here. */
final class Pets {
    static final TextColor GOOD = TextColor.color(0x78DC82), PLAIN = TextColor.color(0xD8C49A), BAD = TextColor.color(0xFF8278);
    private Pets() {}

    static NamespacedKey key(String s) { return new NamespacedKey("defenderpets", s); }
    static String text(PersistentDataHolder h, NamespacedKey k) { return h.getPersistentDataContainer().get(k, PersistentDataType.STRING); }
    static void text(PersistentDataHolder h, NamespacedKey k, String v) { if (v == null) h.getPersistentDataContainer().remove(k); else h.getPersistentDataContainer().set(k, PersistentDataType.STRING, v); }
    static boolean has(PersistentDataHolder h, NamespacedKey k) { return h.getPersistentDataContainer().has(k); }

    static ItemStack picture(String model) {
        ItemStack i = new ItemStack(Material.PAPER);
        i.editMeta(m -> m.setItemModel(new NamespacedKey("stalin", "pets_" + model)));
        return i;
    }
    /** A picture in the world. Everything of this plugin is saved by the game with its land, so nothing can be lost apart from it. */
    static ItemDisplay show(Location at, String model, float up, float size, Consumer<ItemDisplay> more) {
        return at.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setPersistent(true);
            if (model != null) { d.setItemStack(picture(model)); d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE); place(d, 0, up, 0); d.setDisplayWidth(size); d.setDisplayHeight(size); }
            more.accept(d);
        });
    }
    /** Where the picture is, seen from the place of its entity: x to the side, z to the front. */
    static void place(Display d, float x, float y, float z) { d.setTransformation(new Transformation(new Vector3f(x, y, z), new Quaternionf(), new Vector3f(1), new Quaternionf())); }
    static void move(Entity e, Location to) { e.teleport(to, TeleportFlag.EntityState.RETAIN_PASSENGERS); }
    static void bar(Player p, String s, TextColor c) { p.sendActionBar(Component.text(s, c)); }
    static boolean loaded(Location l) { return l.getWorld().isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4); }
    /** A place in front of (or beside) another one. */
    static Location step(Location from, float yaw, double front, double side) {
        double a = java.lang.Math.toRadians(yaw), s = java.lang.Math.sin(a), c = java.lang.Math.cos(a);
        Location l = from.clone().add(-s * front - c * side, 0, c * front - s * side);
        l.setYaw(yaw); l.setPitch(0);
        return l;
    }
    static boolean night(World w) { long t = w.getTime(); return w.getEnvironment() == World.Environment.NORMAL && t >= 12600 && t < 23300; }
}
