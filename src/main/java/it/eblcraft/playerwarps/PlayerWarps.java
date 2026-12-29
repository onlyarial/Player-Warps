package it.eblcraft.playerwarps;

import it.eblcraft.playerwarps.command.PWarpCommand;
import it.eblcraft.playerwarps.gui.WarpGui;
import it.eblcraft.playerwarps.gui.WarpGuiHolder;
import it.eblcraft.playerwarps.hook.BlazeCommonsHook;
import it.eblcraft.playerwarps.hook.EssentialsHook;
import it.eblcraft.playerwarps.hook.LuckPermsHook;
import it.eblcraft.playerwarps.hook.VaultHook;
import it.eblcraft.playerwarps.listener.AliasListener;
import it.eblcraft.playerwarps.listener.GuiListener;
import it.eblcraft.playerwarps.listener.TeleportListener;
import it.eblcraft.playerwarps.rank.RankManager;
import it.eblcraft.playerwarps.rank.WarpSuspensionService;
import it.eblcraft.playerwarps.storage.FavoriteStorage;
import it.eblcraft.playerwarps.storage.SponsoredStorage;
import it.eblcraft.playerwarps.storage.WarpStorage;
import it.eblcraft.playerwarps.update.UpdateChecker;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public final class PlayerWarps extends JavaPlugin {
    public enum ReloadScope {
        ALL,
        CONFIG,
        MESSAGES,
        GUIS,
        HOOKS,
        DATA,
        COOLDOWNS
    }

    private static final long AUTO_FLUSH_TICKS = 600L;      // 30 seconds
    private static final long SPONSOR_PURGE_TICKS = 1200L;  // 60 seconds

    private LuckPermsHook luckPermsHook;
    private VaultHook vaultHook;
    private EssentialsHook essentialsHook;
    private BlazeCommonsHook blazeCommonsHook;
    private RankManager rankManager;
    private WarpSuspensionService suspensionService;

    private WarpStorage storage;
    private FavoriteStorage favorites;
    private SponsoredStorage sponsored;

    private WarpGui warpGui;
    private TeleportListener teleportListener;
    private PWarpCommand commandHandler;
    private UpdateChecker updateChecker;
    private BukkitTask flushTask;
    private BukkitTask purgeTask;
    private BukkitTask rankSyncTask;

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
        this.blazeCommonsHook = new BlazeCommonsHook(this);
        setupHooks();

        this.rankManager = new RankManager(this);

        this.favorites = new FavoriteStorage(this);
        this.favorites.load();
        this.sponsored = new SponsoredStorage(this);
        this.sponsored.load();
        this.storage = new WarpStorage(this);
        this.storage.load();

        this.suspensionService = new WarpSuspensionService(this);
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
        getServer().getPluginManager().registerEvents(suspensionService, this);
        getServer().getPluginManager().registerEvents(updateChecker, this);

        luckPermsHook.subscribeToRecalculate(this, suspensionService::handleLuckPermsRecalculate);

        this.flushTask = getServer().getScheduler().runTaskTimer(this, () -> {
            storage.flushIfDirtyAsync();
            favorites.flushIfDirtyAsync();
            sponsored.flushIfDirtyAsync();
        }, AUTO_FLUSH_TICKS, AUTO_FLUSH_TICKS);

        this.purgeTask = getServer().getScheduler().runTaskTimer(this, () -> {
            int removed = sponsored.purgeExpired(System.currentTimeMillis());
            if (removed > 0) {
                getLogger().info("Rimosse " + removed + " sponsorizzazioni scadute.");
            }
        }, SPONSOR_PURGE_TICKS, SPONSOR_PURGE_TICKS);

        scheduleRankSyncTask();
        getServer().getScheduler().runTaskLater(this, () -> suspensionService.syncAllOwnersAsync(summary -> {
            if (summary.suspendedCount() > 0 || summary.reactivatedCount() > 0) {
                getLogger().info("Sync rank completato: " + summary.suspendedCount()
                        + " sospesi, " + summary.reactivatedCount() + " riattivati.");
            }
        }), 100L);

        updateChecker.checkAsync();
        getLogger().info("PlayerWarps v" + getPluginMeta().getVersion()
                + " abilitato con " + storage.getWarps().size() + " warp e "
                + sponsored.getActiveEntries(System.currentTimeMillis()).size() + " sponsorizzazioni attive.");
    }

    @Override
    public void onDisable() {
        if (flushTask != null) {
            flushTask.cancel();
            flushTask = null;
        }
        if (purgeTask != null) {
            purgeTask.cancel();
            purgeTask = null;
        }
        if (rankSyncTask != null) {
            rankSyncTask.cancel();
            rankSyncTask = null;
        }
        if (luckPermsHook != null) {
            luckPermsHook.shutdown();
        }
        if (teleportListener != null) {
            teleportListener.cancelAll();
        }
        if (storage != null) storage.flushIfDirtySync();
        if (favorites != null) favorites.flushIfDirtySync();
        if (sponsored != null) sponsored.flushIfDirtySync();
    }

    public void reloadEverything() {
        reload(ReloadScope.ALL);
    }

    public void closeAllPluginGuis() {
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getOpenInventory().getTopInventory().getHolder() instanceof WarpGuiHolder) {
                online.closeInventory();
            }
        }
    }

    public void reload(ReloadScope scope) {
        ReloadScope target = scope == null ? ReloadScope.ALL : scope;
        switch (target) {
            case CONFIG -> {
                if (teleportListener != null) {
                    teleportListener.cancelAll();
                }
                closeAllPluginGuis();
                reloadConfig();
                rankManager.reload();
                setupHooks();
                resyncSuspensionAndTasks();
            }
            case MESSAGES -> this.messagesConfig = loadWithDefaults("messages.yml");
            case GUIS -> {
                closeAllPluginGuis();
                reloadGuiConfigs();
            }
            case HOOKS -> {
                setupHooks();
                if (suspensionService != null) {
                    luckPermsHook.subscribeToRecalculate(this, suspensionService::handleLuckPermsRecalculate);
                }
            }
            case DATA -> {
                closeAllPluginGuis();
                storage.load();
                favorites.load();
                sponsored.load();
                if (suspensionService != null) {
                    suspensionService.syncAllOwnersAsync(null);
                }
            }
            case COOLDOWNS -> {
                if (teleportListener != null) {
                    teleportListener.clearCooldowns();
                }
                if (commandHandler != null) {
                    commandHandler.clearCooldowns();
                }
            }
            case ALL -> {
                if (teleportListener != null) {
                    teleportListener.cancelAll();
                }
                closeAllPluginGuis();
                reloadConfig();
                reloadYamlFiles();
                setupHooks();
                rankManager.reload();
                storage.load();
                favorites.load();
                sponsored.load();
                resyncSuspensionAndTasks();
            }
        }
    }

    private void resyncSuspensionAndTasks() {
        if (suspensionService != null) {
            luckPermsHook.subscribeToRecalculate(this, suspensionService::handleLuckPermsRecalculate);
            scheduleRankSyncTask();
            suspensionService.syncAllOwnersAsync(null);
        }
    }

    private void scheduleRankSyncTask() {
        if (rankSyncTask != null) {
            rankSyncTask.cancel();
            rankSyncTask = null;
        }
        long minutes = getConfig().getLong("rank-expiry.check-interval-minutes", 5L);
        if (minutes <= 0L) return;
        long ticks = minutes * 1200L;
        this.rankSyncTask = getServer().getScheduler().runTaskTimer(this, () -> suspensionService.syncAllOwnersAsync(summary -> {
            if (summary.suspendedCount() > 0 || summary.reactivatedCount() > 0) {
                getLogger().info("Sync rank periodico: " + summary.suspendedCount()
                        + " sospesi, " + summary.reactivatedCount() + " riattivati.");
            }
        }), ticks, ticks);
    }

    private void setupHooks() {
        luckPermsHook.setup();
        vaultHook.setup();
        essentialsHook.setup();
        blazeCommonsHook.setup();

        if (luckPermsHook.isAvailable()) getLogger().info("Integrazione LuckPerms attiva.");
        if (vaultHook.hasEconomy()) getLogger().info("Integrazione Vault Economy attiva.");
        if (essentialsHook.isAvailable()) getLogger().info("Integrazione EssentialsX Server Warps attiva.");
        if (blazeCommonsHook.isAvailable()) getLogger().info("Integrazione BlazeCommons3 (BlazeCoins) attiva.");
    }

    private void reloadYamlFiles() {
        this.messagesConfig = loadWithDefaults("messages.yml");
        reloadGuiConfigs();
    }

    private void reloadGuiConfigs() {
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

    public boolean sponsoredEnabled() {
        return getConfig().getBoolean("sponsored.enabled", true);
    }

    public boolean showSponsoredInServerMenu() {
        return sponsoredEnabled() && getConfig().getBoolean("sponsored.show-in-server-menu", true);
    }

    public boolean showSponsoredInPlayersMenu() {
        return sponsoredEnabled() && getConfig().getBoolean("sponsored.show-in-players-menu", true);
    }

    public int sponsoredSlotCount() {
        int serverCount = showSponsoredInServerMenu()
                ? serverWarpsGuiConfig.getIntegerList("server.sponsored.slots").size()
                : 0;
        int browseCount = showSponsoredInPlayersMenu()
                ? mainGuiConfig.getIntegerList("browse.sponsored.slots").size()
                : 0;
        int count = Math.max(serverCount, browseCount);
        return count > 0 ? count : 7;
    }

    public long sponsoredDurationMillis() {
        long hours = Math.max(0L, getConfig().getLong("sponsored.duration-hours", 168L));
        return hours * 3_600_000L;
    }

    public int sponsoredCostCoins() {
        return Math.max(0, getConfig().getInt("sponsored.cost-blazecoins", 250));
    }

    public LuckPermsHook luckPermsHook() { return luckPermsHook; }
    public VaultHook vaultHook() { return vaultHook; }
    public EssentialsHook essentialsHook() { return essentialsHook; }
    public BlazeCommonsHook blazeCommonsHook() { return blazeCommonsHook; }
    public RankManager rankManager() { return rankManager; }
    public WarpSuspensionService suspensionService() { return suspensionService; }

    public FileConfiguration messagesConfig() { return messagesConfig; }
    public FileConfiguration mainGuiConfig() { return mainGuiConfig; }
    public FileConfiguration serverWarpsGuiConfig() { return serverWarpsGuiConfig; }
    public FileConfiguration manageGuiConfig() { return manageGuiConfig; }
    public FileConfiguration editGuiConfig() { return editGuiConfig; }

    public WarpStorage storage() { return storage; }
    public FavoriteStorage favorites() { return favorites; }
    public SponsoredStorage sponsored() { return sponsored; }
    public WarpGui warpGui() { return warpGui; }
    public TeleportListener teleportListener() { return teleportListener; }
    public PWarpCommand commandHandler() { return commandHandler; }
}
