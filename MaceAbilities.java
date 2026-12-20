package com.example.mythicmaces;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.*;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;

public class MaceAbilities {
    private static final class Reckoning {
        final long until;
        double stored = 0;

        Reckoning(long until) {
            this.until = until;
        }
    }

    private static final List<PotionEffectType> NEGATIVE = List.of(
            PotionEffectType.POISON, PotionEffectType.WITHER, PotionEffectType.SLOWNESS, PotionEffectType.WEAKNESS,
            PotionEffectType.BLINDNESS, PotionEffectType.MINING_FATIGUE, PotionEffectType.NAUSEA,
            PotionEffectType.HUNGER, PotionEffectType.DARKNESS, PotionEffectType.LEVITATION);

    private final MythicMaces plugin;
    private final MaceManager mm;
    private final TrustManager trust;

    private final Map<UUID, Integer> charges = new HashMap<>();          // Annihilation
    private final Map<UUID, UUID> extinctionTarget = new HashMap<>();
    private final Map<UUID, Long> extinctionUntil = new HashMap<>();
    private final Map<UUID, Long> noFallUntil = new HashMap<>();
    private final Map<UUID, Reckoning> reckoning = new HashMap<>();      // Retribution
    private final Set<UUID> inAbilityDamage = new HashSet<>();
    private final NamespacedKey kingsKey;

    public MaceAbilities(MythicMaces plugin, MaceManager mm, TrustManager trust) {
        this.plugin = plugin;
        this.mm = mm;
        this.trust = trust;
        this.kingsKey = new NamespacedKey(plugin, "kings_command");
    }

    // ===================== Dispatch =====================

    public boolean cast(Player p, MaceType t) {
        double dmg = mm.damage(t);
        return switch (t) {
            case EMINENCE -> eminence(p, t);
            case IMPERIUM -> imperium(p, t, dmg);
            case SOVEREIGNTY -> sovereignty(p, t);
            case OBLIVION -> oblivion(p, t, dmg);
            case EXTINCTION -> extinction(p, t);
            case ANNIHILATION -> annihilation(p, t, dmg);
            case ZENITH -> zenith(p, t, dmg);
            case ETERNITY -> eternity(p, t);
            case GENESIS -> genesis(p, t, dmg);
            case JUDGMENT -> judgment(p, t, dmg);
            case CATACLYSM -> cataclysm(p, t, dmg);
            case TEMPEST -> tempest(p, t, dmg);
            case REQUIEM -> requiem(p, t, dmg);
            case DOMINION -> dominion(p, t, dmg);
            case ABSOLUTION -> absolution(p, t);
            case TECTONIC -> tectonic(p, t, dmg);
            case PESTILENCE -> pestilence(p, t);
            case MAELSTROM -> maelstrom(p, t, dmg);
            case GLACIER -> glacier(p, t, dmg);
            case PHANTOM -> phantom(p, t);
            case RETRIBUTION -> retribution(p, t);
            case PANDEMONIUM -> pandemonium(p, t);
            case VALOR -> valor(p, t);
            case INFERNO -> inferno(p, t, dmg);
        };
    }

    // ===================== Hooks used by the listener =====================

    public boolean noFall(UUID id) {
        Long u = noFallUntil.get(id);
        return u != null && u > System.currentTimeMillis();
    }

    public boolean isExtinctionMark(Player attacker, Entity victim) {
        Long until = extinctionUntil.get(attacker.getUniqueId());
        return until != null && until > System.currentTimeMillis()
                && victim.getUniqueId().equals(extinctionTarget.get(attacker.getUniqueId()));
    }

    public double extinctionMultiplier() {
        return n(MaceType.EXTINCTION, "damage-multiplier", 1.5);
    }

    public void addCharge(Player p) {
        int max = (int) n(MaceType.ANNIHILATION, "max-charges", 5);
        int per = (int) n(MaceType.ANNIHILATION, "charges-per-hit", 1);
        int c = Math.min(max, charges.getOrDefault(p.getUniqueId(), 0) + per);
        charges.put(p.getUniqueId(), c);
        p.sendActionBar(Component.text("Annihilation charges: " + c + "/" + max, NamedTextColor.RED));
    }

    /** Retribution: reduce incoming damage and bank it for the shockwave. */
    public void onDamageTaken(Player p, EntityDamageEvent e) {
        Reckoning r = reckoning.get(p.getUniqueId());
        if (r == null || r.until < System.currentTimeMillis()) return;
        r.stored += e.getDamage();
        e.setDamage(e.getDamage() * (1 - n(MaceType.RETRIBUTION, "damage-reduction", 0.3)));
    }

    public boolean isAbilityDamage(Player p) {
        return inAbilityDamage.contains(p.getUniqueId());
    }

    public void cleanup(Player p) {
        p.setGravity(true);
        AttributeInstance kb = p.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (kb != null) kb.removeModifier(kingsKey);
        reckoning.remove(p.getUniqueId());
    }

    // ===================== Settings helpers =====================

    private double n(MaceType t, String key, double def) {
        return plugin.getConfig().getDouble("maces." + t.id() + ".abilities.primary.settings." + key, def);
    }

    /** A "-seconds" setting converted to ticks. */
    private int secTicks(MaceType t, String key, double defSeconds) {
        return (int) Math.max(1, Math.round(n(t, key, defSeconds) * 20));
    }

    /** A "-level" setting (1 = level I) converted to a potion amplifier. */
    private int amp(MaceType t, String key, int defLevel) {
        return Math.max(0, (int) n(t, key, defLevel) - 1);
    }

    // ===================== Effects helpers (respect settings.particles / settings.sounds) =====================

    private void spawn(Location l, Particle p, int count, double dx, double dy, double dz, double speed) {
        if (plugin.getConfig().getBoolean("settings.particles", true)) l.getWorld().spawnParticle(p, l, count, dx, dy, dz, speed);
    }

