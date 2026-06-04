package com.worldcore;

import com.worldcore.commands.WcCommand;
import com.worldcore.listeners.PlayerListener;
import com.worldcore.managers.DungeonManager;
import com.worldcore.managers.ProtectionManager;
import com.worldcore.managers.StructureManager;
import org.bukkit.plugin.java.JavaPlugin;

public class WorldCore extends JavaPlugin {

    private StructureManager structureManager;
    private DungeonManager dungeonManager;
    private ProtectionManager protectionManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        // Initialize managers
        this.structureManager  = new StructureManager(this);
        this.dungeonManager    = new DungeonManager(this);
        this.protectionManager = new ProtectionManager(this);

        // Register commands
        WcCommand wcCmd = new WcCommand(this);
        getCommand("wc").setExecutor(wcCmd);
        getCommand("wc").setTabCompleter(wcCmd);

        // Register listeners
        getServer().getPluginManager().registerEvents(new PlayerListener(this), this);

        getLogger().info("WorldCore enabled! Structures: " + structureManager.getStructureCount());
    }

    @Override
    public void onDisable() {
        getLogger().info("WorldCore disabled.");
    }

    public StructureManager getStructureManager()   { return structureManager; }
    public DungeonManager getDungeonManager()        { return dungeonManager; }
    public ProtectionManager getProtectionManager()  { return protectionManager; }
}
