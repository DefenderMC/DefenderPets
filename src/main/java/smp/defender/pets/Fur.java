package smp.defender.pets;

import java.nio.file.*;
import java.io.IOException;
import java.util.*;

/** The new kinds of wolf. The game reads them from a data pack at the start, and the pictures are in the texture pack. */
final class Fur {
    static final List<String> NEW = List.of("husky", "golden", "dachshund", "shepherd", "black");
    /** What players read. */
    static final Map<String, String> NAMES = Map.of("husky", "Husky", "golden", "Labrador", "dachshund", "Dachshund", "shepherd", "Shepherd (still a wolf)", "black", "Black (still a wolf)");
    /** The game's own. */
    static final List<String> OLD = List.of("pale", "ashen", "black", "chestnut", "rusty", "snowy", "spotted", "striped", "woods");
    static final Map<String, List<String>> BIOMES = Map.of("husky", List.of("snowy_taiga", "grove"), "golden", List.of("forest", "savanna_plateau"),
        "shepherd", List.of("forest", "wooded_badlands"), "black", List.of("old_growth_pine_taiga", "old_growth_spruce_taiga"));
    /** What players without the texture pack see, so nobody has a pink and black dog. */
    static final Map<String, String> LIKE = Map.of("husky", "ashen", "golden", "rusty", "dachshund", "chestnut", "shepherd", "chestnut", "black", "black");
    /** Nothing at all. Dogs never really have it, it is only shown while they have a body of their own. */
    static final String NONE = "stalin:pets_none";
    private Fur() {}

    /** The same dog with closed eyes. Dogs never really have it, it is only shown to the players. Null for a fur of the game or of somebody else: those sleep with open eyes. */
    static String asleep(String key) {
        if (key.startsWith("stalin:pets_") && NEW.contains(key.substring(12))) return key + "_sleep";
        return null;
    }
    /** What to show without the texture pack. */
    static String plain(String key) {
        if (!key.startsWith("stalin:pets_")) return key;
        String s = key.substring(12);
        boolean old = s.startsWith("old_");
        if (old) s = s.substring(4);
        if (s.endsWith("_sleep")) s = s.substring(0, s.length() - 6);
        return "minecraft:" + (old ? s : LIKE.getOrDefault(s, "pale"));
    }

    private static String pictures(String wild, String tame, String angry, String baby) {
        return "{\"wild\": \"stalin:entity/pets/" + wild + baby + "\", \"tame\": \"stalin:entity/pets/" + tame + baby + "\", \"angry\": \"stalin:entity/pets/" + angry + baby + "\"}";
    }
    private static String json(String wild, String tame, String angry, List<String> biomes) {
        StringBuilder s = new StringBuilder("{\n  \"assets\": " + pictures(wild, tame, angry, "") + ",\n  \"baby_assets\": " + pictures(wild, tame, angry, "_baby") + ",\n  \"spawn_conditions\": [");
        if (!biomes.isEmpty()) s.append("{\"condition\": {\"type\": \"minecraft:biome\", \"biomes\": [").append(String.join(", ", biomes.stream().map(b -> '"' + b + '"').toList())).append("]}, \"priority\": 1}");
        return s.append("]\n}\n").toString();
    }
    /** All files of the data pack. */
    static Map<String, String> pack(Map<String, List<String>> biomes) {
        Map<String, String> all = new LinkedHashMap<>();
        all.put("pack.mcmeta", "{\"pack\": {\"description\": \"DefenderPets: new fur for wolves\", \"min_format\": 94, \"max_format\": 9999}}\n");
        String to = "data/stalin/wolf_variant/pets_";
        for (String f : NEW) {
            all.put(to + f + ".json", json(f + "_wild", f + "_tame", f + "_angry", biomes.getOrDefault(f, List.of()).stream().map(String::toLowerCase).map(b -> b.contains(":") ? b : "minecraft:" + b).filter(b -> b.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")).toList()));
            all.put(to + f + "_sleep.json", json(f + "_sleep", f + "_sleep", f + "_sleep", List.of()));
        }
        all.put(to + "none.json", json("dog_none", "dog_none", "dog_none", List.of()));
        return all;
    }
    static void write(Path folder, Map<String, String> files) throws IOException {
        for (Map.Entry<String, String> f : files.entrySet()) {
            Path p = folder.resolve(f.getKey());
            Files.createDirectories(p.getParent());
            if (!Files.exists(p) || !Files.readString(p).equals(f.getValue())) Files.writeString(p, f.getValue());
        }
    }
}
