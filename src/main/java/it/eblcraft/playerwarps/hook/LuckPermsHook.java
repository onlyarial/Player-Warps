package it.eblcraft.playerwarps.hook;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.event.EventSubscription;
import net.luckperms.api.event.user.UserDataRecalculateEvent;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.luckperms.api.query.QueryOptions;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

public final class LuckPermsHook {
    public record OfflineUserData(Set<String> groups, Map<String, Boolean> permissions) {
        public boolean hasPermission(String node) {
            if (node == null) return false;
            return Boolean.TRUE.equals(permissions.get(node.toLowerCase(Locale.ROOT)));
        }

        public List<String> grantedPermissions() {
            List<String> granted = new ArrayList<>();
            for (Map.Entry<String, Boolean> entry : permissions.entrySet()) {
                if (Boolean.TRUE.equals(entry.getValue())) {
                    granted.add(entry.getKey());
                }
            }
            return granted;
        }
    }

    private LuckPerms luckPerms;
    private AutoCloseable recalculateSubscription;

    public void setup() {
        shutdown();
        luckPerms = null;
        if (!Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) return;
        RegisteredServiceProvider<LuckPerms> provider =
                Bukkit.getServicesManager().getRegistration(LuckPerms.class);
        if (provider != null) {
            luckPerms = provider.getProvider();
        }
    }

    public void shutdown() {
        if (recalculateSubscription != null) {
            try {
                recalculateSubscription.close();
            } catch (Exception ignored) {
                // Ignore subscription close errors during reload/disable
            }
            recalculateSubscription = null;
        }
    }

    public boolean isAvailable() {
        return luckPerms != null;
    }

    public Set<String> getPlayerGroups(Player player) {
        if (luckPerms == null || player == null) return Collections.emptySet();
        User user = luckPerms.getUserManager().getUser(player.getUniqueId());
        if (user == null) return Collections.emptySet();

        Set<String> groups = new HashSet<>();
        String primary = user.getPrimaryGroup();
        if (primary != null && !primary.isBlank()) {
            groups.add(primary.toLowerCase(Locale.ROOT));
        }
        QueryOptions opts = luckPerms.getContextManager().getQueryOptions(user)
                .orElseGet(() -> luckPerms.getContextManager().getStaticQueryOptions());
        for (Group inherited : user.getInheritedGroups(opts)) {
            String name = inherited.getName();
            if (name != null && !name.isBlank()) {
                groups.add(name.toLowerCase(Locale.ROOT));
            }
        }
        return groups;
    }

    public void subscribeToRecalculate(Plugin plugin, BiConsumer<UUID, OfflineUserData> listener) {
        shutdown();
        if (luckPerms == null || plugin == null || listener == null) return;
        EventSubscription<UserDataRecalculateEvent> sub = luckPerms.getEventBus().subscribe(
                plugin,
                UserDataRecalculateEvent.class,
                event -> {
                    User user = event.getUser();
                    if (user == null) return;
                    OfflineUserData data = extractUserData(user);
                    listener.accept(user.getUniqueId(), data);
                }
        );
        this.recalculateSubscription = sub;
    }

    public CompletableFuture<Optional<OfflineUserData>> loadUserDataAsync(UUID uuid) {
        if (luckPerms == null || uuid == null) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        if (luckPerms.getUserManager().isLoaded(uuid)) {
            User cached = luckPerms.getUserManager().getUser(uuid);
            if (cached == null) {
                return CompletableFuture.completedFuture(Optional.empty());
            }
            cached.auditTemporaryNodes();
            return CompletableFuture.completedFuture(Optional.of(extractUserData(cached)));
        }
        return luckPerms.getUserManager().loadUser(uuid)
                .thenApply(user -> {
                    if (user == null) return Optional.<OfflineUserData>empty();
                    try {
                        user.auditTemporaryNodes();
                        return Optional.of(extractUserData(user));
                    } finally {
                        luckPerms.getUserManager().cleanupUser(user);
                    }
                })
                .exceptionally(ex -> Optional.empty());
    }

    private OfflineUserData extractUserData(User user) {
        QueryOptions opts = luckPerms.getContextManager().getQueryOptions(user)
                .orElseGet(() -> luckPerms.getContextManager().getStaticQueryOptions());

        Set<String> groups = new HashSet<>();
        String primary = user.getPrimaryGroup();
        if (primary != null && !primary.isBlank()) {
            groups.add(primary.toLowerCase(Locale.ROOT));
        }
        for (Group inherited : user.getInheritedGroups(opts)) {
            String name = inherited.getName();
            if (name != null && !name.isBlank()) {
                groups.add(name.toLowerCase(Locale.ROOT));
            }
        }

        Map<String, Boolean> perms = new HashMap<>();
        for (Map.Entry<String, Boolean> entry : user.getCachedData().getPermissionData(opts).getPermissionMap().entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                perms.put(entry.getKey().toLowerCase(Locale.ROOT), entry.getValue());
            }
        }
        return new OfflineUserData(Set.copyOf(groups), Map.copyOf(perms));
    }
}
