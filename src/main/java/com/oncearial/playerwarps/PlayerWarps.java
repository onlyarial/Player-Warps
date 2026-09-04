package com.oncearial.playerwarps;

import com.oncearial.playerwarps.command.PWarpCommand;
import com.oncearial.playerwarps.gui.WarpGui;
import com.oncearial.playerwarps.listener.AliasListener;
import com.oncearial.playerwarps.listener.GuiListener;
import com.oncearial.playerwarps.listener.TeleportListener;
import com.oncearial.playerwarps.storage.WarpStorage;
import com.oncearial.playerwarps.storage.FavoriteStorage;
import com.oncearial.playerwarps.storage.FeaturedStorage;
import com.oncearial.playerwarps.update.UpdateChecker;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.io.File;
import java.io.IOException;

public final class PlayerWarps extends JavaPlugin {
    private WarpStorage storage;
    private WarpGui warpGui;
    private FavoriteStorage favorites;
    private FeaturedStorage featured;
    private TeleportListener teleportListener;
    private UpdateChecker updateChecker;
    private File mainGuiFile;
    private File manageGuiFile;
    private FileConfiguration mainGuiConfig;
    private FileConfiguration manageGuiConfig;
    private File messagesFile;
    private FileConfiguration messagesConfig;
    private Economy economy;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();
        saveResource("warps.yml", false);
        saveGuiResource("guis/main_menu.yml");
        saveGuiResource("guis/manage_menu.yml");
        saveResource("messages.yml", false);
        migrateGuiConfig();
        migrateMessagesConfig();
        reloadGuiConfig();
        reloadMessagesConfig();

        this.favorites = new FavoriteStorage(this);
        this.favorites.load();
        this.featured = new FeaturedStorage(this);
        this.featured.load();

        this.storage = new WarpStorage(this);
        this.storage.load();
        this.warpGui = new WarpGui(this);
        this.teleportListener = new TeleportListener(this);
        this.updateChecker = new UpdateChecker(this);
        setupEconomy();

        PWarpCommand command = new PWarpCommand(this);
        getCommand("pwarp").setExecutor(command);
        getCommand("pwarp").setTabCompleter(command);

        getServer().getPluginManager().registerEvents(new GuiListener(this), this);
        getServer().getPluginManager().registerEvents(new AliasListener(this), this);
        getServer().getPluginManager().registerEvents(teleportListener, this);
        getServer().getPluginManager().registerEvents(updateChecker, this);
        updateChecker.checkAsync();
        getLogger().info("PlayerWarps enabled with " + storage.getWarps().size() + " warps.");
    }

    @Override
    public void onDisable() {
        if (storage != null) storage.save();
        if (favorites != null) favorites.save();
        if (featured != null) featured.save();
    }

    public void reloadEverything() {
        reloadConfig();
        reloadGuiConfig();
        reloadMessagesConfig();
        setupEconomy();
        storage.load();
        favorites.load();
        featured.load();
    }

    public void reloadGuiConfig() {
        mainGuiFile = new File(getDataFolder(), "guis/main_menu.yml");
        manageGuiFile = new File(getDataFolder(), "guis/manage_menu.yml");
        mainGuiConfig = YamlConfiguration.loadConfiguration(mainGuiFile);
        manageGuiConfig = YamlConfiguration.loadConfiguration(manageGuiFile);
    }

    public void reloadMessagesConfig() {
        messagesFile = new File(getDataFolder(), "messages.yml");
        messagesConfig = YamlConfiguration.loadConfiguration(messagesFile);
    }

    private void migrateMessagesConfig() {
        File configFile = new File(getDataFolder(), "config.yml");
        FileConfiguration config = YamlConfiguration.loadConfiguration(configFile);
        File messagesFile = new File(getDataFolder(), "messages.yml");
        FileConfiguration messages = YamlConfiguration.loadConfiguration(messagesFile);

        if (config.isConfigurationSection("messages")) {
            for (String key : config.getConfigurationSection("messages").getKeys(false)) {
                messages.set("messages." + key, config.get("messages." + key));
            }
            config.set("messages", null);
            try {
                messages.save(messagesFile);
                config.save(configFile);
                reloadConfig();
                getLogger().info("Moved messages from config.yml to messages.yml.");
            } catch (IOException ex) {
                getLogger().warning("Could not migrate messages.yml: " + ex.getMessage());
            }
        }
    }

    private void migrateGuiConfig() {
        File oldGuiFile = new File(getDataFolder(), "gui.yml");
        if (!oldGuiFile.exists()) return;

        File guiFolder = new File(getDataFolder(), "guis");
        File mainGuiFile = new File(guiFolder, "main_menu.yml");
        File manageGuiFile = new File(guiFolder, "manage_menu.yml");
        if (mainGuiFile.exists() && manageGuiFile.exists()) return;

        FileConfiguration oldGui = YamlConfiguration.loadConfiguration(oldGuiFile);
        try {
            if (!guiFolder.exists() && !guiFolder.mkdirs()) {
                getLogger().warning("Could not create guis folder.");
                return;
            }
            if (!mainGuiFile.exists()) {
                FileConfiguration mainGui = new YamlConfiguration();
                mainGui.set("placeholders", oldGui.get("placeholders"));
                mainGui.set("browse", oldGui.get("browse"));
                mainGui.save(mainGuiFile);
            }
            if (!manageGuiFile.exists()) {
                FileConfiguration manageGui = new YamlConfiguration();
                manageGui.set("placeholders", oldGui.get("placeholders"));
                manageGui.set("manage", oldGui.get("manage"));
                manageGui.save(manageGuiFile);
            }
            getLogger().info("Copied gui.yml into guis/main_menu.yml and guis/manage_menu.yml.");
        } catch (IOException ex) {
            getLogger().warning("Could not migrate GUI files: " + ex.getMessage());
        }
    }

    private void saveGuiResource(String path) {
        File file = new File(getDataFolder(), path);
        if (!file.exists()) saveResource(path, false);
    }

    public String message(String key) {
        return messagesConfig.getString("messages." + key, key);
    }

    private void setupEconomy() {
        economy = null;
        if (getServer().getPluginManager().getPlugin("Vault") == null) return;

        RegisteredServiceProvider<Economy> provider = getServer().getServicesManager().getRegistration(Economy.class);
        if (provider != null) {
            economy = provider.getProvider();
            getLogger().info("Vault economy support enabled.");
        }
    }

    public FileConfiguration messagesConfig() {
        return messagesConfig;
    }

    public Economy economy() { return economy; }
    public FileConfiguration mainGuiConfig() { return mainGuiConfig; }
    public FileConfiguration manageGuiConfig() { return manageGuiConfig; }
    public WarpStorage storage() { return storage; }
    public FavoriteStorage favorites() { return favorites; }
    public FeaturedStorage featured() { return featured; }
    public WarpGui warpGui() { return warpGui; }
    public TeleportListener teleportListener() { return teleportListener; }
}
