package smp.defender.pets;

import io.papermc.paper.command.brigadier.*;
import java.util.*;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** /pets for admins and /dog for everybody. */
final class Commands {
    private final DefenderPets plugin;
    Commands(DefenderPets plugin) { this.plugin = plugin; }
    private static void say(CommandSender s, String t, TextColor c) { s.sendMessage(Component.text(t, c)); }
    private static Collection<String> fit(String[] a, int at, Stream<String> all) { String p = a.length > at ? a[at].toLowerCase(Locale.ROOT) : ""; return all.filter(x -> x.startsWith(p)).toList(); }

    BasicCommand dog() {
        return new BasicCommand() {
            @Override public void execute(CommandSourceStack from, String[] a) {
                if (!(from.getSender() instanceof Player p)) { say(from.getSender(), "Only for players", Pets.BAD); return; }
                if (a.length > 0 && a[0].equalsIgnoreCase("sit")) { plugin.sit(p); return; }
                Trick t = a.length == 0 ? null : Arrays.stream(Trick.values()).filter(x -> x.id().equalsIgnoreCase(a[0])).findFirst().orElse(null);
                if (t == null) { say(p, "/dog sit: your nearest dog sits, again: it stands. /dog <spin|jump|paw|roll>: teach your dog first: right-click it with Dog Treats. Sneak + right-click picks another trick", Pets.PLAIN); return; }
                if (plugin.show(p, t) == 0) say(p, "No dog near you knows this trick. Teach it with " + plugin.set.treats() + " Dog Treats", Pets.PLAIN);
            }
            @Override public Collection<String> suggest(CommandSourceStack from, String[] a) { return a.length > 1 ? List.of() : fit(a, 0, Stream.concat(Stream.of("sit"), Arrays.stream(Trick.values()).map(Trick::id))); }
        };
    }

    BasicCommand pets() {
        return new BasicCommand() {
            @Override public String permission() { return "defenderpets.admin"; }
            @Override public void execute(CommandSourceStack from, String[] a) { run(from.getSender(), a); }
            @Override public Collection<String> suggest(CommandSourceStack from, String[] a) {
                if (a.length <= 1) return fit(a, 0, Stream.of("give", "sleep", "bedtime", "fur", "change", "teach", "do", "stats", "reload"));
                if (a.length > 2) return List.of();
                return switch (a[0].toLowerCase(Locale.ROOT)) {
                    case "give" -> fit(a, 1, Stream.concat(Stream.of("everything"), Arrays.stream(Items.values()).map(Items::id)));
                    case "sleep" -> fit(a, 1, Settings.SLEEPS.stream());
                    case "fur" -> fit(a, 1, Stream.concat(Fur.NEW.stream(), Stream.of("old")));
                    case "do" -> fit(a, 1, Life.ALL.stream());
                    default -> List.of();
                };
            }
        };
    }

