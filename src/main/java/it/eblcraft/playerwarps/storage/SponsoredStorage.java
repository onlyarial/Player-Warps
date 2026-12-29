package it.eblcraft.playerwarps.storage;

import it.eblcraft.playerwarps.PlayerWarps;
import it.eblcraft.playerwarps.model.SponsoredEntry;
import it.eblcraft.playerwarps.util.WarpNames;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class SponsoredStorage {
    public enum SponsorOutcome {
        ADDED,
        EXTENDED,
        SLOTS_FULL,
        PLAYER_LIMIT_REACHED,
        ALREADY_SPONSORED
    }

    private final PlayerWarps plugin;
    private final File file;
    private final File legacyFile;
    private final Object writeLock = new Object();
    private final List<SponsoredEntry> entries = new ArrayList<>();
    private volatile boolean dirty;

    public SponsoredStorage(PlayerWarps plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "sponsored.yml");
        this.legacyFile = new File(plugin.getDataFolder(), "featured.yml");
    }

    public void load() {
        entries.clear();
        dirty = false;

        if (!file.exists()) {
            migrateLegacyFeatured();
            return;
        }

        FileConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = yaml.getConfigurationSection("sponsored");
        if (section == null) return;

        long now = System.currentTimeMillis();
        for (String key : section.getKeys(false)) {
            try {
                String path = "sponsored." + key + ".";
                String warpKey = WarpNames.normalize(yaml.getString(path + "warp-key", key));
                if (warpKey.isBlank()) continue;

                String buyerUuidRaw = yaml.getString(path + "buyer-uuid");
                UUID buyerUuid = (buyerUuidRaw == null || buyerUuidRaw.isBlank()) ? null : UUID.fromString(buyerUuidRaw);
                String buyerName = yaml.getString(path + "buyer-name", "Sconosciuto");
                long startedAt = yaml.getLong(path + "started-at", now);
                long expiresAt = yaml.getLong(path + "expires-at", 0L);

                SponsoredEntry entry = new SponsoredEntry(warpKey, buyerUuid, buyerName, startedAt, expiresAt);
                if (!entry.isExpired(now) && findIndex(warpKey) < 0) {
                    entries.add(entry);
                } else if (entry.isExpired(now)) {
                    dirty = true;
                }
            } catch (Exception ex) {
                plugin.getLogger().warning("Impossibile caricare la sponsorizzazione '" + key + "': " + ex.getMessage());
            }
        }
    }

    private void migrateLegacyFeatured() {
        if (!legacyFile.exists()) return;
        FileConfiguration legacy = YamlConfiguration.loadConfiguration(legacyFile);
        List<String> names = legacy.getStringList("featured");
        if (names.isEmpty()) return;

        long now = System.currentTimeMillis();
        long durationHours = Math.max(0L, plugin.getConfig().getLong("sponsored.duration-hours", 168L));
        long expiresAt = durationHours <= 0L ? 0L : now + (durationHours * 3_600_000L);

        for (String name : names) {
            String normalized = WarpNames.normalize(name);
            if (!normalized.isBlank() && findIndex(normalized) < 0) {
                entries.add(new SponsoredEntry(normalized, null, "Migrato", now, expiresAt));
            }
        }
        if (!entries.isEmpty()) {
            saveAsync();
            plugin.getLogger().info("Migrate " + entries.size() + " voci da featured.yml a sponsored.yml.");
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
        for (SponsoredEntry entry : entries) {
            String path = "sponsored." + storageKey(entry.warpKey()) + ".";
            yaml.set(path + "warp-key", entry.warpKey());
            yaml.set(path + "buyer-uuid", entry.buyerUuid() == null ? null : entry.buyerUuid().toString());
            yaml.set(path + "buyer-name", entry.buyerName());
            yaml.set(path + "started-at", entry.startedAt());
            yaml.set(path + "expires-at", entry.expiresAt());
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
                plugin.getLogger().severe("Impossibile salvare sponsored.yml: " + ex.getMessage());
            }
        }
    }

    public int purgeExpired(long nowMs) {
        int before = entries.size();
        entries.removeIf(entry -> entry.isExpired(nowMs));
        int removed = before - entries.size();
        if (removed > 0) {
            dirty = true;
            saveAsync();
        }
        return removed;
    }

    public List<SponsoredEntry> getActiveEntries(long nowMs) {
        purgeExpired(nowMs);
        return Collections.unmodifiableList(new ArrayList<>(entries));
    }

    public Optional<SponsoredEntry> getEntry(String warpName, long nowMs) {
        purgeExpired(nowMs);
        int idx = findIndex(WarpNames.normalize(warpName));
        return idx < 0 ? Optional.empty() : Optional.of(entries.get(idx));
    }

    public boolean isSponsored(String warpName) {
        return getEntry(warpName, System.currentTimeMillis()).isPresent();
    }

    public int countByBuyer(UUID buyerUuid, long nowMs) {
        if (buyerUuid == null) return 0;
        purgeExpired(nowMs);
        int count = 0;
        for (SponsoredEntry entry : entries) {
            if (buyerUuid.equals(entry.buyerUuid())) count++;
        }
        return count;
    }

    public SponsorOutcome previewSponsor(
            String warpName,
            UUID buyerUuid,
            int maxSlots,
            int maxPerPlayer,
            boolean allowExtend,
            boolean ignoreLimits,
            long nowMs
    ) {
        purgeExpired(nowMs);
        String key = WarpNames.normalize(warpName);
        int existingIdx = findIndex(key);
        if (existingIdx >= 0) {
            return allowExtend ? SponsorOutcome.EXTENDED : SponsorOutcome.ALREADY_SPONSORED;
        }
        if (maxSlots >= 0 && entries.size() >= maxSlots) {
            return SponsorOutcome.SLOTS_FULL;
        }
        if (!ignoreLimits && maxPerPlayer > 0 && countByBuyer(buyerUuid, nowMs) >= maxPerPlayer) {
            return SponsorOutcome.PLAYER_LIMIT_REACHED;
        }
        return SponsorOutcome.ADDED;
    }

    public SponsorOutcome sponsor(
            String warpName,
            UUID buyerUuid,
            String buyerName,
            long durationMs,
            int maxSlots,
            int maxPerPlayer,
            boolean allowExtend,
            boolean ignoreLimits,
            long nowMs
    ) {
        SponsorOutcome check = previewSponsor(warpName, buyerUuid, maxSlots, maxPerPlayer, allowExtend, ignoreLimits, nowMs);
        if (check != SponsorOutcome.ADDED && check != SponsorOutcome.EXTENDED) {
            return check;
        }

        String key = WarpNames.normalize(warpName);
        if (check == SponsorOutcome.EXTENDED) {
            int idx = findIndex(key);
            SponsoredEntry current = entries.get(idx);
            entries.set(idx, current.withExtendedExpiry(durationMs, nowMs));
            saveAsync();
            return SponsorOutcome.EXTENDED;
        }

        long expiresAt = durationMs <= 0L ? 0L : nowMs + durationMs;
        entries.add(new SponsoredEntry(key, buyerUuid, buyerName, nowMs, expiresAt));
        saveAsync();
        return SponsorOutcome.ADDED;
    }

    public boolean remove(String warpName) {
        int idx = findIndex(WarpNames.normalize(warpName));
        if (idx < 0) return false;
        entries.remove(idx);
        saveAsync();
        return true;
    }

    public void removeWarp(String warpName) {
        remove(warpName);
    }

    public void renameWarp(String oldName, String newName) {
        String oldKey = WarpNames.normalize(oldName);
        String newKey = WarpNames.normalize(newName);
        int idx = findIndex(oldKey);
        if (idx < 0) return;
        entries.set(idx, entries.get(idx).withWarpKey(newKey));
        saveAsync();
    }

    private int findIndex(String normalizedKey) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).warpKey().equals(normalizedKey)) return i;
        }
        return -1;
    }

    private String storageKey(String normalizedKey) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(normalizedKey.getBytes(StandardCharsets.UTF_8));
    }
}
