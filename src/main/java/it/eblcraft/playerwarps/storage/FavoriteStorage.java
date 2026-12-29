package it.eblcraft.playerwarps.storage;

import it.eblcraft.playerwarps.PlayerWarps;
import it.eblcraft.playerwarps.util.WarpNames;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class FavoriteStorage {
    private final PlayerWarps plugin;
    private final File file;
    private final Object writeLock = new Object();
    private final Map<UUID, LinkedHashSet<String>> favorites = new HashMap<>();
    private volatile boolean dirty;

    public FavoriteStorage(PlayerWarps plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "favorites.yml");
    }

    public void load() {
        favorites.clear();
        dirty = false;
        if (!file.exists()) return;
        FileConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = yaml.getConfigurationSection("favorites");
        if (section == null) return;

        for (String uuidText : section.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(uuidText);
                LinkedHashSet<String> names = new LinkedHashSet<>();
                for (String name : yaml.getStringList("favorites." + uuidText)) {
                    String normalized = WarpNames.normalize(name);
                    if (!normalized.isEmpty()) names.add(normalized);
                }
                favorites.put(uuid, names);
            } catch (Exception ex) {
                plugin.getLogger().warning("Impossibile caricare i preferiti per " + uuidText + ": " + ex.getMessage());
            }
        }
    }

    public void saveAsync() {
        String snapshot = buildSnapshot();
        dirty = false;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> writeSnapshot(snapshot));
    }

    public void saveSync() {
        String snapshot = buildSnapshot();
        dirty = false;
        writeSnapshot(snapshot);
    }

    public void flushIfDirtyAsync() {
        if (dirty) saveAsync();
    }

    public void flushIfDirtySync() {
        if (dirty) saveSync();
    }

    private String buildSnapshot() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, LinkedHashSet<String>> entry : favorites.entrySet()) {
            if (!entry.getValue().isEmpty()) {
                yaml.set("favorites." + entry.getKey(), new ArrayList<>(entry.getValue()));
            }
        }
        return yaml.saveToString();
    }

    private void writeSnapshot(String content) {
        synchronized (writeLock) {
            try {
                File parent = file.getParentFile();
                if (parent != null && !parent.exists()) {
                    parent.mkdirs();
                }
                Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
            } catch (IOException ex) {
                plugin.getLogger().severe("Impossibile salvare favorites.yml: " + ex.getMessage());
            }
        }
    }

    public boolean isFavorite(UUID player, String warpName) {
        LinkedHashSet<String> set = favorites.get(player);
        return set != null && set.contains(WarpNames.normalize(warpName));
    }

    public boolean toggle(UUID player, String warpName) {
        LinkedHashSet<String> set = favorites.computeIfAbsent(player, k -> new LinkedHashSet<>());
        String normalized = WarpNames.normalize(warpName);
        boolean nowFavorite;
        if (set.contains(normalized)) {
            set.remove(normalized);
            nowFavorite = false;
        } else {
            set.add(normalized);
            nowFavorite = true;
        }
        saveAsync();
        return nowFavorite;
    }

    public List<String> favorites(UUID player) {
        LinkedHashSet<String> set = favorites.get(player);
        return set == null ? List.of() : new ArrayList<>(set);
    }

    public void removeWarp(String warpName) {
        String normalized = WarpNames.normalize(warpName);
        boolean changed = false;
        for (LinkedHashSet<String> set : favorites.values()) {
            changed |= set.remove(normalized);
        }
        if (changed) saveAsync();
    }

    public void renameWarp(String oldName, String newName) {
        String oldNormalized = WarpNames.normalize(oldName);
        String newNormalized = WarpNames.normalize(newName);
        boolean changed = false;
        for (LinkedHashSet<String> set : favorites.values()) {
            if (set.remove(oldNormalized)) {
                set.add(newNormalized);
                changed = true;
            }
        }
        if (changed) saveAsync();
    }
}
