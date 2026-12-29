package it.eblcraft.playerwarps.storage;

import it.eblcraft.playerwarps.PlayerWarps;
import it.eblcraft.playerwarps.model.PlayerWarp;
import it.eblcraft.playerwarps.util.WarpNames;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

public class WarpStorage {
    private final PlayerWarps plugin;
    private final File file;
    private final Object writeLock = new Object();
    private final Map<String, PlayerWarp> warps = new TreeMap<>();
    private volatile boolean dirty;

    public WarpStorage(PlayerWarps plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "warps.yml");
    }

    public void load() {
        warps.clear();
        dirty = false;
        if (!file.exists()) return;
        FileConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = yaml.getConfigurationSection("warps");
        if (section == null) return;

        for (String key : section.getKeys(false)) {
            try {
                String path = "warps." + key + ".";
                String name = yaml.getString(path + "name", key);
                String rawOwnerUuid = yaml.getString(path + "owner-uuid");
                if (rawOwnerUuid == null || rawOwnerUuid.isBlank()) continue;
                UUID owner = UUID.fromString(rawOwnerUuid);
                String ownerName = yaml.getString(path + "owner-name", "Sconosciuto");
                String world = yaml.getString(path + "world");
                if (world == null || world.isBlank()) continue;
                double x = yaml.getDouble(path + "x");
                double y = yaml.getDouble(path + "y");
                double z = yaml.getDouble(path + "z");
                float yaw = (float) yaml.getDouble(path + "yaw");
                float pitch = (float) yaml.getDouble(path + "pitch");
                String iconName = yaml.getString(path + "icon", plugin.getConfig().getString("settings.default-icon", "ENDER_PEARL"));
                Material icon = Material.matchMaterial(iconName == null ? "ENDER_PEARL" : iconName);
                if (icon == null) icon = Material.ENDER_PEARL;

                String headOwner = yaml.getString(path + "head-owner", null);
                UUID headOwnerUuid = parseUuid(yaml.getString(path + "head-owner-uuid", null));
                String headTexture = yaml.getString(path + "head-texture", null);
                List<String> descriptionLines = readDescriptionLines(yaml, path + "description");
                long visits = yaml.getLong(path + "visits", 0L);
                long createdAt = yaml.getLong(path + "created-at", System.currentTimeMillis());
                String rankBadge = yaml.getString(path + "rank-badge", null);
                boolean suspended = yaml.getBoolean(path + "suspended", false);

                warps.put(WarpNames.normalize(name), new PlayerWarp(
                        name, owner, ownerName, world, x, y, z, yaw, pitch,
                        icon, headOwner, headOwnerUuid, headTexture, descriptionLines, visits, createdAt, rankBadge, suspended
                ));
            } catch (Exception ex) {
                plugin.getLogger().warning("Impossibile caricare il warp '" + key + "': " + ex.getMessage());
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
        for (PlayerWarp warp : warps.values()) {
            String path = "warps." + storageKey(warp.name()) + ".";
            yaml.set(path + "name", warp.name());
            yaml.set(path + "owner-uuid", warp.ownerUuid().toString());
            yaml.set(path + "owner-name", warp.ownerName());
            yaml.set(path + "world", warp.worldName());
            yaml.set(path + "x", warp.x());
            yaml.set(path + "y", warp.y());
            yaml.set(path + "z", warp.z());
            yaml.set(path + "yaw", warp.yaw());
            yaml.set(path + "pitch", warp.pitch());
            yaml.set(path + "icon", warp.icon().name());
            yaml.set(path + "head-owner", warp.headOwner());
            yaml.set(path + "head-owner-uuid", warp.headOwnerUuid() == null ? null : warp.headOwnerUuid().toString());
            yaml.set(path + "head-texture", warp.headTexture());
            yaml.set(path + "description", warp.descriptionLines());
            yaml.set(path + "visits", warp.visits());
            yaml.set(path + "created-at", warp.createdAt());
            yaml.set(path + "rank-badge", warp.rankBadge());
            yaml.set(path + "suspended", warp.suspended() ? true : null);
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
                plugin.getLogger().severe("Impossibile salvare warps.yml: " + ex.getMessage());
            }
        }
    }

    public Collection<PlayerWarp> getWarps() { return Collections.unmodifiableCollection(warps.values()); }

    public List<PlayerWarp> getActiveWarps() {
        List<PlayerWarp> active = new ArrayList<>();
        for (PlayerWarp warp : warps.values()) {
            if (!warp.suspended()) active.add(warp);
        }
        return active;
    }

    public Optional<PlayerWarp> getWarp(String name) { return Optional.ofNullable(warps.get(WarpNames.normalize(name))); }
    public boolean exists(String name) { return warps.containsKey(WarpNames.normalize(name)); }

    public void addWarp(PlayerWarp warp) {
        warps.put(WarpNames.normalize(warp.name()), warp);
        saveAsync();
    }

    public void removeWarp(String name) {
        warps.remove(WarpNames.normalize(name));
        plugin.favorites().removeWarp(name);
        plugin.sponsored().removeWarp(name);
        saveAsync();
    }

    public void replaceWarp(String oldName, PlayerWarp warp) {
        String oldKey = WarpNames.normalize(oldName);
        String newKey = WarpNames.normalize(warp.name());
        warps.remove(oldKey);
        warps.put(newKey, warp);
        if (!oldKey.equals(newKey)) {
            plugin.favorites().renameWarp(oldName, warp.name());
            plugin.sponsored().renameWarp(oldName, warp.name());
        }
        saveAsync();
    }

    public boolean updateWarpState(String name, boolean suspended, String ownerName, String rankBadge) {
        String key = WarpNames.normalize(name);
        PlayerWarp warp = warps.get(key);
        if (warp == null) return false;

        boolean changed = false;
        PlayerWarp updated = warp;
        if (updated.suspended() != suspended) {
            updated = updated.withSuspended(suspended);
            changed = true;
        }
        if (ownerName != null && !ownerName.isBlank() && !ownerName.equals(updated.ownerName())) {
            updated = updated.withOwnerName(ownerName);
            changed = true;
        }
        if (rankBadge != null && !rankBadge.equals(updated.rankBadge())) {
            updated = updated.withRankBadge(rankBadge);
            changed = true;
        }
        if (!changed) return false;
        warps.put(key, updated);
        dirty = true;
        return true;
    }

    public int countOwned(UUID owner) {
        int count = 0;
        for (PlayerWarp warp : warps.values()) {
            if (warp.ownerUuid().equals(owner)) count++;
        }
        return count;
    }

    public int countActiveOwned(UUID owner) {
        int count = 0;
        for (PlayerWarp warp : warps.values()) {
            if (warp.ownerUuid().equals(owner) && !warp.suspended()) count++;
        }
        return count;
    }

    public int countSuspendedOwned(UUID owner) {
        int count = 0;
        for (PlayerWarp warp : warps.values()) {
            if (warp.ownerUuid().equals(owner) && warp.suspended()) count++;
        }
        return count;
    }

    public Set<UUID> distinctOwners() {
        Set<UUID> owners = new HashSet<>();
        for (PlayerWarp warp : warps.values()) {
            owners.add(warp.ownerUuid());
        }
        return owners;
    }

    public void incrementVisits(String name) {
        String key = WarpNames.normalize(name);
        PlayerWarp warp = warps.get(key);
        if (warp == null) return;
        warps.put(key, warp.withVisits(warp.visits() + 1));
        dirty = true;
    }

    public List<PlayerWarp> ownedBy(UUID owner) {
        List<PlayerWarp> owned = new ArrayList<>();
        for (PlayerWarp warp : warps.values()) {
            if (warp.ownerUuid().equals(owner)) owned.add(warp);
        }
        return owned;
    }

    private String storageKey(String name) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(WarpNames.normalize(name).getBytes(StandardCharsets.UTF_8));
    }

    private List<String> readDescriptionLines(FileConfiguration yaml, String path) {
        if (yaml.isList(path)) return yaml.getStringList(path);
        String description = yaml.getString(path, "");
        if (description == null || description.isBlank()) return List.of();
        return Arrays.asList(description.split("\\R", -1));
    }

    private UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
