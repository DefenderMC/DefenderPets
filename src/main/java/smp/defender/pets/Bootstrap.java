package smp.defender.pets;

import io.papermc.paper.plugin.bootstrap.*;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.File;
import java.nio.file.Path;
import java.util.*;
import org.bukkit.configuration.file.YamlConfiguration;

/** Runs before the worlds load, because the game reads the kinds of wolf only once, at the start. */
public final class Bootstrap implements PluginBootstrap {
    @Override public void bootstrap(BootstrapContext context) {
        Path data = context.getDataDirectory(), folder = data.resolve("wolves");
        Map<String, List<String>> biomes = new HashMap<>(Fur.BIOMES);
        File config = data.resolve("config.yml").toFile();
        if (config.exists()) {
            YamlConfiguration c = YamlConfiguration.loadConfiguration(config);
            for (String f : Fur.NEW) if (!c.getBoolean("wild-wolves", true)) biomes.put(f, List.of()); else if (c.isList("biomes." + f)) biomes.put(f, c.getStringList("biomes." + f));
        }
        try { Fur.write(folder, Fur.pack(biomes)); }
        catch (java.io.IOException e) { context.getLogger().error("The new fur could not be written. Dogs keep the fur of the game", e); return; }
        context.getLifecycleManager().registerEventHandler(LifecycleEvents.DATAPACK_DISCOVERY, e -> {
            try { e.registrar().discoverPack(folder, "wolves", c -> c.autoEnableOnServerStart(true)); }
            catch (java.io.IOException x) { context.getLogger().error("The new fur could not be loaded. Dogs keep the fur of the game", x); }
        });
    }
}
