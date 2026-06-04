package com.worldcore.managers;

import com.worldcore.WorldCore;
import org.bukkit.*;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.*;
import java.util.logging.Level;

/**
 * StructureManager
 * ────────────────
 * يحمّل ملفات .schem من فولدر structures/
 * ويوزّعها على الخريطة حسب البيوم تلقائياً
 */
public class StructureManager {

    private final WorldCore plugin;

    // اسم الستراكشر → معلوماته
    private final Map<String, StructureData> structures = new HashMap<>();

    // مواقع وُضعت فيها ستراكشرات مسبقاً (لمنع التكرار)
    private final Set<String> placedChunks = new HashSet<>();

    public StructureManager(WorldCore plugin) {
        this.plugin = plugin;
        loadStructures();
    }

    // ─── تحميل الستراكشرات من config ───────────────────────────────────────

    private void loadStructures() {
        File structuresFolder = new File(plugin.getDataFolder(), "structures");
        if (!structuresFolder.exists()) structuresFolder.mkdirs();

        FileConfiguration config = plugin.getConfig();
        ConfigurationSection section = config.getConfigurationSection("structures");
        if (section == null) {
            plugin.getLogger().info("No structures configured yet.");
            return;
        }

        for (String key : section.getKeys(false)) {
            String schemName   = section.getString(key + ".schematic", key + ".schem");
            String biomeRaw    = section.getString(key + ".biome", "ANY");
            double chance      = section.getDouble(key + ".chance", 0.05);
            int    minDist     = section.getInt(key + ".min-distance", 500);
            String lore        = section.getString(key + ".lore", "");
            boolean isDungeon  = section.getBoolean(key + ".dungeon", false);

            File schemFile = new File(structuresFolder, schemName);
            if (!schemFile.exists()) {
                plugin.getLogger().warning("Schematic not found: " + schemName);
                continue;
            }

            StructureData data = new StructureData(key, schemFile, biomeRaw, chance, minDist, lore, isDungeon);
            structures.put(key, data);
            plugin.getLogger().info("Loaded structure: " + key + " [biome=" + biomeRaw + ", chance=" + chance + "]");
        }
    }

    // ─── محاولة وضع ستراكشر عند تحميل chunk ────────────────────────────────

    public void trySpawnStructure(Chunk chunk) {
        String chunkKey = chunk.getWorld().getName() + ":" + chunk.getX() + ":" + chunk.getZ();
        if (placedChunks.contains(chunkKey)) return;

        Biome chunkBiome = chunk.getBlock(8, 64, 8).getBiome();
        Random rand = new Random(chunk.getX() * 341873128712L ^ chunk.getZ() * 132897987541L);

        for (StructureData data : structures.values()) {
            if (!data.matchesBiome(chunkBiome)) continue;
            if (rand.nextDouble() > data.chance) continue;
            if (!isDistanceOk(chunk, data.minDistance)) continue;

            Location loc = findSurface(chunk);
            if (loc == null) continue;

            pasteSchematic(loc, data);
            placedChunks.add(chunkKey);

            plugin.getLogger().info("Spawned structure '" + data.name + "' at " + loc.getBlockX() + "," + loc.getBlockZ());
            break; // واحدة بس في كل chunk
        }
    }

    // ─── لصق الـ schem (باستخدام WorldEdit API) ─────────────────────────────

