package smp.defender.pets;

import java.util.*;
import org.bukkit.configuration.ConfigurationSection;

/** What is in config.yml, kept within sensible limits. */
record Settings(String sleep, boolean sitters, double bed, double bowl, double fetch, int treats, boolean far, int riding, boolean petAll, int balls, boolean bodies, String ideas, float size) {
    static final List<String> SLEEPS = List.of("low", "curl", "sit");
    /** How often dogs do something by themselves. "off" also ends following, greeting, begging and barking. */
    static final List<String> IDEAS = List.of("off", "never", "sometimes", "often");
    static Settings of(ConfigurationSection c) {
        String s = c.getString("sleep", "low");
        return new Settings(SLEEPS.contains(s) ? s : "low", c.getBoolean("sitting-dogs-sleep", true), Math.clamp(c.getDouble("bed-distance", 24), 2, 48), Math.clamp(c.getDouble("bowl-distance", 16), 2, 48),
            Math.clamp(c.getDouble("fetch-distance", 32), 4, 64), Math.clamp(c.getInt("treats", 3), 1, 64), c.getBoolean("whistle-far", true), Math.clamp(c.getInt("riding-dogs", 3), 0, 8), c.getBoolean("pet-all-dogs", true), Math.clamp(c.getInt("balls", 2), 1, 5), c.getBoolean("real-dogs", true), IDEAS.contains(c.getString("own-ideas", "sometimes")) ? c.getString("own-ideas", "sometimes") : "sometimes", (float) Math.clamp(c.getDouble("dog-size", 0.85), 0.5, 1.3));
    }
    Settings sleep(String s) { return new Settings(s, sitters, bed, bowl, fetch, treats, far, riding, petAll, balls, bodies, ideas, size); }
}
