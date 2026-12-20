package com.example.mythicmaces;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;

/** Small wrapper around a yml file in the plugin data folder. */
public class DataFile {
    private final File file;
    private final MythicMaces plugin;
    public final YamlConfiguration yml;

    public DataFile(MythicMaces plugin, String name) {
        this.plugin = plugin;
        plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), name);
        this.yml = YamlConfiguration.loadConfiguration(file);
    }

    public void save() {
        try {
            yml.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save " + file.getName() + ": " + e.getMessage());
        }
    }
}
