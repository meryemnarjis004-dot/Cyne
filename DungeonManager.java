package com.worldcore.managers;

import com.worldcore.WorldCore;
import org.bukkit.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.loot.LootContext;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;

/**
 * DungeonManager
 * ──────────────
 * يدير الـ Dungeons الديناميكية:
 * - تسجيل مواقع الدنجنز
 * - كشف دخول اللاعبين
 * - سبون موبات مع مستويات
 * - جوائز عند إكمال الدنجن
 */
public class DungeonManager {

    private final WorldCore plugin;

    // موقع الدنجن → بياناته
    private final Map<String, DungeonInstance> activeDungeons = new HashMap<>();

    // اللاعبون داخل دنجن حالياً
    private final Map<UUID, String> playersInDungeon = new HashMap<>();

    public DungeonManager(WorldCore plugin) {
        this.plugin = plugin;
        startDungeonCheckTask();
    }

    // ─── تسجيل دنجن جديد ────────────────────────────────────────────────────

    public void registerDungeon(Location loc, String structureName, String lore) {
        String key = locKey(loc);
        DungeonInstance dungeon = new DungeonInstance(structureName, loc, lore);

        // حمّل إعدادات الدنجن من config
        ConfigurationSection cfg = plugin.getConfig().getConfigurationSection("dungeons." + structureName);
        if (cfg != null) {
            dungeon.mobCount    = cfg.getInt("mob-count", 5);
            dungeon.mobType     = cfg.getString("mob-type", "ZOMBIE");
            dungeon.mobLevel    = cfg.getInt("mob-level", 1);
            dungeon.radius      = cfg.getInt("radius", 30);
            dungeon.rewardItems = cfg.getStringList("rewards");
        }

        activeDungeons.put(key, dungeon);
        plugin.getLogger().info("Dungeon registered: " + structureName + " at " + loc.getBlockX() + "," + loc.getBlockZ());
    }

    // ─── Task: يتحقق كل 3 ثواني من دخول لاعبين ──────────────────────────────

