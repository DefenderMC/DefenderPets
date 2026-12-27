package smp.defender.pets;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import smp.defender.common.Keys;

/** What players craft. Echo shards with their own picture, like the parts of the trains, because the game does nothing with those by itself. */
enum Items {
    BALL("Dog Ball", 16, "Right-click: throw it", "Your dog brings it back"),
    BED("Dog Bed", 16, "Right-click it: your dog lies down now", "At night it goes there by itself"),
    BOWL("Dog Bowl", 16, "Right-click it with meat", "A hurt dog eats by itself"),
    HOUSE("Dog House", 16, "Right-click it: your dog goes in, or out", "Sneak + right-click: whose house is it?"),
    WHISTLE("Dog Whistle", 1, "Right-click: your dogs come", "Sneak + right-click: the sitting ones too"),
    TREAT("Dog Treat", 64, "Right-click your dog: teach it a trick", "Sneak + right-click: another trick"),
    BRUSH("Dog Brush", 1, "Right-click your dog: new fur", "Sneak + right-click: its old fur");

    static final NamespacedKey KEY = Pets.key("item"), COLOUR = Pets.key("colour");
    final String label;
    private final int stack;
    private final String[] help;
    Items(String label, int stack, String... help) { this.label = label; this.stack = stack; this.help = help; }

    String id() { return name().toLowerCase(Locale.ROOT); }
    static String nice(DyeColor c) { StringBuilder s = new StringBuilder(); for (String w : c.name().split("_")) s.append(w.charAt(0)).append(w.substring(1).toLowerCase(Locale.ROOT)).append(' '); return s.toString(); }

    ItemStack make(int n) { return make(n, DyeColor.RED); }
    /** The colour is only for beds. */
    ItemStack make(int n, DyeColor colour) {
        ItemStack i = new ItemStack(Material.ECHO_SHARD, n);
        String c = this == BED ? "_" + colour.name().toLowerCase(Locale.ROOT) : "";
        i.editMeta(m -> {
            m.itemName(Component.text((this == BED ? nice(colour) : "") + label, NamedTextColor.AQUA));
            m.lore(Arrays.stream(help).map(h -> (Component) Component.text(h, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)).toList());
            m.setItemModel(new NamespacedKey("stalin", "pets_item_" + id() + c));
            m.setMaxStackSize(stack);
            m.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, name());
            if (this == BED) m.getPersistentDataContainer().set(COLOUR, PersistentDataType.STRING, colour.name());
        });
        return i;
    }
    static Items of(ItemStack i) {
        if (i == null || i.getType() != Material.ECHO_SHARD || !i.hasItemMeta()) return null;
        String s = i.getItemMeta().getPersistentDataContainer().get(KEY, PersistentDataType.STRING);
        for (Items t : values()) if (t.name().equals(s)) return t;
        return null;
    }
    static DyeColor colour(ItemStack i) { return colour(i.getItemMeta().getPersistentDataContainer().get(COLOUR, PersistentDataType.STRING)); }
    static DyeColor colour(String s) { for (DyeColor c : DyeColor.values()) if (c.name().equalsIgnoreCase(s)) return c; return DyeColor.RED; }

    /** What does not fit into the pockets lies at their feet. */
    static void give(Player p, ItemStack i) { for (ItemStack rest : p.getInventory().addItem(i).values()) p.getWorld().dropItem(p.getLocation(), rest); }

    /** Recipes named with Keys show up in /recipes. One bed is enough there. */
    static void recipes(Plugin plugin) {
        Material iron = Material.IRON_INGOT, nugget = Material.IRON_NUGGET;
        RecipeChoice wool = new RecipeChoice.MaterialChoice(Tag.WOOL), planks = new RecipeChoice.MaterialChoice(Tag.PLANKS);
        add(plugin, Keys.of("pets_ball"), BALL.make(1), Map.of('w', wool, 's', one(Material.SLIME_BALL)), " w ", "wsw", " w ");
        add(plugin, Keys.of("pets_bowl"), BOWL.make(1), Map.of('n', one(nugget), 'i', one(iron)), "n n", "nin");
        add(plugin, Keys.of("pets_house"), HOUSE.make(1), Map.of('p', planks, 'w', wool), "ppp", "pwp", "p p");
        add(plugin, Keys.of("pets_whistle"), WHISTLE.make(1), Map.of('c', one(Material.COPPER_INGOT), 'i', one(iron)), "cci", "cc ");
        add(plugin, Keys.of("pets_treat"), TREAT.make(8), Map.of('w', one(Material.WHEAT), 'b', one(Material.BONE)), "wbw");
        add(plugin, Keys.of("pets_brush"), BRUSH.make(1), Map.of('w', one(Material.WHEAT), 'l', one(Material.LEATHER), 's', one(Material.STICK)), "wl", "s ");
        for (DyeColor c : DyeColor.values()) add(plugin, c == DyeColor.WHITE ? Keys.of("pets_bed") : Pets.key("bed_" + c.name().toLowerCase(Locale.ROOT)), BED.make(1, c), Map.of('w', one(Material.valueOf(c.name() + "_WOOL")), 'p', planks), "w w", "www", "ppp");
    }
    private static RecipeChoice one(Material m) { return new RecipeChoice.MaterialChoice(m); }
    private static void add(Plugin plugin, NamespacedKey key, ItemStack made, Map<Character, RecipeChoice> what, String... rows) {
        ShapedRecipe r = new ShapedRecipe(key, made);
        r.shape(rows);
        what.forEach(r::setIngredient);
        plugin.getServer().removeRecipe(key);
        plugin.getServer().addRecipe(r);
    }
}
