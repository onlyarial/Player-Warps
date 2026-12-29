package it.eblcraft.playerwarps.rank;

import it.eblcraft.playerwarps.PlayerWarps;
import it.eblcraft.playerwarps.hook.LuckPermsHook;
import it.eblcraft.playerwarps.model.PlayerWarp;
import it.eblcraft.playerwarps.util.Text;
import it.eblcraft.playerwarps.util.WarpNames;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class WarpSuspensionService implements Listener {
    public record ReconciliationPlan(
            List<PlayerWarp> toSuspend,
            List<PlayerWarp> toReactivate,
            int totalActiveAfter,
            int totalSuspendedAfter
    ) {
        public boolean hasChanges() {
            return !toSuspend.isEmpty() || !toReactivate.isEmpty();
        }
    }

    public record SyncSummary(int ownersChecked, int suspendedCount, int reactivatedCount) {}

    private final PlayerWarps plugin;

    public WarpSuspensionService(PlayerWarps plugin) {
        this.plugin = plugin;
    }

    public static ReconciliationPlan planReconciliation(List<PlayerWarp> ownedWarps, int maxWarps, boolean expiryEnabled) {
        if (ownedWarps == null || ownedWarps.isEmpty()) {
            return new ReconciliationPlan(List.of(), List.of(), 0, 0);
        }

        if (!expiryEnabled || maxWarps < 0) {
            List<PlayerWarp> toReactivate = new ArrayList<>();
            for (PlayerWarp warp : ownedWarps) {
                if (warp.suspended()) toReactivate.add(warp);
            }
            return new ReconciliationPlan(List.of(), List.copyOf(toReactivate), ownedWarps.size(), 0);
        }

        if (maxWarps == 0) {
            List<PlayerWarp> toSuspend = new ArrayList<>();
            for (PlayerWarp warp : ownedWarps) {
                if (!warp.suspended()) toSuspend.add(warp);
            }
            return new ReconciliationPlan(List.copyOf(toSuspend), List.of(), 0, ownedWarps.size());
        }

        List<PlayerWarp> sorted = new ArrayList<>(ownedWarps);
        sorted.sort(Comparator.comparingLong(PlayerWarp::visits).reversed()
                .thenComparingLong(PlayerWarp::createdAt)
                .thenComparing(w -> WarpNames.normalize(w.name())));

        List<PlayerWarp> toSuspend = new ArrayList<>();
        List<PlayerWarp> toReactivate = new ArrayList<>();
        int activeLimit = Math.min(maxWarps, sorted.size());
        for (int i = 0; i < sorted.size(); i++) {
            PlayerWarp warp = sorted.get(i);
            if (i < activeLimit) {
                if (warp.suspended()) toReactivate.add(warp);
            } else if (!warp.suspended()) {
                toSuspend.add(warp);
            }
        }
        return new ReconciliationPlan(
                List.copyOf(toSuspend),
                List.copyOf(toReactivate),
                activeLimit,
                sorted.size() - activeLimit
        );
    }

    public ReconciliationPlan reconcilePlayer(Player player, boolean notifyIfChanged) {
        if (player == null) {
            return new ReconciliationPlan(List.of(), List.of(), 0, 0);
        }
        RankProfile rank = plugin.rankManager().resolve(player);
        return applyReconciliation(player.getUniqueId(), player.getName(), rank, notifyIfChanged ? player : null);
    }

    public void handleLuckPermsRecalculate(UUID uuid, LuckPermsHook.OfflineUserData data) {
        if (uuid == null) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (plugin.storage().countOwned(uuid) == 0) return;
            Player online = Bukkit.getPlayer(uuid);
            if (online != null && online.isOnline()) {
                reconcilePlayer(online, true);
                return;
            }
            RankProfile rank = plugin.rankManager().resolveOffline(data);
            if (rank != null) {
                applyReconciliation(uuid, null, rank, null);
            }
        });
    }

    private ReconciliationPlan applyReconciliation(UUID ownerUuid, String ownerName, RankProfile rank, Player notifyTarget) {
        List<PlayerWarp> owned = plugin.storage().ownedBy(ownerUuid);
        boolean expiryEnabled = plugin.getConfig().getBoolean("rank-expiry.enabled", true);
        ReconciliationPlan plan = planReconciliation(owned, rank.maxWarps(), expiryEnabled);

        Set<String> suspendKeys = new HashSet<>();
        for (PlayerWarp w : plan.toSuspend()) suspendKeys.add(WarpNames.normalize(w.name()));
        Set<String> reactivateKeys = new HashSet<>();
        for (PlayerWarp w : plan.toReactivate()) reactivateKeys.add(WarpNames.normalize(w.name()));

        boolean anyChanged = false;
        for (PlayerWarp warp : owned) {
            String key = WarpNames.normalize(warp.name());
            boolean shouldSuspend = suspendKeys.contains(key) || (warp.suspended() && !reactivateKeys.contains(key));
            if (plugin.storage().updateWarpState(warp.name(), shouldSuspend, ownerName, shouldSuspend ? null : rank.badge())) {
                anyChanged = true;
            }
        }
        if (anyChanged) {
            plugin.storage().flushIfDirtyAsync();
        }

        if (notifyTarget != null && notifyTarget.isOnline()) {
            String prefix = plugin.message("prefix");
            String storeUrl = plugin.rankManager().storeUrl();
            if (!plan.toSuspend().isEmpty()) {
                Text.send(notifyTarget, prefix, plugin.message("rank-warps-suspended-now")
                        .replace("%count%", String.valueOf(plan.toSuspend().size()))
                        .replace("%store_url%", storeUrl));
                Text.playSound(notifyTarget, "entity.villager.no", 0.7f, 0.95f);
            }
            if (!plan.toReactivate().isEmpty()) {
                Text.send(notifyTarget, prefix, plugin.message("rank-warps-reactivated")
                        .replace("%count%", String.valueOf(plan.toReactivate().size())));
                Text.playSound(notifyTarget, "block.amethyst_block.chime", 0.8f, 1.25f);
            }
        }
        return plan;
    }

    public void syncAllOwnersAsync(Consumer<SyncSummary> callback) {
        Set<UUID> owners = plugin.storage().distinctOwners();
        int[] suspendedTotal = {0};
        int[] reactivatedTotal = {0};
        List<UUID> offlineOwners = new ArrayList<>();

        for (UUID owner : owners) {
            Player online = Bukkit.getPlayer(owner);
            if (online != null && online.isOnline()) {
                ReconciliationPlan plan = reconcilePlayer(online, true);
                suspendedTotal[0] += plan.toSuspend().size();
                reactivatedTotal[0] += plan.toReactivate().size();
            } else {
                offlineOwners.add(owner);
            }
        }

        boolean expiryEnabled = plugin.getConfig().getBoolean("rank-expiry.enabled", true);
        if (offlineOwners.isEmpty() || !expiryEnabled || !plugin.luckPermsHook().isAvailable()) {
            plugin.storage().flushIfDirtyAsync();
            if (callback != null) {
                callback.accept(new SyncSummary(owners.size(), suspendedTotal[0], reactivatedTotal[0]));
            }
            return;
        }

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            Map<UUID, LuckPermsHook.OfflineUserData> loaded = new HashMap<>();
            for (UUID uuid : offlineOwners) {
                try {
                    Optional<LuckPermsHook.OfflineUserData> data = plugin.luckPermsHook()
                            .loadUserDataAsync(uuid)
                            .orTimeout(5, TimeUnit.SECONDS)
                            .join();
                    data.ifPresent(d -> loaded.put(uuid, d));
                } catch (Exception ex) {
                    plugin.getLogger().warning("Impossibile verificare il rank offline per " + uuid + ": " + ex.getMessage());
                }
            }

            plugin.getServer().getScheduler().runTask(plugin, () -> {
                for (Map.Entry<UUID, LuckPermsHook.OfflineUserData> entry : loaded.entrySet()) {
                    UUID uuid = entry.getKey();
                    Player onlineNow = Bukkit.getPlayer(uuid);
                    ReconciliationPlan plan;
                    if (onlineNow != null && onlineNow.isOnline()) {
                        plan = reconcilePlayer(onlineNow, true);
                    } else {
                        RankProfile rank = plugin.rankManager().resolveOffline(entry.getValue());
                        if (rank == null) continue;
                        plan = applyReconciliation(uuid, null, rank, null);
                    }
                    suspendedTotal[0] += plan.toSuspend().size();
                    reactivatedTotal[0] += plan.toReactivate().size();
                }
                plugin.storage().flushIfDirtyAsync();
                if (callback != null) {
                    callback.accept(new SyncSummary(owners.size(), suspendedTotal[0], reactivatedTotal[0]));
                }
            });
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            if (plugin.storage().countOwned(player.getUniqueId()) == 0) return;

            ReconciliationPlan plan = reconcilePlayer(player, false);
            if (!plugin.getConfig().getBoolean("rank-expiry.notify-on-join", true)) return;

            String prefix = plugin.message("prefix");
            if (!plan.toReactivate().isEmpty()) {
                Text.send(player, prefix, plugin.message("rank-warps-reactivated")
                        .replace("%count%", String.valueOf(plan.toReactivate().size())));
                Text.playSound(player, "block.amethyst_block.chime", 0.8f, 1.25f);
            } else if (plan.totalSuspendedAfter() > 0) {
                Text.send(player, prefix, plugin.message("rank-warps-suspended-join")
                        .replace("%suspended%", String.valueOf(plan.totalSuspendedAfter()))
                        .replace("%active%", String.valueOf(plan.totalActiveAfter()))
                        .replace("%store_url%", plugin.rankManager().storeUrl()));
            }
        }, 40L);
    }
}
