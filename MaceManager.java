package com.example.mythicmaces;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

public class MaceManager {
    private final MythicMaces plugin;
    private final NamespacedKey maceKey;
    private final DataFile craftCounts;
    private final DataFile recipes;
    private final DataFile controls;
    private final Map<UUID, Map<MaceType, Long>> cooldowns = new HashMap<>();

    public MaceManager(MythicMaces plugin) {
        this.plugin = plugin;
        this.maceKey = new NamespacedKey(plugin, "mace_id");
        this.craftCounts = new DataFile(plugin, "craft-counts.yml");
        this.recipes = new DataFile(plugin, "recipes.yml");
        this.controls = new DataFile(plugin, "controls.yml");
        for (MaceType t : MaceType.values()) {
            if (!craftCounts.yml.contains("crafted." + t.id())) craftCounts.yml.set("crafted." + t.id(), 0);
            if (!recipes.yml.contains("recipes." + t.id() + ".unlocked")) recipes.yml.set("recipes." + t.id() + ".unlocked", false);
        }
        craftCounts.save();
        recipes.save();
        controls.save();
        registerRecipes();
    }

    /** Re-read config.yml and rebuild every recipe. */
    public void reload() {
        plugin.reloadConfig();
        unregisterRecipes();
        registerRecipes();
    }

    // ---------- Config accessors ----------

    public boolean flag(String path, boolean def) {
        return plugin.getConfig().getBoolean(path, def);
    }

    private ConfigurationSection sec(MaceType t) {
        return plugin.getConfig().getConfigurationSection("maces." + t.id());
    }

    public boolean isEnabled(MaceType t) {
        ConfigurationSection s = sec(t);
        return s != null && s.getBoolean("enabled", true);
    }

    public String displayName(MaceType t) {
        ConfigurationSection s = sec(t);
        return s == null ? t.id() : s.getString("display-name", t.id());
    }

    public String tagline(MaceType t) {
        ConfigurationSection s = sec(t);
        return s == null ? "" : s.getString("tagline", "");
    }

    public int craftLimit(MaceType t) {
        ConfigurationSection s = sec(t);
        return s == null ? 1 : s.getInt("craft-limit", 1);
    }

    public String abilityName(MaceType t) {
        return plugin.getConfig().getString("maces." + t.id() + ".abilities.primary.name", "Ability");
    }

    public String abilityDesc(MaceType t) {
        return plugin.getConfig().getString("maces." + t.id() + ".abilities.primary.description", "");
    }

    public int cooldownSeconds(MaceType t) {
        int base = plugin.getConfig().getInt("maces." + t.id() + ".abilities.primary.cooldown-seconds", 45);
        double mult = plugin.getConfig().getDouble("settings.cooldown-multiplier", 1.0);
        return (int) Math.max(1, Math.round(base * mult));
    }

    public double damage(MaceType t) {
        return plugin.getConfig().getDouble("maces." + t.id() + ".abilities.primary.damage", 0.0)
                * plugin.getConfig().getDouble("settings.damage-multiplier", 1.0);
    }

    /** Message from config.yml (& colour codes). Pairs are {placeholder}, value. */
    public Component msg(String key, String def, String... pairs) {
        String s = plugin.getConfig().getString("messages." + key, def);
        for (int i = 0; i + 1 < pairs.length; i += 2) s = s.replace("{" + pairs[i] + "}", pairs[i + 1]);
        return LegacyComponentSerializer.legacyAmpersand().deserialize(s);
    }

    // ---------- Item ----------

