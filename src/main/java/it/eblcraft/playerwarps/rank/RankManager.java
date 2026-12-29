package it.eblcraft.playerwarps.rank;

import it.eblcraft.playerwarps.PlayerWarps;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

public final class RankManager {
    private static final String LIMIT_PREFIX = "playerwarps.limit.";

    private final PlayerWarps plugin;
    private RankProfile defaultProfile;
    private List<RankProfile> tiers = List.of();
    private String storeUrl = "https://store.eblcraft.it";

    public RankManager(PlayerWarps plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        this.storeUrl = plugin.getConfig().getString("ranks.store-url", "https://store.eblcraft.it");

        int fallbackDelay = plugin.getConfig().getInt("settings.teleport-delay-seconds", 3);
        int fallbackCooldown = plugin.getConfig().getInt("settings.teleport-cooldown-seconds", 0);
        int fallbackDescLines = plugin.getConfig().getInt("settings.max-description-lines", 4);

        ConfigurationSection defaultSection = plugin.getConfig().getConfigurationSection("ranks.default");
        this.defaultProfile = readProfile(
                "default",
                0,
                defaultSection,
                "default",
                null,
                "<#B8C8D4>Utente</#B8C8D4>",
                "",
                0,
                fallbackDelay,
                fallbackCooldown,
                false,
                false,
                false,
                false,
                false,
                fallbackDescLines,
                false
        );

        List<RankProfile> loaded = new ArrayList<>();
        ConfigurationSection tiersSection = plugin.getConfig().getConfigurationSection("ranks.tiers");
        if (tiersSection != null) {
            for (String id : tiersSection.getKeys(false)) {
                ConfigurationSection section = tiersSection.getConfigurationSection(id);
                if (section == null) continue;
                RankProfile profile = readProfile(
                        id.toLowerCase(Locale.ROOT),
                        section.getInt("priority", 10),
                        section,
                        section.getString("group", id),
                        section.getString("permission", "playerwarps.rank." + id.toLowerCase(Locale.ROOT)),
                        section.getString("display-name", id),
                        section.getString("badge", ""),
                        section.getInt("max-warps", 1),
                        section.getInt("teleport-delay-seconds", fallbackDelay),
                        section.getInt("teleport-cooldown-seconds", fallbackCooldown),
                        section.getBoolean("allow-colors", false),
                        section.getBoolean("allow-hex", false),
                        section.contains("allow-sponsored")
                                ? section.getBoolean("allow-sponsored", false)
                                : section.getBoolean("allow-featured", false),
                        section.getBoolean("allow-custom-icon", true),
                        section.getBoolean("allow-description", true),
                        section.getInt("max-description-lines", fallbackDescLines),
                        true
                );
                loaded.add(profile);
            }
        }
        loaded.sort(Comparator.comparingInt(RankProfile::priority).reversed());
        this.tiers = List.copyOf(loaded);
    }

    public RankProfile resolve(Player player) {
        if (player == null) return defaultProfile;

        boolean isAdmin = player.hasPermission("playerwarps.admin");
        Set<String> groups = new HashSet<>();
        if (plugin.luckPermsHook().isAvailable()) {
            groups.addAll(plugin.luckPermsHook().getPlayerGroups(player));
        }
        if (groups.isEmpty()) {
            groups.addAll(plugin.vaultHook().getPlayerGroups(player));
        }

        List<String> grantedPerms = new ArrayList<>();
        for (PermissionAttachmentInfo info : player.getEffectivePermissions()) {
            if (info.getValue()) {
                grantedPerms.add(info.getPermission().toLowerCase(Locale.ROOT));
            }
        }

        int fallbackPermLimit = plugin.getConfig().getInt("settings.fallback-permission-limit", 1);
        int fallbackDescLines = plugin.getConfig().getInt("settings.max-description-lines", 4);

        return resolveFromInputs(
                isAdmin,
                groups,
                player::hasPermission,
                grantedPerms,
                defaultProfile,
                tiers,
                fallbackPermLimit,
                fallbackDescLines
        );
    }

