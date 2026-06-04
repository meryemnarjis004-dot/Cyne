package com.worldcore.managers;

import com.worldcore.WorldCore;
import org.bukkit.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.*;

/**
 * ProtectionManager
 * ─────────────────
 * - يحدد مناطق محمية (لا يُعدَّل فيها)
 * - يضيف لور للأماكن (رسائل عند الدخول)
 * - يتحكم في spawn points حسب المنطقة
 */
public class ProtectionManager {

    private final WorldCore plugin;

    private final List<ProtectedZone> protectedZones = new ArrayList<>();
    private final List<LoreZone> loreZones = new ArrayList<>();

    // اللاعبون الذين شاهدوا لور منطقة معينة
    private final Map<UUID, Set<String>> seenLore = new HashMap<>();

    public ProtectionManager(WorldCore plugin) {
        this.plugin = plugin;
        loadZones();
    }

    // ─── تحميل المناطق من config ─────────────────────────────────────────────

    private void loadZones() {
        // مناطق محمية
        ConfigurationSection protSec = plugin.getConfig().getConfigurationSection("protection.zones");
        if (protSec != null) {
            for (String key : protSec.getKeys(false)) {
                String world  = protSec.getString(key + ".world", "world");
                int x1 = protSec.getInt(key + ".x1"), z1 = protSec.getInt(key + ".z1");
                int x2 = protSec.getInt(key + ".x2"), z2 = protSec.getInt(key + ".z2");
                boolean adminOnly = protSec.getBoolean(key + ".admin-only", true);
                protectedZones.add(new ProtectedZone(key, world, x1, z1, x2, z2, adminOnly));
                plugin.getLogger().info("Protected zone: " + key);
            }
        }

        // مناطق اللور
        ConfigurationSection loreSec = plugin.getConfig().getConfigurationSection("lore.zones");
        if (loreSec != null) {
            for (String key : loreSec.getKeys(false)) {
                String world = loreSec.getString(key + ".world", "world");
                int x = loreSec.getInt(key + ".x"), z = loreSec.getInt(key + ".z");
                int radius = loreSec.getInt(key + ".radius", 50);
                String title = loreSec.getString(key + ".title", key);
                String message = loreSec.getString(key + ".message", "");
                loreZones.add(new LoreZone(key, world, x, z, radius, title, message));
            }
        }
    }

    // ─── تحقق من الحماية ────────────────────────────────────────────────────

    public boolean isProtected(Location loc, Player player) {
        for (ProtectedZone zone : protectedZones) {
            if (!zone.world.equals(loc.getWorld().getName())) continue;
            if (loc.getBlockX() >= zone.x1 && loc.getBlockX() <= zone.x2 &&
                loc.getBlockZ() >= zone.z1 && loc.getBlockZ() <= zone.z2) {
                if (zone.adminOnly && !player.hasPermission("worldcore.admin")) {
                    player.sendMessage(ChatColor.RED + "⚠ هذه المنطقة محمية!");
                    return true;
                }
            }
        }
        return false;
    }

    // ─── تحقق من اللور ───────────────────────────────────────────────────────

    public void checkLore(Player player) {
        for (LoreZone zone : loreZones) {
            if (!zone.world.equals(player.getWorld().getName())) continue;
            Location zLoc = new Location(player.getWorld(), zone.x, 64, zone.z);
            if (player.getLocation().distance(zLoc) > zone.radius) continue;

            // هل شاف هذا اللور قبل؟
            Set<String> seen = seenLore.computeIfAbsent(player.getUniqueId(), k -> new HashSet<>());
            if (seen.contains(zone.id)) continue;

            seen.add(zone.id);

            // عرض اللور
            player.sendTitle(
                ChatColor.GOLD + zone.title,
                ChatColor.GRAY + "",
                10, 80, 20
            );
            if (!zone.message.isEmpty()) {
                for (String line : zone.message.split("\\\\n")) {
                    player.sendMessage(ChatColor.translateAlternateColorCodes('&', line));
                }
            }
            player.playSound(player.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.5f, 1.2f);
        }
    }

    // ─── Spawn Points ────────────────────────────────────────────────────────

    public Location getSpawnForPlayer(Player player) {
        ConfigurationSection spawnSec = plugin.getConfig().getConfigurationSection("spawns");
        if (spawnSec == null) return null;

        for (String key : spawnSec.getKeys(false)) {
            // تحقق من permission أو group
            String permission = spawnSec.getString(key + ".permission", "");
            if (!permission.isEmpty() && !player.hasPermission(permission)) continue;

            String world = spawnSec.getString(key + ".world", "world");
            double x = spawnSec.getDouble(key + ".x", 0);
            double y = spawnSec.getDouble(key + ".y", 64);
            double z = spawnSec.getDouble(key + ".z", 0);

            World w = Bukkit.getWorld(world);
            if (w == null) continue;

            return new Location(w, x, y, z);
        }
        return null;
    }

    // ─── إضافة منطقة ديناميكياً ──────────────────────────────────────────────

    public void addProtectedZone(String id, Location pos1, Location pos2, boolean adminOnly) {
        ProtectedZone zone = new ProtectedZone(id,
            pos1.getWorld().getName(),
            Math.min(pos1.getBlockX(), pos2.getBlockX()),
            Math.min(pos1.getBlockZ(), pos2.getBlockZ()),
            Math.max(pos1.getBlockX(), pos2.getBlockX()),
            Math.max(pos1.getBlockZ(), pos2.getBlockZ()),
            adminOnly);
        protectedZones.add(zone);

        // حفظ في config
        String path = "protection.zones." + id;
        plugin.getConfig().set(path + ".world", pos1.getWorld().getName());
        plugin.getConfig().set(path + ".x1", zone.x1);
        plugin.getConfig().set(path + ".z1", zone.z1);
        plugin.getConfig().set(path + ".x2", zone.x2);
        plugin.getConfig().set(path + ".z2", zone.z2);
        plugin.getConfig().set(path + ".admin-only", adminOnly);
        plugin.saveConfig();
    }

    public List<ProtectedZone> getProtectedZones() { return protectedZones; }

    // ─── كلاسات البيانات ─────────────────────────────────────────────────────

    public static class ProtectedZone {
        public final String id, world;
        public final int x1, z1, x2, z2;
        public final boolean adminOnly;
        public ProtectedZone(String id, String world, int x1, int z1, int x2, int z2, boolean adminOnly) {
            this.id = id; this.world = world;
            this.x1 = x1; this.z1 = z1; this.x2 = x2; this.z2 = z2;
            this.adminOnly = adminOnly;
        }
    }

    public static class LoreZone {
        public final String id, world, title, message;
        public final int x, z, radius;
        public LoreZone(String id, String world, int x, int z, int radius, String title, String message) {
            this.id = id; this.world = world; this.x = x; this.z = z;
            this.radius = radius; this.title = title; this.message = message;
        }
    }
}
