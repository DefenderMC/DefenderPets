package smp.defender.pets;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;

/** Where all dogs were last, so that the whistle finds those whose land is not loaded. Losing this file loses no dog. */
final class Book {
    /** waits: it sits because it was told to. left: it was left behind on a train or in a lift. sleeps: its owner put it to bed. */
    record Page(UUID owner, String world, int x, int y, int z, boolean waits, boolean left, boolean sleeps) {}
    private final Path file;
    final Map<UUID, Page> pages = new HashMap<>();
    private boolean changed;

    Book(Path file) {
        this.file = file;
        YamlConfiguration c = YamlConfiguration.loadConfiguration(file.toFile());
        for (String k : c.getKeys(false)) try {
            String[] p = c.getString(k, "").split(" ");
            pages.put(UUID.fromString(k), new Page(UUID.fromString(p[0]), String.join(" ", Arrays.copyOfRange(p, 6, p.length)), Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]), p[4].equals("true"), p[5].equals("true"), p[4].equals("sleeps")));
        } catch (RuntimeException ignored) { }
    }
    void put(Dog d) {
        if (d.owner() == null) return;
        Location l = d.wolf.getLocation();
        Page p = new Page(d.owner(), l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ(), d.bed == null && d.wolf.isSitting() && !(d.act instanceof Act.Sleep) || Pets.text(d.wolf, Dog.SAT) != null, Pets.text(d.wolf, Dog.LEFT) != null, d.sent());
        if (!p.equals(pages.put(d.wolf.getUniqueId(), p))) changed = true;
    }
    void drop(UUID dog) { if (pages.remove(dog) != null) changed = true; }
    /** What to write now, or null when nothing is new. */
    String text() {
        if (!changed) return null;
        changed = false;
        StringBuilder s = new StringBuilder("# owner x y z waits left world\n");
        pages.forEach((k, p) -> s.append(k).append(": '").append(p.owner).append(' ').append(p.x).append(' ').append(p.y).append(' ').append(p.z).append(' ').append(p.sleeps ? "sleeps" : p.waits).append(' ').append(p.left).append(' ').append(p.world.replace("'", "''")).append("'\n"));
        return s.toString();
    }
    synchronized void write(String text) throws IOException {
        Files.createDirectories(file.getParent());
        Path half = file.resolveSibling("dogs.new");
        Files.writeString(half, text);
        Files.move(half, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