    public RankProfile resolveOffline(it.eblcraft.playerwarps.hook.LuckPermsHook.OfflineUserData data) {
        if (data == null) return null;
        int fallbackPermLimit = plugin.getConfig().getInt("settings.fallback-permission-limit", 1);
        int fallbackDescLines = plugin.getConfig().getInt("settings.max-description-lines", 4);
        return resolveFromInputs(
                data.hasPermission("playerwarps.admin"),
                data.groups(),
                data::hasPermission,
                data.grantedPermissions(),
                defaultProfile,
                tiers,
                fallbackPermLimit,
                fallbackDescLines
        );
    }

    public static RankProfile resolveFromInputs(
            boolean isAdmin,
            Set<String> rawGroups,
            Predicate<String> hasPermission,
            Collection<String> grantedPermissions,
            RankProfile defaultProfile,
            List<RankProfile> tiers,
            int fallbackPermissionLimit,
            int fallbackDescriptionLines
    ) {
        if (isAdmin) {
            return new RankProfile(
                    "admin",
                    Integer.MAX_VALUE,
                    "admin",
                    "playerwarps.admin",
                    "<gradient:#F5A347:#EF4444><b>Staff</b></gradient>",
                    "<gradient:#F5A347:#EF4444>✦</gradient>",
                    -1,
                    0,
                    0,
                    true,
                    true,
                    true,
                    true,
                    true,
                    -1,
                    true
            );
        }

        Set<String> groups = new HashSet<>();
        if (rawGroups != null) {
            for (String g : rawGroups) {
                if (g != null && !g.isBlank()) {
                    groups.add(g.toLowerCase(Locale.ROOT));
                }
            }
        }

        RankProfile matched = null;
        if (tiers != null) {
            List<RankProfile> sorted = new ArrayList<>(tiers);
            sorted.sort(Comparator.comparingInt(RankProfile::priority).reversed());
            for (RankProfile tier : sorted) {
                boolean permMatch = tier.permission() != null
                        && !tier.permission().isBlank()
                        && hasPermission.test(tier.permission());
                boolean groupMatch = (tier.groupName() != null && groups.contains(tier.groupName().toLowerCase(Locale.ROOT)))
                        || groups.contains(tier.id().toLowerCase(Locale.ROOT));
                if (permMatch || groupMatch) {
                    matched = tier;
                    break;
                }
            }
        }

        RankProfile base = matched != null ? matched : defaultProfile;

        int maxWarps = base.maxWarps();
        int delay = base.teleportDelaySeconds();
        int cooldown = base.teleportCooldownSeconds();
        boolean allowColors = base.allowColors();
        boolean allowHex = base.allowHex();
        boolean allowFeatured = base.allowFeatured();
        boolean allowCustomIcon = base.allowCustomIcon();
        boolean allowDescription = base.allowDescription();
        int maxDescLines = base.maxDescriptionLines();
        boolean ranked = base.ranked();

        if (hasPermission.test("playerwarps.limit.unlimited")) {
            maxWarps = -1;
            ranked = true;
        } else if (grantedPermissions != null) {
            for (String perm : grantedPermissions) {
                if (perm == null) continue;
                String lower = perm.toLowerCase(Locale.ROOT);
                if (!lower.startsWith(LIMIT_PREFIX)) continue;
                String suffix = lower.substring(LIMIT_PREFIX.length());
                if (suffix.equals("unlimited")) {
                    maxWarps = -1;
                    ranked = true;
                    break;
                }
                try {
                    int value = Integer.parseInt(suffix);
                    if (value > 0 && maxWarps >= 0 && value > maxWarps) {
                        maxWarps = value;
                        ranked = true;
                    }
                } catch (NumberFormatException ignored) {
                    // Ignore non-numeric limit permission nodes
                }
            }
        }

        if (hasPermission.test("playerwarps.set") && maxWarps == 0) {
            maxWarps = Math.max(1, fallbackPermissionLimit);
            ranked = true;
        }
        if (hasPermission.test("playerwarps.hex")) {
            allowColors = true;
            allowHex = true;
        } else if (hasPermission.test("playerwarps.color")) {
            allowColors = true;
        }
        if (hasPermission.test("playerwarps.feature") || hasPermission.test("playerwarps.setfeatured")) {
            allowFeatured = true;
        }
        if (hasPermission.test("playerwarps.seticon")) {
            allowCustomIcon = true;
        }
        if (hasPermission.test("playerwarps.description")) {
            allowDescription = true;
            if (maxDescLines <= 0) {
                maxDescLines = fallbackDescriptionLines;
            }
        }
        if (hasPermission.test("playerwarps.bypass.delay")) {
            delay = 0;
        }
        if (hasPermission.test("playerwarps.bypass.cooldown")) {
            cooldown = 0;
        }

        return new RankProfile(
                base.id(),
                base.priority(),
                base.groupName(),
                base.permission(),
                base.displayName(),
                base.badge(),
                maxWarps,
                Math.max(0, delay),
                Math.max(0, cooldown),
                allowColors,
                allowHex,
                allowFeatured,
                allowCustomIcon,
                allowDescription,
                maxDescLines,
                ranked
        );
    }

