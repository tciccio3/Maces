package com.example.mythicmaces;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.*;

/** Per-player trust list, stored in trust.yml. Trusted players are never hit by your mace abilities. */
public class TrustManager {
    private final DataFile file;
    private final Map<UUID, Set<UUID>> trust = new HashMap<>();

    public TrustManager(MythicMaces plugin) {
        this.file = new DataFile(plugin, "trust.yml");
        ConfigurationSection sec = file.yml.getConfigurationSection("trust");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                try {
                    Set<UUID> set = new HashSet<>();
                    for (String s : sec.getStringList(key)) set.add(UUID.fromString(s));
                    trust.put(UUID.fromString(key), set);
                } catch (IllegalArgumentException ignored) { }
            }
        }
        file.save();
    }

    public boolean isTrusted(Player owner, Player other) {
        return trust.getOrDefault(owner.getUniqueId(), Set.of()).contains(other.getUniqueId());
    }

    public void trust(Player owner, Player other) {
        trust.computeIfAbsent(owner.getUniqueId(), k -> new HashSet<>()).add(other.getUniqueId());
        save();
    }

    public void untrust(Player owner, Player other) {
        Set<UUID> s = trust.get(owner.getUniqueId());
        if (s != null) s.remove(other.getUniqueId());
        save();
    }

    private void save() {
        file.yml.set("trust", null);
        for (var e : trust.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            List<String> list = new ArrayList<>();
            for (UUID u : e.getValue()) list.add(u.toString());
            file.yml.set("trust." + e.getKey(), list);
        }
        file.save();
    }
}