    void run(CommandSender s, String[] a) {
        String what = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT), more = a.length < 2 ? "" : a[1].toLowerCase(Locale.ROOT);
        switch (what) {
            case "stats" -> {
                double[] c = plugin.cost();
                long busy = plugin.dogs().stream().filter(d -> d.act != null).count();
                say(s, String.format(Locale.ROOT, "%d dogs loaded, %d do something. %d beds, bowls and houses, %d balls. This plugin takes %.3f ms in a tick, the worst was %.2f ms", plugin.dogs().size(), busy, plugin.things().size(), plugin.balls().size(), c[0], c[1]), Pets.PLAIN);
                return;
            }
            case "reload" -> { plugin.reloadConfig(); plugin.set = Settings.of(plugin.getConfig()); say(s, "config.yml is read again. Changes of the wild wolves need a restart", Pets.GOOD); return; }
            case "sleep" -> {
                if (!Settings.SLEEPS.contains(more)) { say(s, "/pets sleep <low|curl|sit>. Now: " + plugin.set.sleep(), Pets.PLAIN); return; }
                plugin.set = plugin.set.sleep(more);
                say(s, "Dogs sleep like this now: " + more + ". To keep it, write it in config.yml", Pets.GOOD);
                return;
            }
            // Works from the console too, and for dogs that are not loaded. A name can have spaces.
            case "change" -> {
                String fur = a[a.length - 1].toLowerCase(Locale.ROOT);
                if (a.length < 3 || !Fur.NEW.contains(fur)) { say(s, "/pets change <name or id of the dog> <husky|golden|dachshund|shepherd|black>. golden is the labrador", Pets.PLAIN); return; }
                plugin.change(String.join(" ", Arrays.copyOfRange(a, 1, a.length - 1)), fur, t -> say(s, t, Pets.PLAIN));
                return;
            }
            default -> { }
        }
        if (!(s instanceof Player p)) { say(s, "/pets <stats|reload|sleep|change>. The rest is only for players", Pets.PLAIN); return; }
        switch (what) {
            case "give" -> {
                if (more.equals("everything") || more.isEmpty()) {
                    for (Items i : Items.values()) if (i != Items.BED) Items.give(p, i.make(i == Items.TREAT ? 16 : i == Items.BALL ? 2 : 1));
                    for (DyeColor c : List.of(DyeColor.RED, DyeColor.LIGHT_BLUE)) Items.give(p, Items.BED.make(1, c));
                    say(p, "Here is everything", Pets.GOOD);
                    return;
                }
                for (Items i : Items.values()) if (i.id().equals(more)) {
                    int n = 1;
                    try { if (a.length > 2 && a[a.length - 1].matches("\\d+")) n = Math.clamp(Integer.parseInt(a[a.length - 1]), 1, 64); } catch (NumberFormatException ignored) { }
                    Items.give(p, i.make(n, Items.colour(a.length > 2 ? a[2] : "red")));
                    return;
                }
                say(p, "/pets give <everything|ball|bed|bowl|house|whistle|treat|brush> [colour of the bed] [how many]", Pets.PLAIN);
            }
            case "bedtime" -> {
                // To see it without waiting for the night.
                int n = 0;
                for (Dog d : List.copyOf(plugin.dogs())) if (d.of(p) && d.act == null && d.idle() && d.far(p.getLocation()) < 32) { Thing b = plugin.bed(d); if (b != null) { d.start(new Act.Sleep(plugin, d, b, true)); n++; } }
                say(p, n == 0 ? "No dog of yours near you has a free bed" : n == 1 ? "1 dog goes to bed. Right-click wakes it up" : n + " dogs go to bed. Right-click wakes them up", n == 0 ? Pets.PLAIN : Pets.GOOD);
            }
            case "fur", "teach", "do" -> {
                Dog d = plugin.dogs().stream().filter(x -> x.there() && x.far(p.getLocation()) < 12 && x.of(p)).min(Comparator.comparingDouble(x -> x.far(p.getLocation()))).orElse(null);
                if (d == null) { say(p, "No dog of yours is near", Pets.PLAIN); return; }
                if (what.equals("teach")) { for (Trick t : Trick.values()) for (int i = d.tricks().getOrDefault(t, 0); i < plugin.set.treats(); i++) d.learn(t); say(p, d.name() + " knows all tricks now: /dog spin, /dog jump, /dog paw, /dog roll", Pets.GOOD); return; }
                if (what.equals("do")) { say(p, plugin.life.now(d, p, more), Pets.PLAIN); return; }
                if (more.equals("old")) { plugin.brush(p, d, false); return; }
                if (!Fur.NEW.contains(more)) { say(p, "/pets fur <husky|golden|dachshund|shepherd|black|old>: your nearest dog", Pets.PLAIN); return; }
                if (!plugin.fur(d, "stalin:pets_" + more)) say(p, "The new fur comes with the next restart of the server", Pets.BAD);
            }
            default -> say(p, "Right-click a dog bed or house: your dog goes in, again: it comes out. /pets give everything | fur <husky|golden|dachshund|shepherd|black|old> | teach | do <greet|zoomies|beg|follow|roll|dig|bark|play> | bedtime | sleep <low|curl|sit> | stats | reload", Pets.PLAIN);
        }
    }
}
