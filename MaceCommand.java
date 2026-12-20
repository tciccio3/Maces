package com.example.mythicmaces;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.*;
import java.util.stream.Collectors;

public class MaceCommand implements CommandExecutor, TabCompleter {
    private static final String ADMIN = "mythicmaces.admin";
    private static final List<String> BASE_KEYS = List.of("cooldown", "damage", "craft-limit", "enabled", "display-name", "tagline");

    private final MythicMaces plugin;
    private final MaceManager mm;
    private final TrustManager trust;

    public MaceCommand(MythicMaces plugin, MaceManager mm, TrustManager trust) {
        this.plugin = plugin;
        this.mm = mm;
        this.trust = trust;
    }

    private void msg(CommandSender s, String text, NamedTextColor c) {
        s.sendMessage(Component.text(text, c));
    }

    private boolean admin(CommandSender s) {
        if (s.hasPermission(ADMIN)) return true;
        msg(s, "No permission.", NamedTextColor.RED);
        return false;
    }

    private List<MaceType> parseTargets(String arg) {
        if (arg.equalsIgnoreCase("all")) return Arrays.asList(MaceType.values());
        MaceType t = MaceType.fromId(arg);
        return t == null ? List.of() : List.of(t);
    }

    private ConfigurationSection settingsOf(MaceType t) {
        return plugin.getConfig().getConfigurationSection("maces." + t.id() + ".abilities.primary.settings");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) {
            msg(sender, "/mace <list|info|status|recipe|controls|trust|untrust|settings|give|unlock|lock|resetcount|set|reload>", NamedTextColor.YELLOW);
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "list" -> {
                for (MaceType t : MaceType.values()) {
                    sender.sendMessage(Component.text(mm.displayName(t) + " - " + mm.abilityName(t) + " (" + mm.cooldownSeconds(t) + "s)"
                            + (mm.isEnabled(t) ? "" : " [DISABLED]"), t.color));
                }
            }
            case "info" -> {
                if (!(sender instanceof Player p)) return true;
                MaceType t = mm.getType(p.getInventory().getItemInMainHand());
                if (t == null) { msg(sender, "Hold a mace in your main hand.", NamedTextColor.RED); return true; }
                msg(sender, mm.displayName(t) + ": " + mm.abilityName(t), t.color);
                msg(sender, mm.abilityDesc(t), NamedTextColor.WHITE);
                msg(sender, "Cooldown: " + mm.cooldownSeconds(t) + "s | Your control: " + mm.control(p.getUniqueId()).label, NamedTextColor.GRAY);
            }
            case "status" -> {
                for (MaceType t : MaceType.values()) {
                    String state = !mm.isEnabled(t) ? "DISABLED" : (mm.isUnlocked(t) ? "UNLOCKED" : "LOCKED");
                    sender.sendMessage(Component.text(mm.displayName(t) + " [" + state + "] crafted "
                            + mm.crafted(t) + "/" + mm.craftLimit(t), t.color));
                }
            }
            case "recipe" -> {
                if (args.length < 2) { msg(sender, "/mace recipe <mace>", NamedTextColor.YELLOW); return true; }
                MaceType t = MaceType.fromId(args[1]);
                if (t == null) { msg(sender, "Unknown mace.", NamedTextColor.RED); return true; }
                msg(sender, mm.displayName(t) + " recipe (crafting table):", t.color);
                ConfigurationSection rs = plugin.getConfig().getConfigurationSection("maces." + t.id() + ".recipe");
                if (rs != null) {
                    for (String row : rs.getStringList("shape")) msg(sender, "  " + row, NamedTextColor.WHITE);
                    ConfigurationSection ing = rs.getConfigurationSection("ingredients");
                    if (ing != null) for (String k : ing.getKeys(false)) msg(sender, "  " + k + " = " + ing.getString(k), NamedTextColor.GRAY);
                } else {
                    msg(sender, "Centre: Mace | Corners: 4x Nether Star | Edges: 4x " + t.catalyst.name(), NamedTextColor.WHITE);
                }
                msg(sender, (mm.isUnlocked(t) ? "Unlocked" : "Locked") + ", crafted " + mm.crafted(t) + "/" + mm.craftLimit(t), NamedTextColor.GRAY);
            }
            case "controls" -> {
                if (!(sender instanceof Player p)) return true;
                if (args.length < 2) {
                    msg(sender, "Current: " + mm.control(p.getUniqueId()).label + ". Options: right_click, sneak_right_click, swap_hand", NamedTextColor.YELLOW);
                    return true;
                }
                try {
                    ControlType c = ControlType.valueOf(args[1].toUpperCase());
                    mm.setControl(p.getUniqueId(), c);
                    msg(sender, "Ability control set to: " + c.label, NamedTextColor.GREEN);
                } catch (IllegalArgumentException ex) {
                    msg(sender, "Options: right_click, sneak_right_click, swap_hand", NamedTextColor.RED);
                }
            }
            case "trust", "untrust" -> {
                if (!(sender instanceof Player p)) return true;
                if (args.length < 2) { msg(sender, "/mace " + args[0] + " <player>", NamedTextColor.YELLOW); return true; }
                Player t = Bukkit.getPlayerExact(args[1]);
                if (t == null) { msg(sender, "Player not found.", NamedTextColor.RED); return true; }
                boolean add = args[0].equalsIgnoreCase("trust");
                if (add) trust.trust(p, t); else trust.untrust(p, t);
                msg(sender, (add ? "Trusted " : "No longer trusting ") + t.getName(), NamedTextColor.GREEN);
            }
            case "settings" -> {
                if (args.length < 2) { msg(sender, "/mace settings <mace>", NamedTextColor.YELLOW); return true; }
                MaceType t = MaceType.fromId(args[1]);
                if (t == null) { msg(sender, "Unknown mace.", NamedTextColor.RED); return true; }
                msg(sender, mm.displayName(t) + " settings (change with /mace set " + t.id() + " <setting> <value>):", t.color);
                msg(sender, "  cooldown = " + plugin.getConfig().getInt("maces." + t.id() + ".abilities.primary.cooldown-seconds")
                        + "s, damage = " + plugin.getConfig().getDouble("maces." + t.id() + ".abilities.primary.damage")
                        + ", craft-limit = " + mm.craftLimit(t) + ", enabled = " + mm.isEnabled(t), NamedTextColor.GRAY);
                ConfigurationSection s = settingsOf(t);
                if (s != null) for (String k : s.getKeys(false)) msg(sender, "  " + k + " = " + s.get(k), NamedTextColor.GRAY);
            }
            case "give" -> {
                if (!admin(sender)) return true;
                if (args.length < 3) { msg(sender, "/mace give <player> <mace>", NamedTextColor.YELLOW); return true; }
                Player t = Bukkit.getPlayerExact(args[1]);
                MaceType type = MaceType.fromId(args[2]);
                if (t == null || type == null) { msg(sender, "Unknown player or mace.", NamedTextColor.RED); return true; }
                ItemStack item = mm.create(type);
                t.getInventory().addItem(item).values().forEach(left -> t.getWorld().dropItemNaturally(t.getLocation(), left));
                msg(sender, "Gave " + mm.displayName(type) + " to " + t.getName(), NamedTextColor.GREEN);
            }
            case "unlock", "lock" -> {
                if (!admin(sender)) return true;
                if (args.length < 2) { msg(sender, "/mace " + args[0] + " <mace|all>", NamedTextColor.YELLOW); return true; }
                List<MaceType> list = parseTargets(args[1]);
                if (list.isEmpty()) { msg(sender, "Unknown mace.", NamedTextColor.RED); return true; }
                boolean unlock = args[0].equalsIgnoreCase("unlock");
                for (MaceType t : list) mm.setUnlocked(t, unlock);
                msg(sender, (unlock ? "Unlocked " : "Locked ") + list.size() + " recipe(s).", NamedTextColor.GREEN);
            }
            case "resetcount" -> {
                if (!admin(sender)) return true;
                if (args.length < 2) { msg(sender, "/mace resetcount <mace|all>", NamedTextColor.YELLOW); return true; }
                List<MaceType> list = parseTargets(args[1]);
                if (list.isEmpty()) { msg(sender, "Unknown mace.", NamedTextColor.RED); return true; }
                for (MaceType t : list) mm.setCrafted(t, 0);
                msg(sender, "Reset craft count for " + list.size() + " mace(s).", NamedTextColor.GREEN);
            }
            case "reload" -> {
                if (!admin(sender)) return true;
                mm.reload();
                msg(sender, "config.yml reloaded and recipes rebuilt.", NamedTextColor.GREEN);
            }
            case "set" -> {
                if (!admin(sender)) return true;
                if (args.length < 4) { msg(sender, "/mace set <mace> <setting> <value>  (see /mace settings <mace>)", NamedTextColor.YELLOW); return true; }
                MaceType t = MaceType.fromId(args[1]);
                if (t == null) { msg(sender, "Unknown mace.", NamedTextColor.RED); return true; }
                String key = args[2].toLowerCase();
                String value = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
                String base = "maces." + t.id();
                FileConfiguration cfg = plugin.getConfig();
                try {
                    switch (key) {
                        case "cooldown" -> cfg.set(base + ".abilities.primary.cooldown-seconds", Integer.parseInt(value));
                        case "damage" -> cfg.set(base + ".abilities.primary.damage", Double.parseDouble(value));
                        case "craft-limit" -> cfg.set(base + ".craft-limit", Integer.parseInt(value));
                        case "enabled" -> cfg.set(base + ".enabled", Boolean.parseBoolean(value));
                        case "display-name", "tagline" -> cfg.set(base + "." + key, value);
                        default -> {
                            String path = base + ".abilities.primary.settings." + key;
                            if (!cfg.contains(path)) {
                                msg(sender, "Unknown setting '" + key + "'. See /mace settings " + t.id(), NamedTextColor.RED);
                                return true;
                            }
                            cfg.set(path, Double.parseDouble(value));
                        }
                    }
                } catch (NumberFormatException ex) {
                    msg(sender, "That value must be a number.", NamedTextColor.RED);
                    return true;
                }
                plugin.saveConfig();
                mm.reload();
                msg(sender, mm.displayName(t) + ": " + key + " = " + value, NamedTextColor.GREEN);
            }
            default -> msg(sender, "Unknown subcommand.", NamedTextColor.RED);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> maces = Arrays.stream(MaceType.values()).map(MaceType::id).collect(Collectors.toList());
        if (args.length == 1) {
            return filter(List.of("list", "info", "status", "recipe", "controls", "trust", "untrust", "settings",
                    "give", "unlock", "lock", "resetcount", "set", "reload"), args[0]);
        }
        String sub = args[0].toLowerCase();
        if (args.length == 2) {
            switch (sub) {
                case "recipe", "settings", "set" -> { return filter(maces, args[1]); }
                case "controls" -> { return filter(List.of("right_click", "sneak_right_click", "swap_hand"), args[1]); }
                case "trust", "untrust", "give" -> { return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).collect(Collectors.toList()), args[1]); }
                case "unlock", "lock", "resetcount" -> {
                    List<String> o = new ArrayList<>(maces);
                    o.add("all");
                    return filter(o, args[1]);
                }
            }
        }
        if (args.length == 3 && sub.equals("give")) return filter(maces, args[2]);
        if (args.length == 3 && sub.equals("set")) {
            MaceType t = MaceType.fromId(args[1]);
            List<String> keys = new ArrayList<>(BASE_KEYS);
            if (t != null) {
                ConfigurationSection s = settingsOf(t);
                if (s != null) keys.addAll(s.getKeys(false));
            }
            return filter(keys, args[2]);
        }
        return List.of();
    }

    private List<String> filter(List<String> opts, String prefix) {
        return opts.stream().filter(s -> s.toLowerCase().startsWith(prefix.toLowerCase())).collect(Collectors.toList());
    }
}