    private void pasteSchematic(Location loc, StructureData data) {
        try {
            // نستخدم WorldEdit's FAWE/WE API
            com.sk89q.worldedit.WorldEdit we = com.sk89q.worldedit.WorldEdit.getInstance();
            com.sk89q.worldedit.bukkit.BukkitAdapter adapter = com.sk89q.worldedit.bukkit.BukkitAdapter.class.newInstance();

            com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats formats =
                com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats.class.newInstance();

            com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat format =
                com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats.findByFile(data.schemFile);

            if (format == null) {
                plugin.getLogger().warning("Unknown schematic format: " + data.schemFile.getName());
                return;
            }

            try (com.sk89q.worldedit.extent.clipboard.io.ClipboardReader reader =
                     format.getReader(new java.io.FileInputStream(data.schemFile))) {

                com.sk89q.worldedit.extent.clipboard.Clipboard clipboard = reader.read();

                try (com.sk89q.worldedit.EditSession editSession =
                         we.newEditSession(com.sk89q.worldedit.bukkit.BukkitAdapter.adapt(loc.getWorld()))) {

                    com.sk89q.worldedit.function.operation.Operation operation =
                        new com.sk89q.worldedit.session.ClipboardHolder(clipboard)
                            .createPaste(editSession)
                            .to(com.sk89q.worldedit.bukkit.BukkitAdapter.adapt(loc).toVector().toBlockPoint())
                            .ignoreAirBlocks(false)
                            .build();

                    com.sk89q.worldedit.function.operation.Operations.complete(operation);
                }
            }

            // إذا كانت dungeon، سجّل موقعها
            if (data.isDungeon) {
                plugin.getDungeonManager().registerDungeon(loc, data.name, data.lore);
            }

        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "Failed to paste schematic: " + data.name, e);
        }
    }

    // ─── أدوات مساعدة ────────────────────────────────────────────────────────

    private Location findSurface(Chunk chunk) {
        World world = chunk.getWorld();
        int x = chunk.getX() * 16 + 8;
        int z = chunk.getZ() * 16 + 8;
        int y = world.getHighestBlockYAt(x, z);
        if (y < 60 || y > 200) return null;
        return new Location(world, x, y, z);
    }

    private boolean isDistanceOk(Chunk chunk, int minDist) {
        int cx = chunk.getX() * 16;
        int cz = chunk.getZ() * 16;
        for (String key : placedChunks) {
            String[] parts = key.split(":");
            if (!parts[0].equals(chunk.getWorld().getName())) continue;
            int px = Integer.parseInt(parts[1]) * 16;
            int pz = Integer.parseInt(parts[2]) * 16;
            double dist = Math.sqrt(Math.pow(cx - px, 2) + Math.pow(cz - pz, 2));
            if (dist < minDist) return false;
        }
        return true;
    }

    public int getStructureCount() { return structures.size(); }
    public Map<String, StructureData> getStructures() { return structures; }

    // ─── كلاس بيانات الستراكشر ───────────────────────────────────────────────

    public static class StructureData {
        public final String name;
        public final File schemFile;
        public final String biomeFilter;
        public final double chance;
        public final int minDistance;
        public final String lore;
        public final boolean isDungeon;

        public StructureData(String name, File schemFile, String biomeFilter,
                             double chance, int minDistance, String lore, boolean isDungeon) {
            this.name        = name;
            this.schemFile   = schemFile;
            this.biomeFilter = biomeFilter.toUpperCase();
            this.chance      = chance;
            this.minDistance = minDistance;
            this.lore        = lore;
            this.isDungeon   = isDungeon;
        }

        public boolean matchesBiome(Biome biome) {
            if (biomeFilter.equals("ANY")) return true;

            // دعم مجموعات بيومات
            switch (biomeFilter) {
                case "SNOW":
                    return biome.name().contains("SNOWY") || biome.name().contains("FROZEN") || biome.name().contains("ICE");
                case "FOREST":
                    return biome.name().contains("FOREST") || biome.name().contains("TAIGA");
                case "DESERT":
                    return biome.name().contains("DESERT") || biome.name().contains("BADLANDS") || biome.name().contains("SAVANNA");
                case "OCEAN":
                    return biome.name().contains("OCEAN") || biome.name().contains("BEACH");
                case "JUNGLE":
                    return biome.name().contains("JUNGLE");
                case "MOUNTAIN":
                    return biome.name().contains("PEAK") || biome.name().contains("HIGHLANDS") || biome.name().contains("STONY");
                default:
                    return biome.name().equalsIgnoreCase(biomeFilter);
            }
        }
    }
}
