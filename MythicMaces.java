package com.example.mythicmaces;

import org.bukkit.plugin.java.JavaPlugin;

public class MythicMaces extends JavaPlugin {
    private MaceManager maces;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        TrustManager trust = new TrustManager(this);
        maces = new MaceManager(this);
        MaceAbilities abilities = new MaceAbilities(this, maces, trust);

        getServer().getPluginManager().registerEvents(new MaceListener(maces, abilities), this);

        MaceCommand cmd = new MaceCommand(this, maces, trust);
        getCommand("mace").setExecutor(cmd);
        getCommand("mace").setTabCompleter(cmd);

        getLogger().info("MythicMaces enabled with " + MaceType.values().length + " maces.");
    }

    @Override
    public void onDisable() {
        if (maces != null) maces.unregisterRecipes();
    }
}
