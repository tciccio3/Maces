package com.example.mythicmaces;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;

public enum MaceType {
    EMINENCE(NamedTextColor.GOLD, Material.GOLD_BLOCK),
    IMPERIUM(NamedTextColor.DARK_RED, Material.REDSTONE_BLOCK),
    SOVEREIGNTY(NamedTextColor.LIGHT_PURPLE, Material.AMETHYST_BLOCK),
    OBLIVION(NamedTextColor.DARK_PURPLE, Material.CRYING_OBSIDIAN),
    EXTINCTION(NamedTextColor.DARK_GREEN, Material.EMERALD_BLOCK),
    ANNIHILATION(NamedTextColor.RED, Material.TNT),
    ZENITH(NamedTextColor.AQUA, Material.DIAMOND_BLOCK),
    ETERNITY(NamedTextColor.BLUE, Material.LAPIS_BLOCK),
    GENESIS(NamedTextColor.GREEN, Material.SLIME_BLOCK),
    JUDGMENT(NamedTextColor.WHITE, Material.IRON_BLOCK),
    CATACLYSM(NamedTextColor.YELLOW, Material.MAGMA_BLOCK),
    TEMPEST(NamedTextColor.DARK_AQUA, Material.LIGHTNING_ROD),
    REQUIEM(NamedTextColor.DARK_GRAY, Material.SCULK),
    DOMINION(NamedTextColor.DARK_BLUE, Material.NETHERITE_BLOCK),
    ABSOLUTION(NamedTextColor.YELLOW, Material.GLOWSTONE),
    TECTONIC(NamedTextColor.GRAY, Material.COPPER_BLOCK),
    PESTILENCE(NamedTextColor.DARK_GREEN, Material.MOSS_BLOCK),
    MAELSTROM(NamedTextColor.DARK_AQUA, Material.PRISMARINE),
    GLACIER(NamedTextColor.AQUA, Material.BLUE_ICE),
    PHANTOM(NamedTextColor.DARK_GRAY, Material.PHANTOM_MEMBRANE),
    RETRIBUTION(NamedTextColor.RED, Material.OBSIDIAN),
    PANDEMONIUM(NamedTextColor.LIGHT_PURPLE, Material.PURPUR_BLOCK),
    VALOR(NamedTextColor.WHITE, Material.QUARTZ_BLOCK),
    INFERNO(NamedTextColor.GOLD, Material.BLAZE_ROD);

    public final NamedTextColor color;
    /** Default recipe catalyst (the four edge slots). Corners are Nether Stars, centre is a vanilla Mace. Editable in config.yml. */
    public final Material catalyst;

    MaceType(NamedTextColor color, Material catalyst) {
        this.color = color;
        this.catalyst = catalyst;
    }

    public String id() {
        return name().toLowerCase();
    }

    public static MaceType fromId(String s) {
        for (MaceType t : values()) if (t.id().equalsIgnoreCase(s)) return t;
        return null;
    }
}
