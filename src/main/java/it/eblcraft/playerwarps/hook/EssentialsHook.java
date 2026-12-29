package it.eblcraft.playerwarps.hook;

import com.earth2me.essentials.User;
import it.eblcraft.playerwarps.PlayerWarps;
import it.eblcraft.playerwarps.model.ServerWarp;
import net.ess3.api.IEssentials;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

public final class EssentialsHook {
    private final PlayerWarps plugin;
    private IEssentials essentials;

    public EssentialsHook(PlayerWarps plugin) {
        this.plugin = plugin;
    }

    public void setup() {
        essentials = null;
        if (!Bukkit.getPluginManager().isPluginEnabled("Essentials")) return;
        Plugin raw = Bukkit.getPluginManager().getPlugin("Essentials");
        if (raw instanceof IEssentials ess) {
            this.essentials = ess;
        }
    }

    public boolean isAvailable() {
        return essentials != null && plugin.getConfig().getBoolean("server-warps.enabled", true);
    }

    public boolean canAccessWarp(Player player, String warpName) {
        if (essentials == null || player == null || warpName == null || warpName.isBlank()) return false;

        boolean isAdmin = player.hasPermission("playerwarps.admin");
        boolean requireBase = plugin.getConfig().getBoolean("server-warps.require-base-permission", true);
        if (requireBase && !isAdmin && !player.hasPermission("essentials.warp")) {
            return false;
        }

        if (isAdmin) return true;

        boolean perWarpPerm;
        try {
            perWarpPerm = essentials.getSettings().getPerWarpPermission();
        } catch (Exception ex) {
            perWarpPerm = false;
        }

        if (!perWarpPerm) return true;

        String lowerName = warpName.toLowerCase(Locale.ROOT);
        User user = essentials.getUser(player);
        if (user != null) {
            return user.isAuthorized("essentials.warps." + warpName)
                    || user.isAuthorized("essentials.warps." + lowerName);
        }
        return player.hasPermission("essentials.warps." + lowerName)
                || player.hasPermission("essentials.warps." + warpName)
                || player.hasPermission("essentials.warps.*");
    }

    public List<ServerWarp> getAccessibleWarps(Player player) {
        if (!isAvailable() || player == null) return List.of();

        Set<String> hidden = new HashSet<>();
        for (String h : plugin.getConfig().getStringList("server-warps.hidden-warps")) {
            if (h != null && !h.isBlank()) {
                hidden.add(h.toLowerCase(Locale.ROOT));
            }
        }

        Collection<String> names = essentials.getWarps().getList();
        if (names == null || names.isEmpty()) return List.of();

        List<ServerWarp> result = new ArrayList<>();
        for (String warpName : names) {
            if (warpName == null || warpName.isBlank()) continue;
            String lower = warpName.toLowerCase(Locale.ROOT);
            if (hidden.contains(lower)) continue;
            if (!canAccessWarp(player, warpName)) continue;

            Location location;
            try {
                location = essentials.getWarps().getWarp(warpName);
            } catch (Exception ex) {
                continue;
            }
            if (location == null || location.getWorld() == null) continue;

            result.add(buildServerWarp(warpName, lower, location));
        }

        result.sort(Comparator.comparingInt(ServerWarp::order)
                .thenComparing(ServerWarp::id, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    public Optional<ServerWarp> getAccessibleWarp(Player player, String warpId) {
        if (!isAvailable() || player == null || warpId == null || warpId.isBlank()) return Optional.empty();
        for (ServerWarp warp : getAccessibleWarps(player)) {
            if (warp.id().equalsIgnoreCase(warpId)) {
                return Optional.of(warp);
            }
        }
        return Optional.empty();
    }

    public void teleportViaEssentials(Player player, String warpName) {
        if (player == null || warpName == null || warpName.isBlank()) return;
        player.performCommand("essentials:warp " + warpName);
    }

    private ServerWarp buildServerWarp(String warpName, String lowerKey, Location location) {
        ConfigurationSection overrides = plugin.getConfig().getConfigurationSection("server-warps.overrides." + lowerKey);

        String displayName = formatDefaultName(warpName);
        Material icon = guessDefaultIcon(lowerKey);
        String headTexture = null;
        List<String> descriptionLines = List.of();
        int order = 100;

        if (overrides != null) {
            String customName = overrides.getString("name");
            if (customName != null && !customName.isBlank()) {
                displayName = customName;
            }
            String customIcon = overrides.getString("icon");
            if (customIcon != null && !customIcon.isBlank()) {
                Material matched = Material.matchMaterial(customIcon);
                if (matched != null) icon = matched;
            }
            headTexture = overrides.getString("head-texture", null);
            if (headTexture != null && headTexture.isBlank()) headTexture = null;

            List<String> desc = overrides.getStringList("description");
            if (!desc.isEmpty()) descriptionLines = desc;
            order = overrides.getInt("order", 100);
        }

        return new ServerWarp(warpName, displayName, location, icon, headTexture, descriptionLines, order);
    }

    private Material guessDefaultIcon(String lowerName) {
        if (lowerName.contains("spawn") || lowerName.contains("hub") || lowerName.contains("lobby")) {
            return Material.NETHER_STAR;
        }
        if (lowerName.contains("shop") || lowerName.contains("mercato") || lowerName.contains("negozio") || lowerName.contains("store")) {
            return Material.EMERALD;
        }
        if (lowerName.contains("pvp") || lowerName.contains("arena") || lowerName.contains("duel")) {
            return Material.DIAMOND_SWORD;
        }
        if (lowerName.contains("crate") || lowerName.contains("casse") || lowerName.contains("key") || lowerName.contains("chiav")) {
            return Material.CHEST;
        }
        if (lowerName.contains("end")) {
            return Material.ENDER_EYE;
        }
        if (lowerName.contains("nether")) {
            return Material.NETHERRACK;
        }
        if (lowerName.contains("farm") || lowerName.contains("exp") || lowerName.contains("xp")) {
            return Material.EXPERIENCE_BOTTLE;
        }
        if (lowerName.contains("event") || lowerName.contains("evento")) {
            return Material.FIREWORK_ROCKET;
        }
        if (lowerName.contains("vip") || lowerName.contains("rank") || lowerName.contains("netherite")) {
            return Material.NETHERITE_INGOT;
        }
        if (lowerName.contains("diamante") || lowerName.contains("diamond")) {
            return Material.DIAMOND;
        }
        Material fallback = Material.matchMaterial(plugin.getConfig().getString("server-warps.default-icon", "LODESTONE"));
        return fallback != null ? fallback : Material.LODESTONE;
    }

    private String formatDefaultName(String raw) {
        String spaced = raw.replace('_', ' ').replace('-', ' ').trim();
        if (spaced.isEmpty()) return raw;
        String[] parts = spaced.split("\\s+");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) out.append(' ');
            String part = parts[i];
            if (part.isEmpty()) continue;
            out.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) out.append(part.substring(1));
        }
        return out.toString();
    }
}
