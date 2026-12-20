package com.example.mythicmaces;

import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;

import java.util.Iterator;

public class MaceListener implements Listener {
    private final MaceManager mm;
    private final MaceAbilities abilities;

    public MaceListener(MaceManager mm, MaceAbilities abilities) {
        this.mm = mm;
        this.abilities = abilities;
    }

    // ---------- Ability triggers ----------

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        MaceType t = mm.getType(e.getItem());
        if (t == null) return;

        Player p = e.getPlayer();
        ControlType ctl = mm.control(p.getUniqueId());
        boolean fire = (ctl == ControlType.RIGHT_CLICK) || (ctl == ControlType.SNEAK_RIGHT_CLICK && p.isSneaking());
        if (!fire) return;

        // let people still open chests, doors, etc. with a normal right-click
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null
                && e.getClickedBlock().getType().isInteractable() && !p.isSneaking()) return;

        e.setCancelled(true);
        mm.activate(p, t, abilities);
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        // the item that would move to the off-hand is the one currently in the main hand
        MaceType t = mm.getType(e.getOffHandItem());
        if (t == null) return;
        if (mm.control(e.getPlayer().getUniqueId()) != ControlType.SWAP_HAND) return;
        e.setCancelled(true);
        mm.activate(e.getPlayer(), t, abilities);
    }

    // ---------- Crafting: unlocks + server-wide craft limit ----------

    @EventHandler
    public void onPrepare(PrepareItemCraftEvent e) {
        Recipe r = e.getRecipe();
        if (!(r instanceof Keyed k)) return;
        MaceType t = mm.typeFromRecipeKey(k.getKey());
        if (t == null) return;
        if (!mm.canCraft(t)) e.getInventory().setResult(null);
    }

    @EventHandler
    public void onCraft(CraftItemEvent e) {
        if (!(e.getRecipe() instanceof Keyed k)) return;
        MaceType t = mm.typeFromRecipeKey(k.getKey());
        if (t == null) return;
        boolean blockShift = e.isShiftClick() && mm.flag("settings.block-shift-click-craft", true);
        if (blockShift || !mm.canCraft(t)) {
            e.setCancelled(true);
            if (e.getWhoClicked() instanceof Player p) {
                p.sendMessage(mm.msg("not-craftable", "&cThat mace cannot be crafted right now."));
            }
            return;
        }
        mm.setCrafted(t, mm.crafted(t) + 1);
        if (mm.flag("settings.broadcast-craft", true)) {
            Bukkit.broadcast(mm.msg("craft-broadcast", "&6{player} forged the {mace} mace!",
                    "player", e.getWhoClicked().getName(), "mace", mm.displayName(t)));
        }
    }

    // ---------- Combat hooks ----------

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof LivingEntity victim)) return;

        if (abilities.isExtinctionMark(p, victim)) e.setDamage(e.getDamage() * abilities.extinctionMultiplier());

        // Annihilation charges come from melee hits only, never from ability damage
        if (!abilities.isAbilityDamage(p) && mm.getType(p.getInventory().getItemInMainHand()) == MaceType.ANNIHILATION) {
            abilities.addCharge(p);
        }
    }

    /** Cancels fall damage during mace dives and feeds Retribution's damage bank. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAnyDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL && abilities.noFall(p.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        abilities.onDamageTaken(p, e);
    }

    // ---------- Soulbound option ----------

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        if (!mm.flag("settings.keep-on-death", false)) return;
        Iterator<ItemStack> it = e.getDrops().iterator();
        while (it.hasNext()) {
            ItemStack s = it.next();
            if (mm.getType(s) != null) {
                it.remove();
                e.getItemsToKeep().add(s);
            }
        }
    }

    // ---------- Safety ----------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        abilities.cleanup(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        abilities.cleanup(e.getPlayer());
    }

    /** Maces are limited, so dropped ones can't burn, drown or despawn (configurable). */
    @EventHandler
    public void onItemSpawn(ItemSpawnEvent e) {
        if (!mm.flag("settings.drop-protection", true)) return;
        if (mm.getType(e.getEntity().getItemStack()) == null) return;
        Item it = e.getEntity();
        it.setInvulnerable(true);
        it.setUnlimitedLifetime(true);
    }
}