    private void spawn(Location l, Particle p, int count, double dx, double dy, double dz, double speed, Object data) {
        if (plugin.getConfig().getBoolean("settings.particles", true)) l.getWorld().spawnParticle(p, l, count, dx, dy, dz, speed, data);
    }

    private void play(Location l, Sound s, float vol, float pitch) {
        if (plugin.getConfig().getBoolean("settings.sounds", true)) l.getWorld().playSound(l, s, vol, pitch);
    }

    private void ring(Location c, double radius, Particle particle) {
        for (int i = 0; i < 40; i++) {
            double a = Math.PI * 2 * i / 40;
            spawn(c.clone().add(Math.cos(a) * radius, 0.2, Math.sin(a) * radius), particle, 1, 0, 0, 0, 0);
        }
    }

    private void sphere(Location c, double radius, Particle particle, int count) {
        Random r = new Random();
        for (int i = 0; i < count; i++) {
            Vector v = new Vector(r.nextGaussian(), r.nextGaussian(), r.nextGaussian());
            if (v.lengthSquared() < 0.0001) continue;
            spawn(c.clone().add(v.normalize().multiply(radius)), particle, 1, 0, 0, 0, 0);
        }
    }

    // ===================== Targeting / damage helpers =====================

    private void dealDamage(Player p, LivingEntity e, double amount) {
        if (amount <= 0) return;
        inAbilityDamage.add(p.getUniqueId());
        try {
            e.damage(amount, p);
        } finally {
            inAbilityDamage.remove(p.getUniqueId());
        }
    }

    private boolean isEnemy(Player p, LivingEntity e) {
        if (e.equals(p) || e instanceof ArmorStand || e.isDead()) return false;
        if (e instanceof Player o) {
            if (!plugin.getConfig().getBoolean("settings.affect-players", true)) return false;
            if (trust.isTrusted(p, o)) return false;
            return o.getGameMode() != GameMode.SPECTATOR && o.getGameMode() != GameMode.CREATIVE;
        }
        return plugin.getConfig().getBoolean("settings.affect-mobs", true);
    }

