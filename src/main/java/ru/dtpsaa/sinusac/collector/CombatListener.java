package ru.dtpsaa.sinusac.collector;

import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;

public class CombatListener implements Listener {

    private final SessionManager sessionManager;

    public CombatListener(SessionManager sessionManager) {
        this.sessionManager = sessionManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        Player attacker;
        Entity damager = event.getDamager();
        Entity victim = event.getEntity();
        if (damager instanceof Player) {
            attacker = (Player) damager;
        } else {
            return;
        }
        if (!(victim instanceof Player))
            return;
        if (attacker.hasPermission("anticheat.bypass") && !this.sessionManager.observeOnly())
            return;
        if (event.getCause() == EntityDamageEvent.DamageCause.THORNS)
            return;
        ItemStack mainHand = attacker.getInventory().getItemInMainHand();
        String skip = mainHand.getType() == Material.MACE ? "mace" : attacker.getPing() > 200 ? "ping" : null;
        this.sessionManager.onPlayerAttack(attacker, (Player) victim, event.getFinalDamage(), skip);
    }
}
