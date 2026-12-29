package it.eblcraft.playerwarps.storage;

import it.eblcraft.playerwarps.PlayerWarps;
import it.eblcraft.playerwarps.util.WarpNames;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class FeaturedStorage {
    private final PlayerWarps plugin;
    private final File file;
    private final Object writeLock = new Object();
    private final List<String> featured = new ArrayList<>();
    private volatile boolean dirty;

    public FeaturedStorage(PlayerWarps plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "featured.yml");
    }

    public void load() {
        featured.clear();
        dirty = false;
        if (!file.exists()) return;
        FileConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        for (String name : yaml.getStringList("featured")) {
            String normalized = WarpNames.normalize(name);
            if (!normalized.isBlank() && !featured.contains(normalized)) {
                featured.add(normalized);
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
        yaml.set("featured", new ArrayList<>(featured));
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
                plugin.getLogger().severe("Impossibile salvare featured.yml: " + ex.getMessage());
            }
        }
    }

    public List<String> getFeatured() {
        return Collections.unmodifiableList(featured);
    }

    public boolean isFeatured(String warpName) {
        return featured.contains(WarpNames.normalize(warpName));
    }

    public boolean add(String warpName, int maxSlots) {
        String normalized = WarpNames.normalize(warpName);
        if (featured.contains(normalized)) return false;
        int cap = Math.max(1, maxSlots);
        while (featured.size() >= cap) {
            featured.remove(0);
        }
        featured.add(normalized);
        saveAsync();
        return true;
    }

    public boolean remove(String warpName) {
        boolean removed = featured.remove(WarpNames.normalize(warpName));
        if (removed) saveAsync();
        return removed;
    }

    public void removeWarp(String warpName) {
        remove(warpName);
    }

    public void renameWarp(String oldName, String newName) {
        String oldNormalized = WarpNames.normalize(oldName);
        String newNormalized = WarpNames.normalize(newName);
        boolean changed = false;
        for (int i = 0; i < featured.size(); i++) {
            if (featured.get(i).equals(oldNormalized)) {
                featured.set(i, newNormalized);
                changed = true;
            }
        }
        if (changed) saveAsync();
    }
}
