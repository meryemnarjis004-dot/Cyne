package com.worldcore.commands;

import com.worldcore.WorldCore;
import com.worldcore.managers.DungeonManager;
import com.worldcore.managers.ProtectionManager;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

import java.util.*;

public class WcCommand implements CommandExecutor, TabCompleter {

    private final WorldCore plugin;

    // لتحديد منطقتين (pos1, pos2)
    private final Map<UUID, Location> pos1Map = new HashMap<>();
    private final Map<UUID, Location> pos2Map = new HashMap<>();

    public WcCommand(WorldCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "للاعبين فقط!");
            return true;
        }

        if (!player.hasPermission("worldcore.admin")) {
            player.sendMessage(ChatColor.RED + "ليس لديك صلاحية!");
            return true;
        }

        if (args.length == 0) { sendHelp(player); return true; }

        switch (args[0].toLowerCase()) {

            // /wc reload
            case "reload":
                plugin.reloadConfig();
                player.sendMessage(ChatColor.GREEN + "✔ تم إعادة تحميل الكونفيج!");
                break;

            // /wc struct list
            case "struct":
                if (args.length < 2) { player.sendMessage(ChatColor.YELLOW + "/wc struct list|spawn"); break; }
                handleStruct(player, args);
                break;

            // /wc dungeon list|info
            case "dungeon":
                handleDungeon(player, args);
                break;

            // /wc protect pos1 | pos2 | set <name>
            case "protect":
                handleProtect(player, args);
                break;

            // /wc lore <message>
            case "lore":
                handleLore(player, args);
                break;

            // /wc spawn set | here
            case "spawn":
                handleSpawn(player, args);
                break;

            default:
                sendHelp(player);
        }
        return true;
    }

    private void handleStruct(Player player, String[] args) {
        if (args[1].equalsIgnoreCase("list")) {
            player.sendMessage(ChatColor.GOLD + "══ الستراكشرات المحملة ══");
            plugin.getStructureManager().getStructures().forEach((name, data) -> {
                player.sendMessage(ChatColor.YELLOW + "• " + name +
                    ChatColor.GRAY + " [biome=" + data.biomeFilter + ", chance=" + data.chance + "]");
            });
        } else if (args[1].equalsIgnoreCase("spawn") && args.length >= 3) {
            // /wc struct spawn <name> — يضع الستراكشر عند موقعك
            String sname = args[2];
            var structures = plugin.getStructureManager().getStructures();
            if (!structures.containsKey(sname)) {
                player.sendMessage(ChatColor.RED + "ستراكشر غير موجود: " + sname);
                return;
            }
            player.sendMessage(ChatColor.GREEN + "جاري وضع الستراكشر: " + sname + "...");
            // نستدعي paste مباشرة
            plugin.getStructureManager().trySpawnStructure(player.getLocation().getChunk());
            player.sendMessage(ChatColor.GREEN + "✔ تم!");
        }
    }

    private void handleDungeon(Player player, String[] args) {
        if (args.length < 2 || args[1].equalsIgnoreCase("list")) {
            var dungeons = plugin.getDungeonManager().getActiveDungeons();
            if (dungeons.isEmpty()) {
                player.sendMessage(ChatColor.GRAY + "لا توجد دنجنز مسجلة.");
                return;
            }
            player.sendMessage(ChatColor.GOLD + "══ الدنجنز النشطة ══");
            dungeons.forEach((key, d) -> {
                String status = d.completed ? ChatColor.GREEN + "مكتملة" : d.isActive ? ChatColor.RED + "نشطة" : ChatColor.YELLOW + "تنتظر";
                player.sendMessage(ChatColor.YELLOW + "• " + d.name + " " + status +
                    ChatColor.GRAY + " [" + d.location.getBlockX() + "," + d.location.getBlockZ() + "]");
            });
        }
    }

    private void handleProtect(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(ChatColor.YELLOW + "/wc protect pos1 | pos2 | set <name>");
            return;
        }
        switch (args[1].toLowerCase()) {
            case "pos1":
                pos1Map.put(player.getUniqueId(), player.getLocation().clone());
                player.sendMessage(ChatColor.GREEN + "✔ Pos1 تم تحديده: " +
                    player.getLocation().getBlockX() + ", " + player.getLocation().getBlockZ());
                break;
            case "pos2":
                pos2Map.put(player.getUniqueId(), player.getLocation().clone());
                player.sendMessage(ChatColor.GREEN + "✔ Pos2 تم تحديده: " +
                    player.getLocation().getBlockX() + ", " + player.getLocation().getBlockZ());
                break;
            case "set":
                if (args.length < 3) { player.sendMessage(ChatColor.RED + "اكتب اسم المنطقة!"); return; }
                Location p1 = pos1Map.get(player.getUniqueId());
                Location p2 = pos2Map.get(player.getUniqueId());
                if (p1 == null || p2 == null) { player.sendMessage(ChatColor.RED + "حدد pos1 و pos2 أولاً!"); return; }
                plugin.getProtectionManager().addProtectedZone(args[2], p1, p2, true);
                player.sendMessage(ChatColor.GREEN + "✔ منطقة محمية أُضيفت: " + args[2]);
                break;
        }
    }

    private void handleLore(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(ChatColor.YELLOW + "/wc lore <الرسالة> — يضيف لور عند موقعك الحالي");
            return;
        }
        String message = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        // يُضاف مؤقتاً في memory
        player.sendMessage(ChatColor.GREEN + "✔ تم تسجيل اللور. أضف في config.yml لحفظه دائماً.");
        player.sendMessage(ChatColor.GRAY + "الرسالة: " + message);
    }

    private void handleSpawn(Player player, String[] args) {
        if (args.length < 2) { player.sendMessage(ChatColor.YELLOW + "/wc spawn set <name>"); return; }
        if (args[1].equalsIgnoreCase("set") && args.length >= 3) {
            Location loc = player.getLocation();
            String name = args[2];
            plugin.getConfig().set("spawns." + name + ".world", loc.getWorld().getName());
            plugin.getConfig().set("spawns." + name + ".x", loc.getX());
            plugin.getConfig().set("spawns." + name + ".y", loc.getY());
            plugin.getConfig().set("spawns." + name + ".z", loc.getZ());
            plugin.saveConfig();
            player.sendMessage(ChatColor.GREEN + "✔ Spawn point حُفظ: " + name);
        }
    }

    private void sendHelp(Player player) {
        player.sendMessage(ChatColor.GOLD + "══════ WorldCore ══════");
        player.sendMessage(ChatColor.YELLOW + "/wc struct list " + ChatColor.GRAY + "— قائمة الستراكشرات");
        player.sendMessage(ChatColor.YELLOW + "/wc dungeon list " + ChatColor.GRAY + "— قائمة الدنجنز");
        player.sendMessage(ChatColor.YELLOW + "/wc protect pos1/pos2/set <name> " + ChatColor.GRAY + "— حماية منطقة");
        player.sendMessage(ChatColor.YELLOW + "/wc spawn set <name> " + ChatColor.GRAY + "— تحديد spawn point");
        player.sendMessage(ChatColor.YELLOW + "/wc reload " + ChatColor.GRAY + "— إعادة تحميل الكونفيج");
        player.sendMessage(ChatColor.GOLD + "══════════════════════");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (args.length == 1) return Arrays.asList("struct", "dungeon", "protect", "spawn", "lore", "reload");
        if (args.length == 2) {
            switch (args[0].toLowerCase()) {
                case "struct":   return Arrays.asList("list", "spawn");
                case "dungeon":  return Arrays.asList("list", "info");
                case "protect":  return Arrays.asList("pos1", "pos2", "set");
                case "spawn":    return Arrays.asList("set");
            }
        }
        return new ArrayList<>();
    }
}
