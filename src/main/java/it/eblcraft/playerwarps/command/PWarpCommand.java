package it.eblcraft.playerwarps.command;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import it.eblcraft.playerwarps.PlayerWarps;
import it.eblcraft.playerwarps.model.PlayerWarp;
import it.eblcraft.playerwarps.rank.RankProfile;
import it.eblcraft.playerwarps.util.SafeLocation;
import it.eblcraft.playerwarps.util.Text;
import it.eblcraft.playerwarps.util.WarpCosts;
import it.eblcraft.playerwarps.util.WarpNames;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public class PWarpCommand implements CommandExecutor, TabCompleter {
    private static final long FEATURE_CONFIRM_MS = 30_000L;

    private final PlayerWarps plugin;
    private final Map<UUID, PendingFeature> pendingFeatures = new HashMap<>();

    public PWarpCommand(PlayerWarps plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String prefix = msg("prefix");
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                Text.send(sender, prefix, msg("player-only"));
                return true;
            }
            if (!player.hasPermission("playerwarps.gui")) {
                Text.send(player, prefix, msg("no-permission"));
                return true;
            }
            plugin.warpGui().openBrowse(player, 0);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help", "aiuto" -> sendHelp(sender, label, args);
            case "list", "menu", "gui", "lista" -> {
                if (!(sender instanceof Player player)) {
                    Text.send(sender, prefix, msg("player-only"));
                    return true;
                }
                if (!player.hasPermission("playerwarps.gui")) {
                    Text.send(player, prefix, msg("no-permission"));
                    return true;
                }
                plugin.warpGui().openBrowse(player, 0);
            }
            case "server", "official", "essentials", "ufficiali" -> openServerWarps(sender);
            case "set", "create", "crea", "imposta" -> set(sender, args);
            case "delete", "del", "remove", "elimina", "rimuovi" -> delete(sender, args);
            case "rename", "rinomina" -> rename(sender, args);
            case "move", "setloc", "sposta" -> move(sender, args);
            case "seticon", "icon", "icona" -> setIcon(sender, args);
            case "favorite", "fav", "preferito", "preferiti" -> favorite(sender, args);
            case "description", "desc", "setdesc", "descrizione" -> description(sender, args);
            case "manage", "gestisci", "miei" -> manage(sender);
            case "edit", "modifica" -> edit(sender, args);
            case "feature", "setfeatured", "evidenza" -> feature(sender, args);
            case "unfeature", "rimuovievidenza" -> unfeature(sender, args);
            case "info" -> info(sender, args);
            case "reload", "ricarica" -> {
                if (!sender.hasPermission("playerwarps.admin")) {
                    Text.send(sender, prefix, msg("no-permission"));
                    return true;
                }
                plugin.reloadEverything();
                Text.send(sender, prefix, msg("reloaded"));
            }
            default -> warp(sender, WarpNames.join(args, 0));
        }
        return true;
    }

    private void openServerWarps(CommandSender sender) {
        String prefix = msg("prefix");
        if (!(sender instanceof Player player)) {
            Text.send(sender, prefix, msg("player-only"));
            return;
        }
        if (!player.hasPermission("playerwarps.gui") || !player.hasPermission("playerwarps.serverwarps")) {
            Text.send(player, prefix, msg("no-permission"));
            return;
        }
        if (!plugin.essentialsHook().isAvailable()) {
            Text.send(player, prefix, msg("essentials-unavailable"));
            return;
        }
        plugin.warpGui().openServerWarps(player, 0);
    }

    private void set(CommandSender sender, String[] args) {
        String prefix = msg("prefix");
        if (!(sender instanceof Player player)) {
            Text.send(sender, prefix, msg("player-only"));
            return;
        }
        RankProfile rank = plugin.rankManager().resolve(player);
        boolean isAdmin = player.hasPermission("playerwarps.admin");
        if (!isAdmin && !rank.canCreate()) {
            Text.send(player, prefix, msg("rank-required").replace("%store_url%", plugin.rankManager().storeUrl()));
            Text.playSound(player, "entity.villager.no", 0.7f, 1.0f);
            return;
        }
        if (args.length < 2) {
            Text.send(player, prefix, msg("usage-set"));
            return;
        }

        String rawName = WarpNames.join(args, 1);
        String name = Text.sanitizePlayerInput(rawName, rank.allowColors(), rank.allowHex(), isAdmin);
        if (!validName(name)) {
            Text.send(player, prefix, msg("invalid-name"));
            return;
        }
        if (WarpNames.isReserved(name)) {
            Text.send(player, prefix, msg("reserved-name"));
            return;
        }
        if (plugin.storage().exists(name)) {
            Text.send(player, prefix, msg("warp-exists"));
            return;
        }

        if (!isAdmin && plugin.getConfig().getBoolean("settings.safe-warp.check-on-create", true)
                && !SafeLocation.isSafe(player.getLocation())) {
            Text.send(player, prefix, msg("unsafe-location"));
            Text.playSound(player, "entity.villager.no", 0.7f, 1.0f);
            return;
        }

        int owned = plugin.storage().countOwned(player.getUniqueId());
        if (!isAdmin && !rank.isUnlimited() && owned >= rank.maxWarps()) {
            Text.send(player, prefix, msg("limit-reached")
                    .replace("%owned%", String.valueOf(owned))
                    .replace("%limit%", rank.formattedLimit())
                    .replace("%rank%", rank.displayName())
                    .replace("%store_url%", plugin.rankManager().storeUrl()));
            return;
        }

        WarpCosts.Cost cost = WarpCosts.readCreateCost(plugin);
        if (!plugin.rankManager().canBypassCost(player)
                && plugin.getConfig().getBoolean("costs.enabled", false)
                && !cost.isEmpty()) {
            String prettyCost = WarpCosts.pretty(plugin, cost);
            WarpCosts.PaymentResult result = WarpCosts.pay(plugin, player, cost);
            if (result != WarpCosts.PaymentResult.PAID) {
                Text.send(player, prefix, costFailureMessage(result, "cost-missing").replace("%cost%", prettyCost));
                return;
            }
            Text.send(player, prefix, msg("cost-taken").replace("%cost%", prettyCost));
        }

        Material icon = Material.matchMaterial(plugin.getConfig().getString("settings.default-icon", "ENDER_PEARL"));
        if (icon == null) icon = Material.ENDER_PEARL;
        PlayerWarp warp = new PlayerWarp(name, player.getUniqueId(), player.getName(), player.getLocation(), icon, System.currentTimeMillis())
                .withRankBadge(rank.badge());
        plugin.storage().addWarp(warp);
        Text.playSound(player, "entity.player.levelup", 0.6f, 1.4f);
        Text.send(player, prefix, msg("warp-created")
                .replace("%warp%", name)
                .replace("%warp_plain%", Text.stripFormatting(name)));
    }

    private void delete(CommandSender sender, String[] args) {
        String prefix = msg("prefix");
        if (!(sender instanceof Player player)) {
            Text.send(sender, prefix, msg("player-only"));
            return;
        }
        if (args.length < 2) {
            Text.send(player, prefix, msg("usage-delete"));
            return;
        }
        Optional<PlayerWarp> optional = plugin.storage().getWarp(WarpNames.join(args, 1));
        if (optional.isEmpty()) {
            Text.send(player, prefix, msg("warp-not-found"));
            return;
        }
        PlayerWarp warp = optional.get();
        if (!warp.ownerUuid().equals(player.getUniqueId()) && !player.hasPermission("playerwarps.admin")) {
            Text.send(player, prefix, msg("not-owner"));
            return;
        }
        plugin.storage().removeWarp(warp.name());
        Text.send(player, prefix, msg("warp-deleted").replace("%warp%", warp.name()));
    }

    private void rename(CommandSender sender, String[] args) {
        String prefix = msg("prefix");
        if (!(sender instanceof Player player)) {
            Text.send(sender, prefix, msg("player-only"));
            return;
        }
        if (args.length < 3) {
            Text.send(player, prefix, msg("usage-rename"));
            return;
        }

        RenameParts parts = parseRename(args);
        if (parts == null) {
            Text.send(player, prefix, msg("usage-rename"));
            return;
        }

        Optional<PlayerWarp> optional = plugin.storage().getWarp(parts.oldName());
        if (optional.isEmpty()) {
            Text.send(player, prefix, msg("warp-not-found"));
            return;
        }

        PlayerWarp warp = optional.get();
        boolean isAdmin = player.hasPermission("playerwarps.admin");
        if (!warp.ownerUuid().equals(player.getUniqueId()) && !isAdmin) {
            Text.send(player, prefix, msg("not-owner"));
            return;
        }

        RankProfile rank = plugin.rankManager().resolve(player);
        if (!isAdmin && !rank.ranked() && !player.hasPermission("playerwarps.rename")) {
            Text.send(player, prefix, msg("rank-required").replace("%store_url%", plugin.rankManager().storeUrl()));
            return;
        }

        String newName = Text.sanitizePlayerInput(parts.newName(), rank.allowColors(), rank.allowHex(), isAdmin);
        if (!validName(newName)) {
            Text.send(player, prefix, msg("invalid-name"));
            return;
        }
        if (WarpNames.isReserved(newName)) {
            Text.send(player, prefix, msg("reserved-name"));
            return;
        }

        String oldNorm = WarpNames.normalize(warp.name());
        String newNorm = WarpNames.normalize(newName);
        if (!oldNorm.equals(newNorm) && plugin.storage().exists(newName)) {
            Text.send(player, prefix, msg("warp-exists"));
            return;
        }

        plugin.storage().replaceWarp(warp.name(), warp.renamed(newName));
        Text.send(player, prefix, msg("warp-renamed").replace("%old%", warp.name()).replace("%new%", newName));
    }

    private void move(CommandSender sender, String[] args) {
        String prefix = msg("prefix");
        if (!(sender instanceof Player player)) {
            Text.send(sender, prefix, msg("player-only"));
            return;
        }
        if (args.length < 2) {
            Text.send(player, prefix, msg("usage-move"));
            return;
        }
        Optional<PlayerWarp> optional = plugin.storage().getWarp(WarpNames.join(args, 1));
        if (optional.isEmpty()) {
            Text.send(player, prefix, msg("warp-not-found"));
            return;
        }
        PlayerWarp warp = optional.get();
        boolean isAdmin = player.hasPermission("playerwarps.admin");
        if (!warp.ownerUuid().equals(player.getUniqueId()) && !isAdmin) {
            Text.send(player, prefix, msg("not-owner"));
            return;
        }
        if (!isAdmin && plugin.getConfig().getBoolean("settings.safe-warp.check-on-create", true)
                && !SafeLocation.isSafe(player.getLocation())) {
            Text.send(player, prefix, msg("unsafe-location"));
            return;
        }
        PlayerWarp updated = warp.withLocation(player.getLocation());
        plugin.storage().replaceWarp(warp.name(), updated);
        Text.playSound(player, "entity.enderman.teleport", 0.7f, 1.3f);
        Text.send(player, prefix, msg("warp-moved").replace("%warp%", updated.name()));
    }

    private void setIcon(CommandSender sender, String[] args) {
        String prefix = msg("prefix");
        if (!(sender instanceof Player player)) {
            Text.send(sender, prefix, msg("player-only"));
            return;
        }
        RankProfile rank = plugin.rankManager().resolve(player);
        boolean isAdmin = player.hasPermission("playerwarps.admin");
        if (!isAdmin && !rank.allowCustomIcon()) {
            Text.send(player, prefix, msg("rank-perk-locked").replace("%store_url%", plugin.rankManager().storeUrl()));
            return;
        }
        if (args.length < 2) {
            Text.send(player, prefix, msg("usage-seticon"));
            return;
        }
        Optional<PlayerWarp> optional = plugin.storage().getWarp(WarpNames.join(args, 1));
        if (optional.isEmpty()) {
            Text.send(player, prefix, msg("warp-not-found"));
            return;
        }
        PlayerWarp warp = optional.get();
        if (!warp.ownerUuid().equals(player.getUniqueId()) && !isAdmin) {
            Text.send(player, prefix, msg("not-owner"));
            return;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            Text.send(player, prefix, msg("seticon-empty-hand"));
            return;
        }
        PlayerWarp updated = applyIconFromItem(warp, hand);
        plugin.storage().replaceWarp(warp.name(), updated);
        Text.send(player, prefix, msg("icon-updated").replace("%warp%", updated.name()));
    }

    public PlayerWarp applyIconFromItem(PlayerWarp warp, ItemStack item) {
        Material type = item.getType();
        String headOwner = null;
        UUID headOwnerUuid = null;
        String headTexture = null;

        if (type == Material.PLAYER_HEAD || type == Material.PLAYER_WALL_HEAD) {
            ItemMeta meta = item.getItemMeta();
            if (meta instanceof SkullMeta skullMeta) {
                PlayerProfile profile = skullMeta.getPlayerProfile();
                if (profile != null) {
                    headOwnerUuid = profile.getId();
                    headOwner = profile.getName();
                    for (ProfileProperty prop : profile.getProperties()) {
                        if ("textures".equals(prop.getName()) && prop.getValue() != null && !prop.getValue().isBlank()) {
                            headTexture = prop.getValue();
                            break;
                        }
                    }
                }
                if (headOwner == null && skullMeta.getOwningPlayer() != null) {
                    OfflinePlayer owner = skullMeta.getOwningPlayer();
                    headOwner = owner.getName();
                    if (headOwnerUuid == null) headOwnerUuid = owner.getUniqueId();
                }
            }
        }
        return warp.withIcon(type, headOwner, headOwnerUuid, headTexture);
    }

    private void favorite(CommandSender sender, String[] args) {
        String prefix = msg("prefix");
        if (!(sender instanceof Player player)) {
            Text.send(sender, prefix, msg("player-only"));
            return;
        }
        if (!player.hasPermission("playerwarps.favorite")) {
            Text.send(player, prefix, msg("no-permission"));
            return;
        }
        if (args.length < 2) {
            Text.send(player, prefix, msg("usage-favorite"));
            return;
        }
        Optional<PlayerWarp> optional = plugin.storage().getWarp(WarpNames.join(args, 1));
        if (optional.isEmpty()) {
            Text.send(player, prefix, msg("warp-not-found"));
            return;
        }
        PlayerWarp warp = optional.get();
        boolean nowFavorite = plugin.favorites().toggle(player.getUniqueId(), warp.name());
        Text.send(player, prefix, (nowFavorite ? msg("favorite-added") : msg("favorite-removed")).replace("%warp%", warp.name()));
    }

    private void description(CommandSender sender, String[] args) {
        String prefix = msg("prefix");
        if (!(sender instanceof Player player)) {
            Text.send(sender, prefix, msg("player-only"));
            return;
        }
        RankProfile rank = plugin.rankManager().resolve(player);
        boolean isAdmin = player.hasPermission("playerwarps.admin");
        if (!isAdmin && !rank.allowDescription()) {
            Text.send(player, prefix, msg("rank-perk-locked").replace("%store_url%", plugin.rankManager().storeUrl()));
            return;
        }
        if (args.length < 2) {
            Text.send(player, prefix, msg("usage-description"));
            return;
        }

        DescriptionParts parts = parseDescription(args, player);
        if (parts == null) {
            Text.send(player, prefix, msg("usage-description"));
            return;
        }
        Optional<PlayerWarp> optional = plugin.storage().getWarp(parts.warpName());
        if (optional.isEmpty()) {
            Text.send(player, prefix, msg("warp-not-found"));
            return;
        }
        PlayerWarp warp = optional.get();
        if (!warp.ownerUuid().equals(player.getUniqueId()) && !isAdmin) {
            Text.send(player, prefix, msg("not-owner"));
            return;
        }

        int maxLines = isAdmin ? -1 : rank.maxDescriptionLines();
        List<String> lines = new ArrayList<>(warp.descriptionLines());

        switch (parts.action()) {
            case CLEAR -> {
                plugin.storage().replaceWarp(warp.name(), warp.withDescriptionLines(List.of()));
                Text.send(player, prefix, msg("description-cleared").replace("%warp%", warp.name()));
            }
            case REMOVE -> {
                if (parts.lineNumber() < 1 || parts.lineNumber() > lines.size()) {
                    Text.send(player, prefix, msg("invalid-description-line-number")
                            .replace("%max%", String.valueOf(Math.max(1, lines.size()))));
                    return;
                }
                lines.remove(parts.lineNumber() - 1);
                plugin.storage().replaceWarp(warp.name(), warp.withDescriptionLines(lines));
                Text.send(player, prefix, msg("description-line-removed")
                        .replace("%warp%", warp.name())
                        .replace("%line%", String.valueOf(parts.lineNumber())));
            }
            case ADD -> {
                String sanitized = Text.sanitizePlayerInput(parts.description(), rank.allowColors(), rank.allowHex(), isAdmin);
                if (!validDescriptionLine(sanitized)) {
                    Text.send(player, prefix, msg("invalid-description-line"));
                    return;
                }
                if (maxLines >= 0 && lines.size() >= maxLines) {
                    Text.send(player, prefix, msg("description-lines-limit").replace("%max%", String.valueOf(maxLines)));
                    return;
                }
                lines.add(sanitized);
                plugin.storage().replaceWarp(warp.name(), warp.withDescriptionLines(lines));
                Text.send(player, prefix, msg("description-added")
                        .replace("%warp%", warp.name())
                        .replace("%line%", String.valueOf(lines.size())));
            }
            case SET -> {
                String sanitized = Text.sanitizePlayerInput(parts.description(), rank.allowColors(), rank.allowHex(), isAdmin);
                if (!validDescriptionLine(sanitized)) {
                    Text.send(player, prefix, msg("invalid-description-line"));
                    return;
                }
                if (parts.lineNumber() < 1 || (maxLines >= 0 && parts.lineNumber() > maxLines)) {
                    Text.send(player, prefix, msg("invalid-description-line-number")
                            .replace("%max%", String.valueOf(maxLines < 0 ? 8 : maxLines)));
                    return;
                }
                while (lines.size() < parts.lineNumber()) lines.add("");
                lines.set(parts.lineNumber() - 1, sanitized);
                plugin.storage().replaceWarp(warp.name(), warp.withDescriptionLines(lines));
                Text.send(player, prefix, msg("description-line-set")
                        .replace("%warp%", warp.name())
                        .replace("%line%", String.valueOf(parts.lineNumber())));
            }
            case REPLACE -> {
                String sanitized = Text.sanitizePlayerInput(parts.description(), rank.allowColors(), rank.allowHex(), isAdmin);
                if (!validDescriptionLine(sanitized)) {
                    Text.send(player, prefix, msg("invalid-description-line"));
                    return;
                }
                plugin.storage().replaceWarp(warp.name(), warp.withDescription(sanitized));
                Text.send(player, prefix, msg("description-set").replace("%warp%", warp.name()));
            }
        }
    }

    private void manage(CommandSender sender) {
        String prefix = msg("prefix");
        if (!(sender instanceof Player player)) {
            Text.send(sender, prefix, msg("player-only"));
            return;
        }
        if (!plugin.rankManager().canManage(player)) {
            Text.send(player, prefix, msg("rank-required").replace("%store_url%", plugin.rankManager().storeUrl()));
            Text.playSound(player, "entity.villager.no", 0.7f, 1.0f);
            return;
        }
        plugin.warpGui().openManage(player, 0);
    }

    private void edit(CommandSender sender, String[] args) {
        String prefix = msg("prefix");
        if (!(sender instanceof Player player)) {
            Text.send(sender, prefix, msg("player-only"));
            return;
        }
        if (args.length < 2) {
            String single = onlyOwnedWarpName(player);
            if (single != null) {
                plugin.storage().getWarp(single).ifPresent(w -> plugin.warpGui().openEdit(player, w));
                return;
            }
            Text.send(player, prefix, msg("usage-edit"));
            return;
        }
        Optional<PlayerWarp> optional = plugin.storage().getWarp(WarpNames.join(args, 1));
        if (optional.isEmpty()) {
            Text.send(player, prefix, msg("warp-not-found"));
            return;
        }
        PlayerWarp warp = optional.get();
        if (!warp.ownerUuid().equals(player.getUniqueId()) && !player.hasPermission("playerwarps.admin")) {
            Text.send(player, prefix, msg("not-owner"));
            return;
        }
        plugin.warpGui().openEdit(player, warp);
    }

    private void feature(CommandSender sender, String[] args) {
        String prefix = msg("prefix");
        if (!(sender instanceof Player player)) {
            Text.send(sender, prefix, msg("player-only"));
            return;
        }
        boolean isAdmin = player.hasPermission("playerwarps.admin");
        if (!isAdmin && !plugin.rankManager().canFeature(player)) {
            Text.send(player, prefix, msg("feature-rank-required").replace("%store_url%", plugin.rankManager().storeUrl()));
            return;
        }
        if (!featuredEnabled()) {
            Text.send(player, prefix, msg("feature-disabled"));
            return;
        }
        if (args.length < 2) {
            Text.send(player, prefix, msg("usage-feature"));
            return;
        }
        Optional<PlayerWarp> optional = plugin.storage().getWarp(WarpNames.join(args, 1));
        if (optional.isEmpty()) {
            Text.send(player, prefix, msg("warp-not-found"));
            return;
        }
        PlayerWarp warp = optional.get();
        if (!warp.ownerUuid().equals(player.getUniqueId()) && !isAdmin) {
            Text.send(player, prefix, msg("not-owner"));
            return;
        }

        int maxSlots = plugin.mainGuiConfig().getIntegerList("browse.featured.slots").size();
        if (maxSlots <= 0) maxSlots = 7;
        if (plugin.featured().isFeatured(warp.name())) {
            Text.send(player, prefix, msg("featured-already").replace("%warp%", warp.name()));
            return;
        }

        WarpCosts.Cost featuredCost = WarpCosts.readFeaturedCost(plugin);
        boolean chargesCost = !plugin.rankManager().canBypassCost(player)
                && plugin.getConfig().getBoolean("costs.enabled", false)
                && !featuredCost.isEmpty();
        String prettyCost = WarpCosts.pretty(plugin, featuredCost);

        if (chargesCost && plugin.getConfig().getBoolean("settings.feature-confirmation", true) && !hasConfirmedFeature(player, warp)) {
            pendingFeatures.put(player.getUniqueId(), new PendingFeature(WarpNames.normalize(warp.name()), System.currentTimeMillis() + FEATURE_CONFIRM_MS));
            Text.send(player, prefix, msg("feature-confirm")
                    .replace("%warp%", warp.name())
                    .replace("%warp_plain%", Text.stripFormatting(warp.name()))
                    .replace("%cost%", prettyCost));
            return;
        }

        if (chargesCost) {
            WarpCosts.PaymentResult result = WarpCosts.pay(plugin, player, featuredCost);
            if (result != WarpCosts.PaymentResult.PAID) {
                Text.send(player, prefix, costFailureMessage(result, "featured-cost-missing").replace("%cost%", prettyCost));
                return;
            }
            Text.send(player, prefix, msg("featured-cost-taken").replace("%cost%", prettyCost));
        }

        pendingFeatures.remove(player.getUniqueId());
        boolean added = plugin.featured().add(warp.name(), maxSlots);
        Text.playSound(player, "block.amethyst_block.chime", 0.8f, 1.25f);
        Text.send(player, prefix, (added ? msg("featured-set") : msg("featured-already")).replace("%warp%", warp.name()));
    }

    private void unfeature(CommandSender sender, String[] args) {
        String prefix = msg("prefix");
        if (!sender.hasPermission("playerwarps.admin")) {
            Text.send(sender, prefix, msg("no-permission"));
            return;
        }
        if (args.length < 2) {
            Text.send(sender, prefix, msg("usage-unfeature"));
            return;
        }
        String name = WarpNames.join(args, 1);
        boolean removed = plugin.featured().remove(name);
        Text.send(sender, prefix, (removed ? msg("featured-removed") : msg("warp-not-found")).replace("%warp%", name));
    }

    private void info(CommandSender sender, String[] args) {
        String prefix = msg("prefix");
        Player target;
        if (args.length >= 2 && sender.hasPermission("playerwarps.admin")) {
            target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                Text.send(sender, prefix, msg("player-not-found").replace("%player%", args[1]));
                return;
            }
        } else if (sender instanceof Player player) {
            target = player;
        } else {
            Text.send(sender, prefix, msg("player-only"));
            return;
        }

        RankProfile rank = plugin.rankManager().resolve(target);
        int owned = plugin.storage().countOwned(target.getUniqueId());
        String yes = "<#4ADE80>✔";
        String no = "<#EF4444>✖";

        for (String line : plugin.messagesConfig().getStringList("messages.info-lines")) {
            Text.sendRaw(sender, line
                    .replace("%player%", target.getName())
                    .replace("%rank%", rank.displayName())
                    .replace("%owned%", String.valueOf(owned))
                    .replace("%limit%", rank.formattedLimit())
                    .replace("%delay%", rank.teleportDelaySeconds() + "s")
                    .replace("%cooldown%", rank.teleportCooldownSeconds() + "s")
                    .replace("%colors%", rank.allowColors() ? yes : no)
                    .replace("%hex%", rank.allowHex() ? yes : no)
                    .replace("%featured%", rank.allowFeatured() ? yes : no)
                    .replace("%icon%", rank.allowCustomIcon() ? yes : no)
                    .replace("%desc%", rank.allowDescription() ? yes : no)
                    .replace("%store_url%", plugin.rankManager().storeUrl()));
        }
    }

    private void warp(CommandSender sender, String name) {
        String prefix = msg("prefix");
        if (!(sender instanceof Player player)) {
            Text.send(sender, prefix, msg("player-only"));
            return;
        }
        if (!player.hasPermission("playerwarps.use")) {
            Text.send(player, prefix, msg("no-permission"));
            return;
        }
        Optional<PlayerWarp> optional = plugin.storage().getWarp(name);
        if (optional.isEmpty()) {
            Text.send(player, prefix, msg("warp-not-found"));
            return;
        }
        plugin.teleportListener().startPlayerWarpTeleport(player, optional.get());
    }

    private void sendHelp(CommandSender sender, String label, String[] args) {
        int page = 1;
        if (args.length >= 2) {
            try {
                page = Integer.parseInt(args[1]);
            } catch (NumberFormatException ignored) {
                page = 1;
            }
        }
        String path = page <= 1 ? "messages.help.page-1" : "messages.help.page-2";
        for (String line : plugin.messagesConfig().getStringList(path)) {
            Text.sendRaw(sender, line
                    .replace("%label%", label)
                    .replace("%store_url%", plugin.rankManager().storeUrl()));
        }
    }

    private boolean validName(String name) {
        return WarpNames.isValid(name, plugin.getConfig().getInt("settings.max-warp-name-length", 32));
    }

    private boolean validDescriptionLine(String line) {
        if (line == null || line.isBlank()) return false;
        int maxLength = plugin.getConfig().getInt("settings.max-description-line-length", 80);
        String visible = Text.stripFormatting(line).trim();
        if (visible.isEmpty()) return false;
        return maxLength < 0 || visible.length() <= maxLength;
    }

    private RenameParts parseRename(String[] args) {
        if (args.length < 3) return null;
        for (int end = args.length - 1; end >= 2; end--) {
            String oldName = WarpNames.join(args, 1, end);
            String newName = WarpNames.join(args, end, args.length);
            if (!oldName.isBlank() && !newName.isBlank() && plugin.storage().exists(oldName)) {
                return new RenameParts(oldName, newName);
            }
        }
        String oldName = args[1];
        String newName = WarpNames.join(args, 2);
        if (oldName.isBlank() || newName.isBlank()) return null;
        return new RenameParts(oldName, newName);
    }

    private DescriptionParts parseDescription(String[] args, Player player) {
        String first = args[1].toLowerCase(Locale.ROOT);
        if (isClearAction(first)) {
            String warpName = onlyOwnedWarpName(player);
            return warpName == null ? null : new DescriptionParts(warpName, DescriptionAction.CLEAR, -1, "");
        }
        if (isRemoveAction(first) && args.length >= 3) {
            String warpName = onlyOwnedWarpName(player);
            int lineNum = parsePositiveInt(args[2]);
            return (warpName == null || lineNum < 1) ? null : new DescriptionParts(warpName, DescriptionAction.REMOVE, lineNum, "");
        }
        if (isAddAction(first) && args.length >= 3) {
            String warpName = onlyOwnedWarpName(player);
            String desc = WarpNames.join(args, 2);
            return (warpName == null || desc.isBlank()) ? null : new DescriptionParts(warpName, DescriptionAction.ADD, -1, desc);
        }
        if (isSetAction(first) && args.length >= 4) {
            String warpName = onlyOwnedWarpName(player);
            int lineNum = parsePositiveInt(args[2]);
            String desc = WarpNames.join(args, 3);
            return (warpName == null || lineNum < 1 || desc.isBlank()) ? null : new DescriptionParts(warpName, DescriptionAction.SET, lineNum, desc);
        }

        for (int actionIndex = args.length - 1; actionIndex >= 2; actionIndex--) {
            String action = args[actionIndex].toLowerCase(Locale.ROOT);
            String warpName = WarpNames.join(args, 1, actionIndex);
            if (warpName.isBlank() || !plugin.storage().exists(warpName)) continue;

            if (isClearAction(action)) {
                return new DescriptionParts(warpName, DescriptionAction.CLEAR, -1, "");
            }
            if (isRemoveAction(action) && args.length > actionIndex + 1) {
                int lineNum = parsePositiveInt(args[actionIndex + 1]);
                if (lineNum >= 1) return new DescriptionParts(warpName, DescriptionAction.REMOVE, lineNum, "");
                continue;
            }
            if (isAddAction(action)) {
                String desc = WarpNames.join(args, actionIndex + 1);
                if (!desc.isBlank()) return new DescriptionParts(warpName, DescriptionAction.ADD, -1, desc);
                continue;
            }
            if (isSetAction(action) && args.length > actionIndex + 2) {
                int lineNum = parsePositiveInt(args[actionIndex + 1]);
                String desc = WarpNames.join(args, actionIndex + 2);
                if (lineNum >= 1 && !desc.isBlank()) {
                    return new DescriptionParts(warpName, DescriptionAction.SET, lineNum, desc);
                }
            }
        }

        for (int end = args.length - 1; end >= 2; end--) {
            String warpName = WarpNames.join(args, 1, end);
            String desc = WarpNames.join(args, end, args.length);
            if (!warpName.isBlank() && !desc.isBlank() && plugin.storage().exists(warpName)) {
                return new DescriptionParts(warpName, DescriptionAction.REPLACE, -1, desc);
            }
        }
        return null;
    }

    private boolean isAddAction(String s) { return s.equals("add") || s.equals("aggiungi"); }
    private boolean isSetAction(String s) { return s.equals("set") || s.equals("imposta"); }
    private boolean isRemoveAction(String s) { return s.equals("remove") || s.equals("del") || s.equals("rimuovi"); }
    private boolean isClearAction(String s) { return s.equals("clear") || s.equals("pulisci") || s.equals("reset"); }

    private String onlyOwnedWarpName(Player player) {
        List<PlayerWarp> owned = plugin.storage().ownedBy(player.getUniqueId());
        if (owned.size() != 1) return null;
        return owned.get(0).name();
    }

    private int parsePositiveInt(String input) {
        try {
            return Integer.parseInt(input);
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private boolean hasConfirmedFeature(Player player, PlayerWarp warp) {
        PendingFeature pending = pendingFeatures.get(player.getUniqueId());
        if (pending == null) return false;
        if (pending.expiresAt() < System.currentTimeMillis()) {
            pendingFeatures.remove(player.getUniqueId());
            return false;
        }
        return pending.normalizedWarpName().equals(WarpNames.normalize(warp.name()));
    }

    private String costFailureMessage(WarpCosts.PaymentResult result, String missingMessageKey) {
        return switch (result) {
            case VAULT_UNAVAILABLE -> msg("vault-unavailable");
            case WITHDRAW_FAILED -> msg("economy-withdraw-failed");
            default -> msg(missingMessageKey);
        };
    }

    private boolean featuredEnabled() {
        return plugin.getConfig().getBoolean("settings.featured-warps-enabled", true);
    }

    private String msg(String key) {
        return plugin.message(key);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean isAdmin = sender.hasPermission("playerwarps.admin");
        Player player = sender instanceof Player p ? p : null;

        if (args.length == 1) {
            List<String> options = new ArrayList<>(List.of("help", "list", "info"));
            if (plugin.essentialsHook().isAvailable() && sender.hasPermission("playerwarps.serverwarps")) {
                options.add("server");
            }
            if (sender.hasPermission("playerwarps.favorite")) {
                options.add("favorite");
            }
            if (player != null && (isAdmin || plugin.rankManager().canCreate(player))) {
                options.add("set");
            }
            if (player != null && plugin.rankManager().canManage(player)) {
                options.addAll(List.of("manage", "edit", "delete", "rename", "move", "seticon", "desc"));
            }
            if (featuredEnabled() && player != null && (isAdmin || plugin.rankManager().canFeature(player))) {
                options.add("feature");
            }
            if (isAdmin) {
                options.addAll(List.of("unfeature", "reload"));
            }
            for (PlayerWarp warp : plugin.storage().getWarps()) {
                options.add(Text.stripFormatting(warp.name()));
            }
            return filter(options, args[0]);
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            if (List.of("delete", "del", "remove", "elimina", "rimuovi",
                    "rename", "rinomina", "move", "setloc", "sposta",
                    "seticon", "icon", "icona", "edit", "modifica",
                    "feature", "setfeatured", "evidenza").contains(sub)) {
                return filter(editableWarpNames(player, isAdmin), args[1]);
            }
            if (List.of("description", "desc", "setdesc", "descrizione").contains(sub)) {
                List<String> suggestions = new ArrayList<>(List.of("add", "set", "remove", "clear"));
                suggestions.addAll(editableWarpNames(player, isAdmin));
                return filter(suggestions, args[1]);
            }
            if (List.of("favorite", "fav", "preferito", "preferiti").contains(sub)) {
                List<String> all = new ArrayList<>();
                for (PlayerWarp warp : plugin.storage().getWarps()) all.add(Text.stripFormatting(warp.name()));
                return filter(all, args[1]);
            }
            if (List.of("unfeature", "rimuovievidenza").contains(sub) && isAdmin) {
                return filter(plugin.featured().getFeatured(), args[1]);
            }
            if (sub.equals("info") && isAdmin) {
                List<String> players = new ArrayList<>();
                for (Player p : Bukkit.getOnlinePlayers()) players.add(p.getName());
                return filter(players, args[1]);
            }
        }

        if (List.of("description", "desc", "setdesc", "descrizione").contains(sub)) {
            if (args.length == 3 && plugin.storage().exists(args[1])) {
                return filter(List.of("add", "set", "remove", "clear"), args[2]);
            }
            if (args.length == 3 && (isSetAction(args[1].toLowerCase(Locale.ROOT)) || isRemoveAction(args[1].toLowerCase(Locale.ROOT)))) {
                return filter(lineNumbers(player, isAdmin), args[2]);
            }
            if (args.length == 4 && (isSetAction(args[2].toLowerCase(Locale.ROOT)) || isRemoveAction(args[2].toLowerCase(Locale.ROOT)))) {
                return filter(lineNumbers(player, isAdmin), args[3]);
            }
        }

        return Collections.emptyList();
    }

    private List<String> editableWarpNames(Player player, boolean isAdmin) {
        List<String> names = new ArrayList<>();
        Iterable<PlayerWarp> source = (isAdmin || player == null)
                ? plugin.storage().getWarps()
                : plugin.storage().ownedBy(player.getUniqueId());
        for (PlayerWarp warp : source) {
            names.add(Text.stripFormatting(warp.name()));
        }
        return names;
    }

    private List<String> lineNumbers(Player player, boolean isAdmin) {
        int max = (player == null || isAdmin)
                ? plugin.getConfig().getInt("settings.max-description-lines", 8)
                : plugin.rankManager().resolve(player).maxDescriptionLines();
        if (max < 1) max = 8;
        List<String> numbers = new ArrayList<>(max);
        for (int i = 1; i <= max; i++) numbers.add(String.valueOf(i));
        return numbers;
    }

    private List<String> filter(List<String> options, String start) {
        String lower = start.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).startsWith(lower) && !out.contains(option)) {
                out.add(option);
            }
        }
        return out;
    }

    private record RenameParts(String oldName, String newName) {}
    private record DescriptionParts(String warpName, DescriptionAction action, int lineNumber, String description) {}
    private enum DescriptionAction { ADD, SET, REMOVE, CLEAR, REPLACE }
    private record PendingFeature(String normalizedWarpName, long expiresAt) {}
}