    public boolean canCreate(Player player) {
        return resolve(player).canCreate();
    }

    public boolean canManage(Player player) {
        if (player == null) return false;
        return canCreate(player)
                || plugin.storage().countOwned(player.getUniqueId()) > 0
                || player.hasPermission("playerwarps.manage")
                || player.hasPermission("playerwarps.admin");
    }

    public boolean canFeature(Player player) {
        return resolve(player).allowFeatured();
    }

    public boolean canSponsor(Player player) {
        if (player == null) return false;
        if (!plugin.getConfig().getBoolean("sponsored.enabled", true)) return false;
        if (player.hasPermission("playerwarps.admin")) return true;
        if (plugin.getConfig().getBoolean("sponsored.require-rank-perk", false)) {
            return resolve(player).allowFeatured();
        }
        return player.hasPermission("playerwarps.sponsor");
    }

    public boolean canBypassCost(Player player) {
        return player.hasPermission("playerwarps.admin") || player.hasPermission("playerwarps.bypass.cost");
    }

    public String storeUrl() {
        return storeUrl;
    }

    public List<RankProfile> configuredTiers() {
        return tiers;
    }

    public RankProfile defaultProfile() {
        return defaultProfile;
    }

    private RankProfile readProfile(
            String id,
            int priority,
            ConfigurationSection section,
            String defGroup,
            String defPermission,
            String defDisplayName,
            String defBadge,
            int defMaxWarps,
            int defDelay,
            int defCooldown,
            boolean defColors,
            boolean defHex,
            boolean defFeatured,
            boolean defCustomIcon,
            boolean defDescription,
            int defMaxDescLines,
            boolean ranked
    ) {
        if (section == null) {
            return new RankProfile(id, priority, defGroup, defPermission, defDisplayName, defBadge,
                    defMaxWarps, defDelay, defCooldown, defColors, defHex, defFeatured,
                    defCustomIcon, defDescription, defMaxDescLines, ranked);
        }
        return new RankProfile(
                id,
                priority,
                section.getString("group", defGroup),
                section.getString("permission", defPermission),
                section.getString("display-name", defDisplayName),
                section.getString("badge", defBadge),
                section.getInt("max-warps", defMaxWarps),
                section.getInt("teleport-delay-seconds", defDelay),
                section.getInt("teleport-cooldown-seconds", defCooldown),
                section.getBoolean("allow-colors", defColors),
                section.getBoolean("allow-hex", defHex),
                section.getBoolean("allow-featured", defFeatured),
                section.getBoolean("allow-custom-icon", defCustomIcon),
                section.getBoolean("allow-description", defDescription),
                section.getInt("max-description-lines", defMaxDescLines),
                ranked
        );
    }
}
