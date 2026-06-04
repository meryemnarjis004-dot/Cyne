package com.worldcore.listeners;

import com.worldcore.WorldCore;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.chunk.ChunkLoadEvent;
import org.bukkit.event.player.*;

public class PlayerListener implements Listener {

    private final WorldCore plugin;

    public PlayerListener(WorldCore plugin) {
        this.plugin = plugin;
    }

    // ─── تحميل chunk → محاولة سبون ستراكشر ─────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent event) {
        if (!event.isNewChunk()) return; // فقط chunks جديدة
        // شغّل بعد tick لتجنب مشاكل generation
        plugin.getServer().getScheduler().runTaskLater(plugin, () ->
            plugin.getStructureManager().trySpawnStructure(event.getChunk()), 10L);
    }

    // ─── حماية من كسر البلوكات ───────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (plugin.getProtectionManager().isProtected(event.getBlock().getLocation(), event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (plugin.getProtectionManager().isProtected(event.getBlock().getLocation(), event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    // ─── حركة اللاعب → تشغيل اللور ──────────────────────────────────────────

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        // فقط لو تحرك block كامل
        if (event.getFrom().getBlockX() == event.getTo().getBlockX() &&
            event.getFrom().getBlockZ() == event.getTo().getBlockZ()) return;

        plugin.getProtectionManager().checkLore(event.getPlayer());
    }

    // ─── دخول اللاعب → spawn مخصص ───────────────────────────────────────────

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (event.getPlayer().hasPlayedBefore()) return;
        // اللاعب الجديد فقط
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            var spawnLoc = plugin.getProtectionManager().getSpawnForPlayer(event.getPlayer());
            if (spawnLoc != null) {
                event.getPlayer().teleport(spawnLoc);
            }
        }, 5L);
    }
}