    public ItemStack create(MaceType t) {
        Material base = Material.MACE;
        String matName = plugin.getConfig().getString("maces." + t.id() + ".item.material", "MACE");
        Material parsed = Material.matchMaterial(matName);
        if (parsed != null && parsed.isItem() && !parsed.isAir()) base = parsed;

        ItemStack item = new ItemStack(base);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(displayName(t), t.color, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text(tagline(t), NamedTextColor.GRAY, TextDecoration.ITALIC));
        lore.add(Component.empty());
        lore.add(Component.text("Ability: " + abilityName(t), t.color).decoration(TextDecoration.ITALIC, false));
        for (String line : wrap(abilityDesc(t), 42)) {
            lore.add(Component.text(line, NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false));
        }
        lore.add(Component.empty());
        lore.add(Component.text("Cooldown: " + cooldownSeconds(t) + "s", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        for (String extra : plugin.getConfig().getStringList("maces." + t.id() + ".item.extra-lore")) {
            lore.add(LegacyComponentSerializer.legacyAmpersand().deserialize(extra).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lore);
        meta.getPersistentDataContainer().set(maceKey, PersistentDataType.STRING, t.id());
        meta.setUnbreakable(plugin.getConfig().getBoolean("maces." + t.id() + ".item.unbreakable", true));
        meta.setEnchantmentGlintOverride(plugin.getConfig().getBoolean("maces." + t.id() + ".item.glint", true));
        item.setItemMeta(meta);
        return item;
    }

    private List<String> wrap(String text, int width) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : text.split("\\s+")) {
            if (cur.length() + w.length() + 1 > width && cur.length() > 0) {
                out.add(cur.toString());
                cur.setLength(0);
            }
            if (cur.length() > 0) cur.append(' ');
            cur.append(w);
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    public MaceType getType(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        String id = item.getItemMeta().getPersistentDataContainer().get(maceKey, PersistentDataType.STRING);
        return id == null ? null : MaceType.fromId(id);
    }

    // ---------- Recipes / crafting limits ----------

    public NamespacedKey recipeKey(MaceType t) {
        return new NamespacedKey(plugin, "mace_" + t.id());
    }

    public MaceType typeFromRecipeKey(NamespacedKey key) {
        if (key == null || !key.getNamespace().equals(plugin.getName().toLowerCase())) return null;
        if (!key.getKey().startsWith("mace_")) return null;
        return MaceType.fromId(key.getKey().substring(5));
    }

    private ShapedRecipe defaultRecipe(MaceType t) {
        ShapedRecipe r = new ShapedRecipe(recipeKey(t), create(t));
        r.shape("SXS", "XMX", "SXS");
        r.setIngredient('S', Material.NETHER_STAR);
        r.setIngredient('X', t.catalyst);
        r.setIngredient('M', Material.MACE);
        return r;
    }

    /** Recipe from config.yml (maces.<id>.recipe), falling back to the default if it is invalid. */
    private ShapedRecipe buildRecipe(MaceType t) {
        ConfigurationSection rs = plugin.getConfig().getConfigurationSection("maces." + t.id() + ".recipe");
        if (rs == null) return defaultRecipe(t);
        try {
            ShapedRecipe r = new ShapedRecipe(recipeKey(t), create(t));
            List<String> shape = rs.getStringList("shape");
            if (shape.isEmpty() || shape.size() > 3) throw new IllegalArgumentException("shape needs 1-3 rows");
            r.shape(shape.toArray(new String[0]));
            ConfigurationSection ing = rs.getConfigurationSection("ingredients");
            if (ing == null) throw new IllegalArgumentException("missing ingredients");
            for (String key : ing.getKeys(false)) {
                Material m = Material.matchMaterial(ing.getString(key, ""));
                if (m == null || key.length() != 1) throw new IllegalArgumentException("bad ingredient '" + key + "'");
                r.setIngredient(key.charAt(0), m);
            }
            return r;
        } catch (Exception ex) {
            plugin.getLogger().warning("Invalid recipe for " + t.id() + " (" + ex.getMessage() + "), using the default.");
            return defaultRecipe(t);
        }
    }

    private void registerRecipes() {
        for (MaceType t : MaceType.values()) {
            if (!isEnabled(t)) continue;
            try {
                Bukkit.addRecipe(buildRecipe(t));
            } catch (Exception ex) {
                plugin.getLogger().warning("Could not register recipe for " + t.id() + ": " + ex.getMessage());
            }
        }
    }

    public void unregisterRecipes() {
        for (MaceType t : MaceType.values()) Bukkit.removeRecipe(recipeKey(t));
    }

    public boolean isUnlocked(MaceType t) {
        return recipes.yml.getBoolean("recipes." + t.id() + ".unlocked", false);
    }

    public void setUnlocked(MaceType t, boolean v) {
        recipes.yml.set("recipes." + t.id() + ".unlocked", v);
        recipes.save();
    }

    public int crafted(MaceType t) {
        return craftCounts.yml.getInt("crafted." + t.id(), 0);
    }

    public void setCrafted(MaceType t, int n) {
        craftCounts.yml.set("crafted." + t.id(), Math.max(0, n));
        craftCounts.save();
    }

    public boolean canCraft(MaceType t) {
        return isEnabled(t) && isUnlocked(t) && crafted(t) < craftLimit(t);
    }

    // ---------- Controls ----------

    public ControlType control(UUID id) {
        String s = controls.yml.getString("controls." + id);
        if (s == null) s = plugin.getConfig().getString("settings.default-control", "RIGHT_CLICK");
        try {
            return ControlType.valueOf(s.toUpperCase());
        } catch (IllegalArgumentException e) {
            return ControlType.RIGHT_CLICK;
        }
    }

    public void setControl(UUID id, ControlType c) {
        controls.yml.set("controls." + id, c.name());
        controls.save();
    }

    // ---------- Cooldowns ----------

    public long remainingMs(UUID id, MaceType t) {
        Long until = cooldowns.getOrDefault(id, Map.of()).get(t);
        return until == null ? 0 : Math.max(0, until - System.currentTimeMillis());
    }

    public void startCooldown(UUID id, MaceType t) {
        cooldowns.computeIfAbsent(id, k -> new HashMap<>()).put(t, System.currentTimeMillis() + cooldownSeconds(t) * 1000L);
    }

    /** Refund a fraction (0-1) of the cooldown time that is still remaining. */
    public void refund(UUID id, MaceType t, double fraction) {
        long rem = remainingMs(id, t);
        if (rem <= 0) return;
        cooldowns.get(id).put(t, System.currentTimeMillis() + (long) (rem * (1 - fraction)));
    }

    /** Push every active mace cooldown back by ms (used by Eternity's time field). */
    public void extendCooldowns(UUID id, long ms) {
        Map<MaceType, Long> m = cooldowns.get(id);
        if (m == null) return;
        long now = System.currentTimeMillis();
        m.replaceAll((k, v) -> v > now ? v + ms : v);
    }

    public void activate(Player p, MaceType t, MaceAbilities abilities) {
        if (!isEnabled(t)) return;
        if (plugin.getConfig().getStringList("settings.disabled-worlds").contains(p.getWorld().getName())) {
            p.sendActionBar(msg("world-disabled", "&cMace abilities are disabled in this world."));
            return;
        }
        long rem = remainingMs(p.getUniqueId(), t);
        if (rem > 0) {
            p.sendActionBar(msg("cooldown", "&c{ability} on cooldown: {seconds}s",
                    "ability", abilityName(t), "seconds", String.valueOf((rem + 999) / 1000)));
            return;
        }
        if (abilities.cast(p, t)) startCooldown(p.getUniqueId(), t);
    }
}