    private List<LivingEntity> enemies(Player p, Location c, double r) {
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity e : c.getWorld().getNearbyLivingEntities(c, r)) if (isEnemy(p, e)) out.add(e);
        return out;
    }

    private List<Player> allies(Player p, double r) {
        List<Player> out = new ArrayList<>();
        out.add(p);
        for (LivingEntity e : p.getWorld().getNearbyLivingEntities(p.getLocation(), r)) {
            if (e instanceof Player o && !o.equals(p) && trust.isTrusted(p, o)) out.add(o);
        }
        return out;
    }

    private LivingEntity pickTarget(Player p, double range) {
        Entity te = p.getTargetEntity((int) range);
        if (te instanceof LivingEntity le && isEnemy(p, le)) return le;
        LivingEntity best = null;
        double bd = Double.MAX_VALUE;
        for (LivingEntity e : enemies(p, p.getLocation(), range)) {
            double d = e.getLocation().distanceSquared(p.getLocation());
            if (d < bd) { bd = d; best = e; }
        }
        return best;
    }

    /** Where the player is looking: top of the targeted block, or a point in the air. */
    private Location targetPoint(Player p, double range, double yOffset) {
        Block b = p.getTargetBlockExact((int) range);
        if (b != null) return b.getLocation().add(0.5, 1 + yOffset, 0.5);
        return p.getEyeLocation().add(p.getLocation().getDirection().multiply(range / 2));
    }

    private void fail(Player p, String msg) {
        p.sendActionBar(Component.text(msg, NamedTextColor.RED));
    }

    private void knockAway(Location from, LivingEntity e, double strength, double up) {
        Vector v = e.getLocation().toVector().subtract(from.toVector()).setY(0);
        if (v.lengthSquared() < 0.0001) v = new Vector(0.01, 0, 0);
        e.setVelocity(v.normalize().multiply(strength).setY(up));
    }

    private void setNoFall(Player p, long ms) {
        noFallUntil.put(p.getUniqueId(), System.currentTimeMillis() + ms);
    }

    // ===================== EMINENCE: King's Command =====================

    private boolean eminence(Player p, MaceType t) {
        final double radius = n(t, "radius", 8);
        final int duration = secTicks(t, "duration-seconds", 8);
        Location c = p.getLocation();
        spawn(c, Particle.EXPLOSION, 1, 0, 0, 0, 0);
        play(c, Sound.ITEM_MACE_SMASH_GROUND, 1.2f, 0.8f);
        ring(c, radius / 2, Particle.CRIT);
        ring(c, radius, Particle.CRIT);

        AttributeInstance kb = p.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (kb != null) {
            kb.removeModifier(kingsKey);
            kb.addModifier(new AttributeModifier(kingsKey, n(t, "knockback-reduction", 0.75), AttributeModifier.Operation.ADD_NUMBER));
        }

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks += 2;
                if (!p.isOnline() || ticks > duration) {
                    AttributeInstance a = p.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
                    if (a != null) a.removeModifier(kingsKey);
                    cancel();
                    return;
                }
                for (LivingEntity e : enemies(p, p.getLocation(), radius)) {
                    if (e instanceof Player ep) ep.setSprinting(false);
                    if (ticks % 20 == 0) spawn(e.getLocation().add(0, 0.2, 0), Particle.CRIT, 4, 0.3, 0.1, 0.3, 0);
                }
            }
        }.runTaskTimer(plugin, 2L, 2L);
        return true;
    }

    // ===================== IMPERIUM: Imperial Collapse =====================

    private boolean imperium(Player p, MaceType t, double dmg) {
        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() > 0) dir.normalize().multiply(0.5);
        p.setVelocity(new Vector(dir.getX(), n(t, "leap-height", 1.5), dir.getZ()));
        setNoFall(p, 8000);
        play(p.getLocation(), Sound.ENTITY_BREEZE_JUMP, 1f, 0.8f);

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks++;
                if (!p.isOnline() || p.isDead() || ticks > 100) { cancel(); return; }
                if (ticks > 8 && p.isOnGround()) {
                    cancel();
                    collapse(p, t, dmg);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
        return true;
    }

    private void collapse(Player p, MaceType t, double dmg) {
        Location center = p.getLocation();
        play(center, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.5f, 0.7f);
        final int rings = (int) n(t, "ring-count", 4);
        final double spacing = n(t, "ring-spacing", 2);
        final double pull = n(t, "pull-strength", 0.7);
        final int slow = secTicks(t, "slow-seconds", 2);
        Set<UUID> damaged = new HashSet<>();
        for (int i = 0; i < rings; i++) {
            final double radius = spacing + i * spacing;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                ring(center, radius, Particle.LARGE_SMOKE);
                ring(center, radius - 0.5, Particle.CRIT);
                for (LivingEntity e : enemies(p, center, radius)) {
                    if (damaged.add(e.getUniqueId())) dealDamage(p, e, dmg);
                    e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slow, 2));
                    Vector toCenter = center.toVector().subtract(e.getLocation().toVector()).setY(0.1);
                    if (toCenter.lengthSquared() > 0.01) e.setVelocity(toCenter.normalize().multiply(pull).setY(0.15));
                }
            }, i * 3L);
        }
    }

    // ===================== SOVEREIGNTY: Crownfall =====================

    private boolean sovereignty(Player p, MaceType t) {
        final double radius = n(t, "radius", 10);
        final int duration = secTicks(t, "duration-seconds", 10);
        play(p.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 1.2f, 0.6f);
        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (!p.isOnline() || ticks > duration) { cancel(); return; }
                if (ticks % 20 == 0) ring(p.getLocation(), radius, Particle.END_ROD);
                for (LivingEntity e : enemies(p, p.getLocation(), radius)) {
                    for (PotionEffectType type : List.of(PotionEffectType.SPEED, PotionEffectType.JUMP_BOOST, PotionEffectType.ABSORPTION)) {
                        PotionEffect pe = e.getPotionEffect(type);
                        if (pe != null) {
                            e.removePotionEffect(type);
                            p.addPotionEffect(new PotionEffect(type, Math.min(pe.getDuration(), 600), pe.getAmplifier()));
                        }
                    }
                    if (e.getAbsorptionAmount() > 0) e.setAbsorptionAmount(0);
                }
                ticks += 5;
            }
        }.runTaskTimer(plugin, 0L, 5L);
        return true;
    }

    // ===================== OBLIVION: Void Collapse =====================

    private boolean oblivion(Player p, MaceType t, double dmg) {
        final Location c = targetPoint(p, n(t, "range", 15), 1);
        final double radius = n(t, "radius", 7);
        final int duration = secTicks(t, "duration-seconds", 6);
        final double pull = n(t, "pull-strength", 0.25);
        final double projSlow = n(t, "projectile-slow", 0.55);
        final double launch = n(t, "launch-strength", 2.0);
        Set<UUID> marked = new HashSet<>();
        play(c, Sound.ENTITY_ENDER_DRAGON_GROWL, 1f, 0.5f);

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks += 2;
                sphere(c, radius, Particle.PORTAL, 30);
                spawn(c, Particle.SQUID_INK, 6, 0.6, 0.6, 0.6, 0.02);
                for (LivingEntity e : enemies(p, c, radius)) {
                    if (e instanceof Player ep) marked.add(ep.getUniqueId());
                    Vector toC = c.toVector().subtract(e.getEyeLocation().toVector());
                    if (toC.lengthSquared() > 0.5) e.setVelocity(e.getVelocity().add(toC.normalize().multiply(pull)));
                }
                for (Entity en : c.getWorld().getNearbyEntities(c, radius * 2, radius * 2, radius * 2)) {
                    if (en instanceof Projectile pr && pr.getShooter() instanceof Player sh && marked.contains(sh.getUniqueId())) {
                        pr.setVelocity(pr.getVelocity().multiply(projSlow));
                    }
                }
                if (ticks >= duration) {
                    cancel();
                    spawn(c, Particle.EXPLOSION_EMITTER, 2, 0, 0, 0, 0);
                    play(c, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.6f);
                    for (LivingEntity e : enemies(p, c, radius + 2)) {
                        dealDamage(p, e, dmg);
                        knockAway(c, e, launch, 0.7);
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 2L);
        return true;
    }

    // ===================== EXTINCTION: Last Species =====================

    private boolean extinction(Player p, MaceType t) {
        LivingEntity target = pickTarget(p, n(t, "range", 15));
        if (target == null) { fail(p, "No enemy in range."); return false; }
        final int duration = secTicks(t, "duration-seconds", 8);
        final double refund = n(t, "cooldown-refund", 0.5);
        final int weakTicks = secTicks(t, "weakness-seconds", 10);
        extinctionTarget.put(p.getUniqueId(), target.getUniqueId());
        extinctionUntil.put(p.getUniqueId(), System.currentTimeMillis() + duration * 50L);
        target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, duration, 0));
        play(target.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.6f, 1.6f);
        p.sendActionBar(Component.text("Marked " + target.getName() + " for extinction.", NamedTextColor.DARK_GREEN));

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks += 5;
                spawn(target.getLocation().add(0, 2.3, 0), Particle.SOUL_FIRE_FLAME, 2, 0.1, 0.1, 0.1, 0);
                boolean dead = target.isDead() || !target.isValid();
                if (dead || ticks >= duration || !p.isOnline()) {
                    cancel();
                    extinctionUntil.remove(p.getUniqueId());
                    extinctionTarget.remove(p.getUniqueId());
                    if (!p.isOnline()) return;
                    if (dead) {
                        if (p.equals(target.getKiller())) {
                            mm.refund(p.getUniqueId(), t, refund);
                            p.sendActionBar(Component.text("Extinct. Cooldown reduced.", NamedTextColor.GREEN));
                        }
                    } else {
                        p.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, weakTicks, 0));
                        p.sendActionBar(Component.text("They survived. You are weakened.", NamedTextColor.RED));
                    }
                }
            }
        }.runTaskTimer(plugin, 5L, 5L);
        return true;
    }

    // ===================== ANNIHILATION: Zero Hour =====================

    private boolean annihilation(Player p, MaceType t, double dmg) {
        int c = charges.getOrDefault(p.getUniqueId(), 0);
        charges.remove(p.getUniqueId());
        double radius = n(t, "base-radius", 3) + c * n(t, "radius-per-charge", 0.8);
        double power = dmg * (1 + c * n(t, "damage-per-charge", 0.6));
        explode(p, p.getLocation(), radius, power);
        if (c >= (int) n(t, "max-charges", 5)) {
            final double r2 = n(t, "second-explosion-radius", 8);
            final double d2 = dmg * n(t, "second-explosion-damage-multiplier", 5);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline()) explode(p, p.getLocation(), r2, d2);
            }, secTicks(t, "second-explosion-delay-seconds", 1));
        }
        return true;
    }

    private void explode(Player p, Location loc, double radius, double damage) {
        spawn(loc, Particle.EXPLOSION_EMITTER, 1, 0, 0, 0, 0);
        spawn(loc, Particle.FLAME, 60, radius / 3, 0.5, radius / 3, 0.05);
        play(loc, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.8f);
        for (LivingEntity e : enemies(p, loc, radius)) {
            dealDamage(p, e, damage);
            knockAway(loc, e, 1.2 + radius / 10, 0.5);
        }
    }

    // ===================== ZENITH: Apex Dive =====================

    private boolean zenith(Player p, MaceType t, double dmg) {
        final int height = (int) n(t, "height", 20);
        final int delay = secTicks(t, "delay-seconds", 2);
        final double radius = n(t, "radius", 6);
        final double launch = n(t, "launch-strength", 1.1);
        final int slowFall = secTicks(t, "slow-falling-seconds", 5);

        Location base = p.getLocation();
        int up = 0;
        for (int i = 1; i <= height; i++) {
            if (base.clone().add(0, i, 0).getBlock().isPassable() && base.clone().add(0, i + 1, 0).getBlock().isPassable()) up = i;
            else break;
        }
        if (up < 4) { fail(p, "Not enough room above you."); return false; }
        spawn(base.clone().add(0, 1, 0), Particle.CLOUD, 30, 0.3, 0.5, 0.3, 0.05);
        p.teleport(base.clone().add(0, up, 0));
        setNoFall(p, 15000);
        p.setGravity(false);
        p.setVelocity(new Vector(0, 0, 0));
        play(p.getLocation(), Sound.ENTITY_BREEZE_WIND_BURST, 1f, 1.2f);

        new BukkitRunnable() {
            int ticks = 0;
            boolean diving = false;

            @Override
            public void run() {
                ticks++;
                if (!p.isOnline() || p.isDead() || ticks > delay + 160) {
                    p.setGravity(true);
                    cancel();
                    return;
                }
                p.setFallDistance(0);
                if (!diving) {
                    p.setVelocity(new Vector(0, 0, 0));
                    if (ticks >= delay) {
                        diving = true;
                        p.setGravity(true);
                        p.setVelocity(new Vector(0, -3, 0));
                        play(p.getLocation(), Sound.ENTITY_BREEZE_JUMP, 1f, 0.5f);
                    }
                } else {
                    p.setVelocity(new Vector(p.getVelocity().getX(), Math.min(p.getVelocity().getY(), -2.5), p.getVelocity().getZ()));
                    spawn(p.getLocation(), Particle.CLOUD, 4, 0.2, 0.2, 0.2, 0.01);
                    if (p.isOnGround() && ticks > delay + 2) {
                        cancel();
                        p.setGravity(true);
                        Location l = p.getLocation();
                        spawn(l, Particle.EXPLOSION, 1, 0, 0, 0, 0);
                        play(l, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.5f, 1f);
                        ring(l, radius / 2, Particle.CLOUD);
                        ring(l, radius, Particle.CLOUD);
                        for (LivingEntity e : enemies(p, l, radius)) {
                            dealDamage(p, e, dmg);
                            knockAway(l, e, 0.9, launch);
                        }
                        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, slowFall, 0));
                    }
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
        return true;
    }

    // ===================== ETERNITY: Time Lock =====================

    private boolean eternity(Player p, MaceType t) {
        final Location c = p.getLocation().clone();
        final double radius = n(t, "radius", 8);
        final int duration = secTicks(t, "duration-seconds", 8);
        final int slowAmp = amp(t, "slowness-level", 3);
        final double projSlow = n(t, "projectile-slow", 0.15);
        final long extension = (long) n(t, "cooldown-extension-ms", 250);
        play(c, Sound.BLOCK_BELL_RESONATE, 1.5f, 0.5f);
        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks += 2;
                if (ticks > duration) { cancel(); return; }
                if (ticks % 6 == 0) {
                    ring(c, radius, Particle.END_ROD);
                    sphere(c.clone().add(0, 1.5, 0), radius, Particle.ENCHANT, 15);
                }
                for (LivingEntity e : enemies(p, c, radius)) {
                    e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 10, slowAmp));
                    if (ticks % 10 == 0 && e instanceof Player ep) mm.extendCooldowns(ep.getUniqueId(), extension);
                }
                for (Entity en : c.getWorld().getNearbyEntities(c, radius, radius, radius)) {
                    if (!(en instanceof Projectile pr)) continue;
                    if (pr.getShooter() instanceof Player sh && (sh.equals(p) || trust.isTrusted(p, sh))) continue;
                    pr.setVelocity(pr.getVelocity().multiply(projSlow));
                }
            }
        }.runTaskTimer(plugin, 0L, 2L);
        return true;
    }

    // ===================== GENESIS: World Seed =====================

    private boolean genesis(Player p, MaceType t, double dmg) {
        final double radius = n(t, "radius", 8);
        final int fuse = secTicks(t, "fuse-seconds", 5);
        final double heal = n(t, "heal", 8);
        final double knock = n(t, "knockback", 1.3);
        final Location pl = targetPoint(p, n(t, "range", 20), 0);
        BlockDisplay crystal = pl.getWorld().spawn(pl.clone().add(-0.25, 0, -0.25), BlockDisplay.class, d -> {
            d.setBlock(Material.AMETHYST_CLUSTER.createBlockData());
            d.setGlowing(true);
            d.setGlowColorOverride(Color.LIME);
            d.setPersistent(false);
        });
        play(pl, Sound.BLOCK_AMETHYST_CLUSTER_PLACE, 1.2f, 0.7f);

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks += 2;
                spawn(pl.clone().add(0, 0.7, 0), Particle.HAPPY_VILLAGER, 3, 0.3, 0.4, 0.3, 0);
                if (ticks < fuse) return;
                cancel();
                crystal.remove();
                spawn(pl, Particle.EXPLOSION_EMITTER, 1, 0, 0, 0, 0);
                ring(pl, radius / 2, Particle.HAPPY_VILLAGER);
                ring(pl, radius, Particle.HAPPY_VILLAGER);
                play(pl, Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1.5f, 0.6f);
                for (LivingEntity e : pl.getWorld().getNearbyLivingEntities(pl, radius)) {
                    if (e instanceof ArmorStand) continue;
                    boolean ally = e.equals(p) || (e instanceof Player ep && trust.isTrusted(p, ep));
                    if (ally) {
                        double max = e.getAttribute(Attribute.MAX_HEALTH).getValue();
                        e.setHealth(Math.min(max, e.getHealth() + heal));
                        spawn(e.getLocation().add(0, 1.5, 0), Particle.HEART, 5, 0.3, 0.3, 0.3, 0);
                    } else if (isEnemy(p, e)) {
                        dealDamage(p, e, dmg);
                    } else continue;
                    knockAway(pl, e, knock, 0.5);
                }
            }
        }.runTaskTimer(plugin, 2L, 2L);
        return true;
    }

    // ===================== JUDGMENT: Final Sentence =====================

    private boolean judgment(Player p, MaceType t, double dmg) {
        LivingEntity target = pickTarget(p, n(t, "range", 25));
        if (target == null) { fail(p, "No one to condemn."); return false; }
        final int maxUp = (int) n(t, "height", 6);
        Location tl = target.getLocation();
        int up = 0;
        for (int i = 1; i <= maxUp; i++) {
            if (tl.clone().add(0, i, 0).getBlock().isPassable() && tl.clone().add(0, i + 1, 0).getBlock().isPassable()) up = i;
            else break;
        }
        if (up < 3) { fail(p, "No room to strike from above."); return false; }
        spawn(p.getLocation().add(0, 1, 0), Particle.CLOUD, 20, 0.3, 0.5, 0.3, 0.03);
        p.teleport(tl.clone().add(0, up, 0));
        setNoFall(p, 10000);
        p.setGravity(false);
        p.setVelocity(new Vector(0, 0, 0));
        play(target.getLocation(), Sound.BLOCK_BELL_USE, 1.5f, 0.5f);
        target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 60, 0));

        new BukkitRunnable() {
            int ticks = 0;
            boolean slammed = false;

            @Override
            public void run() {
                ticks++;
                if (!p.isOnline() || p.isDead() || ticks > 80) { p.setGravity(true); cancel(); return; }
                p.setFallDistance(0);
                if (ticks < 8) { p.setVelocity(new Vector(0, 0, 0)); return; }
                if (ticks == 8) {
                    p.setGravity(true);
                    p.setVelocity(new Vector(0, -2.8, 0));
                    return;
                }
                if (!slammed && p.isOnGround()) {
                    slammed = true;
                    cancel();
                    Location l = p.getLocation();
                    spawn(l, Particle.EXPLOSION, 1, 0, 0, 0, 0);
                    play(l, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.5f, 0.9f);
                    if (!target.isDead() && target.getLocation().distance(l) <= 4.5) dealDamage(p, target, dmg);
                    Bukkit.getScheduler().runTaskLater(plugin, () -> verdict(p, t, target), 2L);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
        return true;
    }

    private void verdict(Player p, MaceType t, LivingEntity target) {
        if (target.isDead() || !target.isValid()) {
            mm.refund(p.getUniqueId(), t, n(t, "cooldown-refund", 0.5));
            if (p.isOnline()) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, secTicks(t, "strength-seconds", 10), amp(t, "strength-level", 2)));
                p.sendActionBar(Component.text("Guilty. Cooldown reduced.", NamedTextColor.GREEN));
            }
        } else {
            int stun = secTicks(t, "stun-seconds", 2);
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, stun, 6));
            target.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, stun, 128));
            target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, secTicks(t, "weakness-seconds", 10), 1));
            spawn(target.getLocation().add(0, 1, 0), Particle.CRIT, 30, 0.4, 0.6, 0.4, 0.2);
        }
    }

    // ===================== CATACLYSM: Meteor Rain =====================

    private boolean cataclysm(Player p, MaceType t, double dmg) {
        final Location center = targetPoint(p, n(t, "range", 30), 0);
        final double radius = n(t, "radius", 6);
        final int duration = secTicks(t, "duration-seconds", 5);
        final double hitRadius = n(t, "impact-radius", 2.5);
        final int fire = secTicks(t, "fire-seconds", 3);
        final int interval = secTicks(t, "impact-interval-seconds", 0.2);
        final Random rnd = new Random();
        play(center, Sound.ENTITY_BLAZE_SHOOT, 1.5f, 0.5f);

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks += interval;
                if (ticks > duration) { cancel(); return; }
                if (ticks == interval || ticks % 20 == 0) ring(center, radius, Particle.FLAME);
                double a = rnd.nextDouble() * Math.PI * 2;
                double d = Math.sqrt(rnd.nextDouble()) * radius;
                Location impact = center.clone().add(Math.cos(a) * d, 0, Math.sin(a) * d);
                for (double y = 12; y > 0; y -= 1.5) {
                    spawn(impact.clone().add(0, y, 0), Particle.FLAME, 2, 0.1, 0.1, 0.1, 0);
                    spawn(impact.clone().add(0, y, 0), Particle.LARGE_SMOKE, 1, 0.1, 0.1, 0.1, 0);
                }
                spawn(impact, Particle.EXPLOSION, 1, 0, 0, 0, 0);
                play(impact, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.2f);
                for (LivingEntity e : enemies(p, impact, hitRadius)) {
                    dealDamage(p, e, dmg);
                    e.setFireTicks(fire);
                }
            }
        }.runTaskTimer(plugin, 0L, interval);
        return true;
    }

    // ===================== TEMPEST: Thunder Crown =====================

    private boolean tempest(Player p, MaceType t, double dmg) {
        final double radius = n(t, "radius", 12);
        final int duration = secTicks(t, "duration-seconds", 8);
        final int pulse = secTicks(t, "pulse-interval-seconds", 1.2);
        final int strikes = (int) n(t, "strikes-per-pulse", 2);
        final int stun = secTicks(t, "stun-seconds", 1);
        final Random rnd = new Random();
        play(p.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1f, 1.4f);
        new BukkitRunnable() {
            int ticks = 0;
            int lastStrike = -100000;

            @Override
            public void run() {
                ticks += 4;
                if (!p.isOnline() || ticks > duration) { cancel(); return; }
                if (ticks % 20 == 0) ring(p.getLocation(), radius, Particle.ELECTRIC_SPARK);
                if (ticks - lastStrike < pulse) return;
                lastStrike = ticks;
                List<LivingEntity> list = enemies(p, p.getLocation(), radius);
                Collections.shuffle(list, rnd);
                for (int i = 0; i < Math.min(strikes, list.size()); i++) {
                    LivingEntity e = list.get(i);
                    e.getWorld().strikeLightningEffect(e.getLocation());
                    dealDamage(p, e, dmg);
                    e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, stun, 3));
                }
            }
        }.runTaskTimer(plugin, 0L, 4L);
        return true;
    }

    // ===================== REQUIEM: Soul Harvest =====================

    private boolean requiem(Player p, MaceType t, double dmg) {
        final double radius = n(t, "radius", 8);
        final int duration = secTicks(t, "duration-seconds", 6);
        final double healPer = n(t, "heal-per-enemy", 1);
        final double maxHeal = n(t, "max-heal", 3);
        play(p.getLocation(), Sound.ENTITY_WARDEN_HEARTBEAT, 1.5f, 0.7f);
        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks += 20;
                if (!p.isOnline() || ticks > duration) { cancel(); return; }
                ring(p.getLocation(), radius, Particle.SOUL);
                int drained = 0;
                for (LivingEntity e : enemies(p, p.getLocation(), radius)) {
                    dealDamage(p, e, dmg);
                    spawn(e.getLocation().add(0, 1, 0), Particle.SCULK_SOUL, 6, 0.3, 0.5, 0.3, 0.02);
                    drained++;
                }
                if (drained > 0) {
                    double max = p.getAttribute(Attribute.MAX_HEALTH).getValue();
                    p.setHealth(Math.min(max, p.getHealth() + Math.min(maxHeal, drained * healPer)));
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
        return true;
    }

    // ===================== DOMINION: Chains of Command =====================

    private boolean dominion(Player p, MaceType t, double dmg) {
        final double radius = n(t, "radius", 12);
        final double pullFactor = n(t, "pull-strength", 0.18);
        final int root = secTicks(t, "root-seconds", 2);
        List<LivingEntity> list = enemies(p, p.getLocation(), radius);
        if (list.isEmpty()) { fail(p, "No enemies in range."); return false; }
        play(p.getLocation(), Sound.BLOCK_CHAIN_PLACE, 1.5f, 0.6f);
        for (LivingEntity e : list) {
            Vector to = p.getLocation().toVector().subtract(e.getLocation().toVector());
            double dist = to.length();
            if (dist > 0.5) {
                Vector nrm = to.clone().normalize();
                for (double d = 0; d < dist; d += 0.7) {
                    spawn(e.getLocation().add(0, 1, 0).add(nrm.clone().multiply(d)), Particle.CRIT, 1, 0, 0, 0, 0);
                }
                e.setVelocity(nrm.multiply(Math.min(2.0, 0.4 + dist * pullFactor)).setY(0.25));
            }
            dealDamage(p, e, dmg);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (LivingEntity e : list) {
                if (e.isDead() || !e.isValid()) continue;
                e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, root, 6));
                e.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, root, 128));
                spawn(e.getLocation().add(0, 1, 0), Particle.CRIT, 15, 0.3, 0.6, 0.3, 0.1);
            }
        }, 12L);
        return true;
    }

    // ===================== ABSOLUTION: Sanctuary =====================

    private boolean absolution(Player p, MaceType t) {
        final Location c = p.getLocation().clone();
        final double radius = n(t, "radius", 6);
        final int duration = secTicks(t, "duration-seconds", 8);
        final int regen = amp(t, "regen-level", 2);
        final int resist = amp(t, "resistance-level", 1);
        play(c, Sound.BLOCK_BEACON_ACTIVATE, 1.5f, 1.4f);
        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks += 10;
                if (ticks > duration) { cancel(); return; }
                ring(c, radius, Particle.END_ROD);
                for (LivingEntity e : c.getWorld().getNearbyLivingEntities(c, radius)) {
                    if (e instanceof ArmorStand) continue;
                    if (e instanceof Player ep && (ep.equals(p) || trust.isTrusted(p, ep))) {
                        for (PotionEffectType type : NEGATIVE) ep.removePotionEffect(type);
                        ep.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 40, regen));
                        ep.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 40, resist));
                        if (ticks % 40 == 0) spawn(ep.getLocation().add(0, 1.8, 0), Particle.HEART, 3, 0.3, 0.2, 0.3, 0);
                    } else if (isEnemy(p, e)) {
                        knockAway(c, e, 0.45, 0.1);
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 10L);
        return true;
    }

    // ===================== TECTONIC: Fault Line =====================

    private boolean tectonic(Player p, MaceType t, double dmg) {
        Vector flat = p.getLocation().getDirection().setY(0);
        if (flat.lengthSquared() < 0.0001) flat = new Vector(0, 0, 1);
        final Vector dir = flat.normalize();
        final Location start = p.getLocation().clone();
        final int steps = (int) Math.max(1, n(t, "length", 23) / 1.3);
        final double width = n(t, "width", 2.2);
        final double launch = n(t, "launch-strength", 0.9);
        final int slow = secTicks(t, "slow-seconds", 2);
        final Set<UUID> hit = new HashSet<>();
        play(start, Sound.ITEM_MACE_SMASH_GROUND, 1.3f, 0.7f);

        new BukkitRunnable() {
            int step = 0;

            @Override
            public void run() {
                step++;
                if (step > steps) { cancel(); return; }
                Location l = start.clone().add(dir.clone().multiply(step * 1.3));
                Block g = l.getBlock();
                int tries = 0;
                while (g.isPassable() && tries < 4) { g = g.getRelative(0, -1, 0); tries++; }
                while (!g.getRelative(0, 1, 0).isPassable() && tries < 8) { g = g.getRelative(0, 1, 0); tries++; }
                Location top = g.getLocation().add(0.5, 1, 0.5);
                BlockData bd = g.getType().isAir() ? Material.STONE.createBlockData() : g.getBlockData();
                spawn(top, Particle.BLOCK, 25, 0.5, 0.2, 0.5, 0, bd);
                play(top, Sound.BLOCK_STONE_BREAK, 1f, 0.7f);
                for (LivingEntity e : enemies(p, top, width)) {
                    if (hit.add(e.getUniqueId())) {
                        dealDamage(p, e, dmg);
                        e.setVelocity(new Vector(0, launch, 0));
                        e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slow, 1));
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
        return true;
    }

    // ===================== PESTILENCE: Plague Cloud =====================

    private boolean pestilence(Player p, MaceType t) {
        final Location c = targetPoint(p, n(t, "range", 20), 0.5);
        final double radius = n(t, "radius", 5);
        final int duration = secTicks(t, "duration-seconds", 6);
        final int poison = amp(t, "poison-level", 2);
        final int wither = amp(t, "wither-level", 1);
        play(c, Sound.ENTITY_SPLASH_POTION_BREAK, 1.2f, 0.6f);
        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks += 10;
                if (ticks > duration) { cancel(); return; }
                sphere(c, radius * 0.8, Particle.SNEEZE, 20);
                spawn(c, Particle.SPORE_BLOSSOM_AIR, 20, radius / 2, radius / 3, radius / 2, 0);
                for (LivingEntity e : enemies(p, c, radius)) {
                    e.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 60, poison));
                    e.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 40, wither));
                }
            }
        }.runTaskTimer(plugin, 0L, 10L);
        return true;
    }

    // ===================== MAELSTROM: Whirlpool =====================

    private boolean maelstrom(Player p, MaceType t, double dmg) {
        final Location c = targetPoint(p, n(t, "range", 20), 0.2);
        final double radius = n(t, "radius", 7);
        final int duration = secTicks(t, "duration-seconds", 5);
        final double spin = n(t, "spin-strength", 0.7);
        play(c, Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED, 1.5f, 0.6f);
        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks += 2;
                if (ticks > duration) { cancel(); return; }
                for (int h = 0; h < 6; h++) {
                    double a = ticks * 0.35 + h * 0.9;
                    double rr = 1 + h * (radius - 1) / 6.0;
                    spawn(c.clone().add(Math.cos(a) * rr, h * 0.5, Math.sin(a) * rr), Particle.CLOUD, 1, 0, 0, 0, 0);
                    spawn(c.clone().add(Math.cos(a + Math.PI) * rr, h * 0.5, Math.sin(a + Math.PI) * rr), Particle.SPLASH, 3, 0.1, 0.1, 0.1, 0);
                }
                for (LivingEntity e : enemies(p, c, radius)) {
                    Vector rel = e.getLocation().toVector().subtract(c.toVector()).setY(0);
                    if (rel.lengthSquared() < 0.01) rel = new Vector(1, 0, 0);
                    Vector tang = new Vector(-rel.getZ(), 0, rel.getX()).normalize().multiply(spin);
                    Vector in = rel.clone().normalize().multiply(-0.12);
                    e.setVelocity(tang.add(in).setY(0.18));
                    if (ticks % 20 == 0) dealDamage(p, e, dmg);
                }
            }
        }.runTaskTimer(plugin, 0L, 2L);
        return true;
    }

    // ===================== GLACIER: Absolute Zero =====================

    private boolean glacier(Player p, MaceType t, double dmg) {
        final double radius = n(t, "radius", 8);
        final int freeze = secTicks(t, "freeze-seconds", 3);
        final int slowAmp = amp(t, "slowness-level", 5);
        Location c = p.getLocation();
        play(c, Sound.BLOCK_GLASS_BREAK, 1.5f, 0.5f);
        ring(c, radius / 2, Particle.SNOWFLAKE);
        ring(c, radius, Particle.SNOWFLAKE);
        for (LivingEntity e : enemies(p, c, radius)) {
            dealDamage(p, e, dmg);
            e.setFreezeTicks(Math.max(e.getMaxFreezeTicks(), freeze));
            e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, freeze, slowAmp));
            spawn(e.getLocation().add(0, 1, 0), Particle.SNOWFLAKE, 30, 0.4, 0.8, 0.4, 0.02);
        }
        return true;
    }

    // ===================== PHANTOM: Spectral Step =====================

    private boolean phantom(Player p, MaceType t) {
        final int dur = secTicks(t, "duration-seconds", 6);
        p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, dur, 0));
        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, dur, amp(t, "speed-level", 3)));
        p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, dur, amp(t, "strength-level", 2)));
        spawn(p.getLocation().add(0, 1, 0), Particle.SOUL, 40, 0.4, 0.8, 0.4, 0.05);
        play(p.getLocation(), Sound.ENTITY_PHANTOM_AMBIENT, 1.2f, 1.4f);
        return true;
    }

    // ===================== RETRIBUTION: Reckoning =====================

    private boolean retribution(Player p, MaceType t) {
        final UUID id = p.getUniqueId();
        final int duration = secTicks(t, "duration-seconds", 8);
        final double radius = n(t, "radius", 7);
        final double mult = n(t, "release-multiplier", 1.0);
        final double cap = n(t, "max-release-damage", 20);
        final Reckoning r = new Reckoning(System.currentTimeMillis() + duration * 50L);
        reckoning.put(id, r);
        play(p.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1.2f, 0.8f);

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks += 5;
                if (!p.isOnline()) { reckoning.remove(id); cancel(); return; }
                spawn(p.getLocation().add(0, 1, 0), Particle.CRIT, 4, 0.4, 0.8, 0.4, 0.1);
                if (ticks < duration) return;
                cancel();
                reckoning.remove(id);
                double release = Math.min(cap, r.stored * mult);
                Location l = p.getLocation();
                spawn(l, Particle.EXPLOSION, 1, 0, 0, 0, 0);
                ring(l, radius, Particle.CRIT);
                play(l, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.5f, 0.8f);
                if (release <= 0) return;
                p.sendActionBar(Component.text("Reckoning: " + String.format("%.1f", release) + " damage released.", NamedTextColor.RED));
                for (LivingEntity e : enemies(p, l, radius)) {
                    dealDamage(p, e, release);
                    knockAway(l, e, 1.4, 0.5);
                }
            }
        }.runTaskTimer(plugin, 5L, 5L);
        return true;
    }

    // ===================== PANDEMONIUM: Chaos Theory =====================

    private boolean pandemonium(Player p, MaceType t) {
        final double radius = n(t, "radius", 10);
        List<LivingEntity> list = enemies(p, p.getLocation(), radius);
        if (list.isEmpty()) { fail(p, "No enemies in range."); return false; }
        final int nausea = secTicks(t, "nausea-seconds", 4);
        final int blind = secTicks(t, "blindness-seconds", 2);
        for (LivingEntity e : list) {
            e.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, nausea, 0));
            e.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, blind, 0));
        }
        int max = (int) n(t, "max-swaps", 6);
        if (list.size() >= 2) {
            List<LivingEntity> group = new ArrayList<>(list.subList(0, Math.min(max, list.size())));
            Collections.shuffle(group);
            List<Location> spots = new ArrayList<>();
            for (LivingEntity e : group) spots.add(e.getLocation());
            for (int i = 0; i < group.size(); i++) {
                LivingEntity e = group.get(i);
                Location dest = spots.get((i + 1) % group.size()).clone();
                dest.setYaw(e.getLocation().getYaw());
                dest.setPitch(e.getLocation().getPitch());
                spawn(e.getLocation().add(0, 1, 0), Particle.PORTAL, 30, 0.3, 0.6, 0.3, 0.5);
                e.teleport(dest);
            }
        }
        play(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.2f, 0.5f);
        return true;
    }

    // ===================== VALOR: Rally =====================

    private boolean valor(Player p, MaceType t) {
        final double radius = n(t, "radius", 12);
        final int dur = secTicks(t, "duration-seconds", 10);
        final int str = amp(t, "strength-level", 1);
        final int spd = amp(t, "speed-level", 1);
        final int abs = amp(t, "absorption-level", 2);
        for (Player a : allies(p, radius)) {
            a.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, dur, str));
            a.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, dur, spd));
            a.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, dur, abs));
            spawn(a.getLocation().add(0, 1, 0), Particle.TOTEM_OF_UNDYING, 25, 0.4, 0.8, 0.4, 0.2);
        }
        play(p.getLocation(), Sound.EVENT_RAID_HORN, 1.2f, 1.2f);
        return true;
    }

    // ===================== INFERNO: Pyre =====================

    private boolean inferno(Player p, MaceType t, double dmg) {
        final Location c = p.getLocation().clone();
        final double radius = n(t, "radius", 5);
        final int duration = secTicks(t, "duration-seconds", 6);
        final int fire = secTicks(t, "fire-seconds", 2);
        final int spd = amp(t, "self-speed-level", 2);
        play(c, Sound.ITEM_FIRECHARGE_USE, 1.5f, 0.6f);
        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks += 10;
                if (ticks > duration) { cancel(); return; }
                ring(c, radius, Particle.FLAME);
                spawn(c.clone().add(0, 0.2, 0), Particle.FLAME, 25, radius / 2, 0.1, radius / 2, 0.02);
                spawn(c.clone().add(0, 0.2, 0), Particle.LAVA, 4, radius / 2, 0.1, radius / 2, 0);
                for (LivingEntity e : enemies(p, c, radius)) {
                    dealDamage(p, e, dmg);
                    e.setFireTicks(fire);
                }
                if (p.isOnline() && p.getWorld().equals(c.getWorld()) && p.getLocation().distance(c) <= radius) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 30, spd));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 30, 0));
                }
            }
        }.runTaskTimer(plugin, 0L, 10L);
        return true;
    }
}
