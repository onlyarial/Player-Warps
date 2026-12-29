package it.eblcraft.playerwarps;

import it.eblcraft.playerwarps.command.PWarpCommand;
import it.eblcraft.playerwarps.gui.WarpGui;
import it.eblcraft.playerwarps.hook.EssentialsHook;
import it.eblcraft.playerwarps.hook.LuckPermsHook;
import it.eblcraft.playerwarps.hook.VaultHook;
import it.eblcraft.playerwarps.listener.AliasListener;
import it.eblcraft.playerwarps.listener.GuiListener;
import it.eblcraft.playerwarps.listener.TeleportListener;
import it.eblcraft.playerwarps.rank.RankManager;
import it.eblcraft.playerwarps.storage.FavoriteStorage;
import it.eblcraft.playerwarps.storage.FeaturedStorage;
import it.eblcraft.playerwarps.storage.WarpStorage;
import it.eblcraft.playerwarps.update.UpdateChecker;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public final class PlayerWarps extends JavaPlugin {
    private static final long AUTO_FLUSH_TICKS = 600L; // 30 seconds

    private LuckPermsHook luckPermsHook;
    private VaultHook vaultHook;
    private EssentialsHook essentialsHook;
    private RankManager rankManager;

    private WarpStorage storage;
    private FavoriteStorage favorites;
    private FeaturedStorage featured;

    private WarpGui warpGui;
    private TeleportListener teleportListener;
    private PWarpCommand commandHandler;
    private UpdateChecker updateChecker;
    private BukkitTask flushTask;

    private FileConfiguration mainGuiConfig;
    private FileConfiguration serverWarpsGuiConfig;
    private FileConfiguration manageGuiConfig;
    private FileConfiguration editGuiConfig;
    private FileConfiguration messagesConfig;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        reloadYamlFiles();

        this.luckPermsHook = new LuckPermsHook();
        this.vaultHook = new VaultHook();
        this.essentialsHook = new EssentialsHook(this);
        setupHooks();

        this.rankManager = new RankManager(this);

        this.favorites = new FavoriteStorage(this);
        this.favorites.load();
        this.featured = new FeaturedStorage(this);
        this.featured.load();
        this.storage = new WarpStorage(this);
        this.storage.load();

        this.warpGui = new WarpGui(this);
        this.teleportListener = new TeleportListener(this);
        this.commandHandler = new PWarpCommand(this);
        this.updateChecker = new UpdateChecker(this);

        PluginCommand pwarp = getCommand("pwarp");
        if (pwarp != null) {
            pwarp.setExecutor(commandHandler);
            pwarp.setTabCompleter(commandHandler);
        }

        getServer().getPluginManager().registerEvents(new GuiListener(this), this);
        getServer().getPluginManager().registerEvents(new AliasListener(this), this);
        getServer().getPluginManager().registerEvents(teleportListener, this);
        getServer().getPluginManager().registerEvents(updateChecker, this);

        this.flushTask = getServer().getScheduler().runTaskTimer(this, () -> {
            storage.flushIfDirtyAsync();
            favorites.flushIfDirtyAsync();
            featured.flushIfDirtyAsync();
        }, AUTO_FLUSH_TICKS, AUTO_FLUSH_TICKS);

        updateChecker.checkAsync();
        getLogger().info("PlayerWarps v" + getPluginMeta().getVersion()
                + " abilitato con " + storage.getWarps().size() + " warp.");
    }

    @Override
    public void onDisable() {
        if (flushTask != null) {
            flushTask.cancel();
            flushTask = null;
        }
        if (teleportListener != null) {
            teleportListener.cancelAll();
        }
        if (storage != null) storage.flushIfDirtySync();
        if (favorites != null) favorites.flushIfDirtySync();
        if (featured != null) featured.flushIfDirtySync();
    }

    public void reloadEverything() {
        if (teleportListener != null) {
            teleportListener.cancelAll();
        }
        reloadConfig();
        reloadYamlFiles();
        setupHooks();
        rankManager.reload();
        storage.load();
        favorites.load();
        featured.load();
    }

    private void setupHooks() {
        luckPermsHook.setup();
        vaultHook.setup();
        essentialsHook.setup();

        if (luckPermsHook.isAvailable()) getLogger().info("Integrazione LuckPerms attiva.");
        if (vaultHook.hasEconomy()) getLogger().info("Integrazione Vault Economy attiva.");
        if (essentialsHook.isAvailable()) getLogger().info("Integrazione EssentialsX Server Warps attiva.");
    }

    private void reloadYamlFiles() {
        this.messagesConfig = loadWithDefaults("messages.yml");
        this.mainGuiConfig = loadWithDefaults("guis/main_menu.yml");
        this.serverWarpsGuiConfig = loadWithDefaults("guis/server_warps_menu.yml");
        this.manageGuiConfig = loadWithDefaults("guis/manage_menu.yml");
        this.editGuiConfig = loadWithDefaults("guis/edit_menu.yml");
    }

    private FileConfiguration loadWithDefaults(String resourcePath) {
        File file = new File(getDataFolder(), resourcePath);
        if (!file.exists()) {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            saveResource(resourcePath, false);
        }
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        try (InputStream stream = getResource(resourcePath)) {
            if (stream != null) {
                YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                        new InputStreamReader(stream, StandardCharsets.UTF_8)
                );
                config.setDefaults(defaults);
            }
        } catch (Exception ex) {
            getLogger().warning("Impossibile caricare i valori predefiniti per " + resourcePath + ": " + ex.getMessage());
        }
        return config;
    }

    public String message(String key) {
        return messagesConfig.getString("messages." + key, key);
    }

    public String message(String key, String fallback) {
        return messagesConfig.getString("messages." + key, fallback);
    }

    public LuckPermsHook luckPermsHook() { return luckPermsHook; }
    public VaultHook vaultHook() { return vaultHook; }
    public EssentialsHook essentialsHook() { return essentialsHook; }
    public RankManager rankManager() { return rankManager; }

    public FileConfiguration messagesConfig() { return messagesConfig; }
    public FileConfiguration mainGuiConfig() { return mainGuiConfig; }
    public FileConfiguration serverWarpsGuiConfig() { return serverWarpsGuiConfig; }
    public FileConfiguration manageGuiConfig() { return manageGuiConfig; }
    public FileConfiguration editGuiConfig() { return editGuiConfig; }

    public WarpStorage storage() { return storage; }
    public FavoriteStorage favorites() { return favorites; }
    public FeaturedStorage featured() { return featured; }
    public WarpGui warpGui() { return warpGui; }
    public TeleportListener teleportListener() { return teleportListener; }
    public PWarpCommand commandHandler() { return commandHandler; }
}
