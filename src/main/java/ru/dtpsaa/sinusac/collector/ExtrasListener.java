package ru.dtpsaa.sinusac.collector;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;

/** Counts arm swings and attack attempts (including misses) for the extra frame fields. */
public class ExtrasListener implements Listener {

    private final SessionManager sessionManager;

    public ExtrasListener(SessionManager sessionManager) {
        this.sessionManager = sessionManager;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(PlayerAnimationEvent event) {
        if (event.getAnimationType() == PlayerAnimationType.ARM_SWING)
            this.sessionManager.onSwing(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAttackAttempt(PrePlayerAttackEntityEvent event) {
        this.sessionManager.onAttackAttempt(event.getPlayer());
    }
}