    private void startDungeonCheckTask() {
        new BukkitRunnable() {
            @Override
            public void run() {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    String nearbyDungeon = getNearbyDungeon(player.getLocation());

                    if (nearbyDungeon != null) {
                        if (!playersInDungeon.containsKey(player.getUniqueId())) {
                            // اللاعب دخل الدنجن
                            onPlayerEnterDungeon(player, nearbyDungeon);
                        }
                    } else {
                        if (playersInDungeon.containsKey(player.getUniqueId())) {
                            // اللاعب خرج
                            onPlayerLeaveDungeon(player);
                        }
                    }

                    // تحقق من إكمال الدنجن (كل الموبات ماتت)
                    if (playersInDungeon.containsKey(player.getUniqueId())) {
                        String dungKey = playersInDungeon.get(player.getUniqueId());
                        DungeonInstance dungeon = activeDungeons.get(dungKey);
                        if (dungeon != null && dungeon.isActive && dungeon.remainingMobs <= 0) {
                            completeDungeon(player, dungeon);
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 60L, 60L); // كل 3 ثواني
    }

    // ─── أحداث الدنجن ────────────────────────────────────────────────────────

    private void onPlayerEnterDungeon(Player player, String dungeonKey) {
        DungeonInstance dungeon = activeDungeons.get(dungeonKey);
        if (dungeon == null || dungeon.isActive) return;

        playersInDungeon.put(player.getUniqueId(), dungeonKey);
        dungeon.isActive = true;

        // رسالة دخول
        player.sendTitle(
            ChatColor.GOLD + "⚔ " + dungeon.name,
            ChatColor.GRAY + dungeon.lore,
            10, 60, 20
        );
        player.sendMessage(ChatColor.DARK_RED + "⚠ " + ChatColor.RED + "لقد دخلت دنجن خطير! استعد للمعركة.");
        player.playSound(player.getLocation(), Sound.MUSIC_DISC_OTHERSIDE, 0.5f, 0.8f);

        // سبون الموبات
        spawnDungeonMobs(dungeon, player.getLocation());
    }

    private void onPlayerLeaveDungeon(Player player) {
        playersInDungeon.remove(player.getUniqueId());
        player.sendMessage(ChatColor.YELLOW + "غادرت منطقة الدنجن.");
    }

    private void completeDungeon(Player player, DungeonInstance dungeon) {
        dungeon.isActive = false;
        dungeon.completed = true;

        // رسالة نجاح
        player.sendTitle(
            ChatColor.GREEN + "✔ أكملت الدنجن!",
            ChatColor.GOLD + "تحقق من المكافآت",
            10, 80, 20
        );
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        player.sendMessage(ChatColor.GREEN + "🏆 أحسنت! لقد أنهيت: " + ChatColor.GOLD + dungeon.name);

        // إعطاء الجوائز
        giveRewards(player, dungeon);

        playersInDungeon.remove(player.getUniqueId());
    }

    // ─── سبون الموبات ────────────────────────────────────────────────────────

    private void spawnDungeonMobs(DungeonInstance dungeon, Location center) {
        EntityType type;
        try {
            type = EntityType.valueOf(dungeon.mobType.toUpperCase());
        } catch (Exception e) {
            type = EntityType.ZOMBIE;
        }

        World world = center.getWorld();
        Random rand = new Random();
        dungeon.remainingMobs = dungeon.mobCount;

        for (int i = 0; i < dungeon.mobCount; i++) {
            double angle = rand.nextDouble() * 2 * Math.PI;
            double radius = rand.nextDouble() * dungeon.radius * 0.6;
            double x = center.getX() + Math.cos(angle) * radius;
            double z = center.getZ() + Math.sin(angle) * radius;
            int y = world.getHighestBlockYAt((int) x, (int) z);

            Location spawnLoc = new Location(world, x, y + 1, z);
            Entity entity = world.spawnEntity(spawnLoc, type);

            if (entity instanceof LivingEntity mob) {
                // تعزيز الموبات حسب مستوى الدنجن
                double hpBonus = dungeon.mobLevel * 10.0;
                mob.setMaxHealth(mob.getMaxHealth() + hpBonus);
                mob.setHealth(mob.getMaxHealth());

                // اسم مخصص
                mob.setCustomName(ChatColor.RED + "⚔ " + dungeon.name + " Guardian [Lv." + dungeon.mobLevel + "]");
                mob.setCustomNameVisible(true);

                // تتبع الموت
                final DungeonInstance dungRef = dungeon;
                final EntityType finalType = type;
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (!mob.isValid() || mob.isDead()) {
                        dungRef.remainingMobs--;
                    }
                }, 20L);
            }
        }

        plugin.getLogger().info("Spawned " + dungeon.mobCount + " mobs for dungeon: " + dungeon.name);
    }

    // ─── الجوائز ────────────────────────────────────────────────────────────

    private void giveRewards(Player player, DungeonInstance dungeon) {
        if (dungeon.rewardItems.isEmpty()) {
            // جوائز افتراضية
            giveDefaultRewards(player, dungeon.mobLevel);
            return;
        }

        for (String rewardStr : dungeon.rewardItems) {
            try {
                String[] parts = rewardStr.split(":");
                Material mat = Material.valueOf(parts[0].toUpperCase());
                int amount = parts.length > 1 ? Integer.parseInt(parts[1]) : 1;
                String name  = parts.length > 2 ? ChatColor.translateAlternateColorCodes('&', parts[2]) : null;

                ItemStack item = new ItemStack(mat, amount);
                if (name != null) {
                    ItemMeta meta = item.getItemMeta();
                    if (meta != null) {
                        meta.setDisplayName(name);
                        item.setItemMeta(meta);
                    }
                }
                player.getInventory().addItem(item);
            } catch (Exception e) {
                plugin.getLogger().warning("Invalid reward: " + rewardStr);
            }
        }
    }

    private void giveDefaultRewards(Player player, int level) {
        // ذهب حسب المستوى
        ItemStack gold = new ItemStack(Material.GOLD_INGOT, level * 3);
        ItemStack xpBottle = new ItemStack(Material.EXPERIENCE_BOTTLE, level * 2);
        player.getInventory().addItem(gold, xpBottle);
        player.sendMessage(ChatColor.GOLD + "مكافأة: " + (level * 3) + "x Gold Ingot + " + (level * 2) + "x Exp Bottle");
    }

    // ─── أدوات مساعدة ────────────────────────────────────────────────────────

    private String getNearbyDungeon(Location loc) {
        for (Map.Entry<String, DungeonInstance> entry : activeDungeons.entrySet()) {
            DungeonInstance dungeon = entry.getValue();
            if (!dungeon.completed && dungeon.location.getWorld().equals(loc.getWorld())) {
                if (dungeon.location.distance(loc) <= dungeon.radius) {
                    return entry.getKey();
                }
            }
        }
        return null;
    }

    private String locKey(Location loc) {
        return loc.getWorld().getName() + ":" + loc.getBlockX() + ":" + loc.getBlockY() + ":" + loc.getBlockZ();
    }

    public Map<String, DungeonInstance> getActiveDungeons() { return activeDungeons; }

    // ─── كلاس بيانات الدنجن ──────────────────────────────────────────────────

    public static class DungeonInstance {
        public final String name;
        public final Location location;
        public final String lore;
        public int mobCount    = 5;
        public String mobType  = "ZOMBIE";
        public int mobLevel    = 1;
        public int radius      = 30;
        public List<String> rewardItems = new ArrayList<>();
        public boolean isActive   = false;
        public boolean completed  = false;
        public int remainingMobs  = 0;

        public DungeonInstance(String name, Location location, String lore) {
            this.name     = name;
            this.location = location;
            this.lore     = lore;
        }
    }
}
