package it.eblcraft.playerwarps.listener;

import it.eblcraft.playerwarps.PlayerWarps;
import it.eblcraft.playerwarps.gui.WarpGuiHolder;
import it.eblcraft.playerwarps.model.PlayerWarp;
import it.eblcraft.playerwarps.model.ServerWarp;
import it.eblcraft.playerwarps.util.SafeLocation;
import it.eblcraft.playerwarps.util.Text;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.Optional;

public class GuiListener implements Listener {
    private final PlayerWarps plugin;

    public GuiListener(PlayerWarps plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getInventory().getHolder() instanceof WarpGuiHolder)) return;
        int topSize = event.getInventory().getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!(event.getInventory().getHolder() instanceof WarpGuiHolder holder)) return;

        event.setCancelled(true);

        int rawSlot = event.getRawSlot();
        if (rawSlot < 0 || rawSlot >= event.getInventory().getSize()) return;

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;

        ItemMeta meta = clicked.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();

        String action = pdc.get(plugin.warpGui().actionKey(), PersistentDataType.STRING);
        if (action != null && !action.isBlank()) {
            handleAction(player, holder, action);
            return;
        }

        if (holder.type() == WarpGuiHolder.Type.SERVER_WARPS) {
            String serverWarpId = pdc.get(plugin.warpGui().serverWarpIdKey(), PersistentDataType.STRING);
            if (serverWarpId == null || serverWarpId.isBlank()) return;
            handleServerWarpClick(player, serverWarpId);
            return;
        }

        String warpName = pdc.get(plugin.warpGui().warpNameKey(), PersistentDataType.STRING);
        if (warpName == null || warpName.isBlank()) return;

        Optional<PlayerWarp> optional = plugin.storage().getWarp(warpName);
        if (optional.isEmpty()) {
            player.closeInventory();
            Text.send(player, msg("prefix"), msg("warp-not-found"));
            playClickError(player);
            return;
        }

        PlayerWarp warp = optional.get();
        boolean isOwnerOrAdmin = warp.ownerUuid().equals(player.getUniqueId()) || player.hasPermission("playerwarps.admin");

        if (holder.type() == WarpGuiHolder.Type.BROWSE) {
            if (event.isShiftClick() && event.isLeftClick() && isOwnerOrAdmin) {
                playUiClick(player);
                plugin.warpGui().openEdit(player, warp);
                return;
            }
            if (event.isRightClick()) {
                if (!player.hasPermission("playerwarps.favorite")) {
                    Text.send(player, msg("prefix"), msg("no-permission"));
                    playClickError(player);
                    return;
                }
                boolean nowFavorite = plugin.favorites().toggle(player.getUniqueId(), warp.name());
                Text.send(player, msg("prefix"),
                        (nowFavorite ? msg("favorite-added") : msg("favorite-removed"))
                                .replace("%warp%", warp.name()));
                Text.playSound(player, nowFavorite ? "block.amethyst_block.chime" : "ui.button.click", 0.7f, nowFavorite ? 1.3f : 0.9f);
                plugin.warpGui().openBrowse(player, holder.page(), holder.sortMode(), holder.favoritesOnly());
                return;
            }
            if (!player.hasPermission("playerwarps.use")) {
                player.closeInventory();
                Text.send(player, msg("prefix"), msg("no-permission"));
                playClickError(player);
                return;
            }
            player.closeInventory();
            plugin.teleportListener().startPlayerWarpTeleport(player, warp);
            return;
        }

        if (holder.type() == WarpGuiHolder.Type.MANAGE) {
            if (event.isRightClick() || event.isShiftClick()) {
                if (!isOwnerOrAdmin) {
                    Text.send(player, msg("prefix"), msg("not-owner"));
                    playClickError(player);
                    return;
                }
                playUiClick(player);
                plugin.warpGui().openEdit(player, warp);
                return;
            }
            player.closeInventory();
            plugin.teleportListener().startPlayerWarpTeleport(player, warp);
        }
    }

    private void handleServerWarpClick(Player player, String serverWarpId) {
        Optional<ServerWarp> optional = plugin.essentialsHook().getAccessibleWarp(player, serverWarpId);
        if (optional.isEmpty()) {
            player.closeInventory();
            Text.send(player, msg("prefix"), msg("server-warp-no-permission"));
            playClickError(player);
            return;
        }
        player.closeInventory();
        plugin.teleportListener().startServerWarpTeleport(player, optional.get());
    }

    private void handleAction(Player player, WarpGuiHolder holder, String action) {
        switch (action) {
            case "close" -> {
                playUiClick(player);
                player.closeInventory();
            }
            case "open_browse" -> {
                playUiClick(player);
                plugin.warpGui().openBrowse(player, 0, holder.sortMode(), false);
            }
            case "open_server" -> {
                if (!player.hasPermission("playerwarps.serverwarps")) {
                    Text.send(player, msg("prefix"), msg("no-permission"));
                    playClickError(player);
                    return;
                }
                if (!plugin.essentialsHook().isAvailable()) {
                    Text.send(player, msg("prefix"), msg("essentials-unavailable"));
                    playClickError(player);
                    return;
                }
                playUiClick(player);
                plugin.warpGui().openServerWarps(player, 0);
            }
            case "open_manage" -> {
                playUiClick(player);
                plugin.warpGui().openManage(player, 0);
            }
            case "show_store" -> {
                player.closeInventory();
                playClickError(player);
                Text.send(player, msg("prefix"),
                        msg("rank-required").replace("%store_url%", plugin.rankManager().storeUrl()));
            }
            case "sort" -> {
                playUiClick(player);
                plugin.warpGui().openBrowse(player, 0, holder.sortMode().next(), holder.favoritesOnly());
            }
            case "favorites_toggle" -> {
                playUiClick(player);
                plugin.warpGui().openBrowse(player, 0, holder.sortMode(), !holder.favoritesOnly());
            }
            case "prev_page" -> {
                if (holder.page() <= 0) return;
                playUiClick(player);
                reopenPage(player, holder, holder.page() - 1);
            }
            case "next_page" -> {
                if (holder.page() + 1 >= holder.totalPages()) return;
                playUiClick(player);
                reopenPage(player, holder, holder.page() + 1);
            }
            case "edit_move" -> withEditableWarp(player, holder, warp -> {
                if (plugin.getConfig().getBoolean("settings.safe-warp.check-on-create", true)
                        && !player.hasPermission("playerwarps.admin")
                        && !SafeLocation.isSafe(player.getLocation())) {
                    Text.send(player, msg("prefix"), msg("unsafe-location"));
                    playClickError(player);
                    return;
                }
                PlayerWarp updated = warp.withLocation(player.getLocation());
                plugin.storage().replaceWarp(warp.name(), updated);
                Text.send(player, msg("prefix"), msg("warp-moved").replace("%warp%", updated.name()));
                Text.playSound(player, "entity.enderman.teleport", 0.7f, 1.3f);
                plugin.warpGui().openEdit(player, updated);
            });
            case "edit_icon" -> withEditableWarp(player, holder, warp -> {
                if (!plugin.rankManager().resolve(player).allowCustomIcon() && !player.hasPermission("playerwarps.admin")) {
                    Text.send(player, msg("prefix"), msg("rank-perk-locked")
                            .replace("%store_url%", plugin.rankManager().storeUrl()));
                    playClickError(player);
                    return;
                }
                ItemStack hand = player.getInventory().getItemInMainHand();
                if (hand.getType().isAir()) {
                    Text.send(player, msg("prefix"), msg("seticon-empty-hand"));
                    playClickError(player);
                    return;
                }
                PlayerWarp updated = plugin.commandHandler().applyIconFromItem(warp, hand);
                plugin.storage().replaceWarp(warp.name(), updated);
                Text.send(player, msg("prefix"), msg("icon-updated").replace("%warp%", updated.name()));
                Text.playSound(player, "entity.experience_orb.pickup", 0.8f, 1.2f);
                plugin.warpGui().openEdit(player, updated);
            });
            case "edit_rename" -> withEditableWarp(player, holder, warp -> {
                player.closeInventory();
                playUiClick(player);
                String plain = Text.stripFormatting(warp.name());
                Text.send(player, msg("prefix"),
                        msg("edit-prompt-rename").replace("%warp_plain%", plain).replace("%warp%", warp.name()));
            });
            case "edit_description" -> withEditableWarp(player, holder, warp -> {
                player.closeInventory();
                playUiClick(player);
                String plain = Text.stripFormatting(warp.name());
                Text.send(player, msg("prefix"),
                        msg("edit-prompt-description").replace("%warp_plain%", plain).replace("%warp%", warp.name()));
            });
            case "edit_feature" -> withEditableWarp(player, holder, warp -> {
                boolean currentlyFeatured = plugin.featured().isFeatured(warp.name());
                if (currentlyFeatured) {
                    if (player.hasPermission("playerwarps.admin")) {
                        plugin.featured().remove(warp.name());
                        Text.send(player, msg("prefix"), msg("featured-removed").replace("%warp%", warp.name()));
                        Text.playSound(player, "ui.button.click", 0.8f, 0.8f);
                    } else {
                        Text.send(player, msg("prefix"), msg("featured-already").replace("%warp%", warp.name()));
                        playClickError(player);
                    }
                    plugin.warpGui().openEdit(player, warp);
                    return;
                }
                player.closeInventory();
                String plain = Text.stripFormatting(warp.name());
                player.performCommand("pwarp feature " + plain);
            });
            case "edit_feature_locked" -> {
                playClickError(player);
                Text.send(player, msg("prefix"),
                        msg("feature-rank-required").replace("%store_url%", plugin.rankManager().storeUrl()));
            }
            case "edit_teleport" -> withEditableWarp(player, holder, warp -> {
                player.closeInventory();
                plugin.teleportListener().startPlayerWarpTeleport(player, warp);
            });
            case "edit_delete" -> withEditableWarp(player, holder, warp -> {
                playUiClick(player);
                plugin.warpGui().openConfirmDelete(player, warp);
            });
            case "confirm_delete" -> withEditableWarp(player, holder, warp -> {
                plugin.storage().removeWarp(warp.name());
                Text.send(player, msg("prefix"), msg("warp-deleted").replace("%warp%", warp.name()));
                Text.playSound(player, "block.anvil.break", 0.5f, 1.2f);
                plugin.warpGui().openManage(player, 0);
            });
            case "cancel_delete" -> withEditableWarp(player, holder, warp -> {
                playUiClick(player);
                plugin.warpGui().openEdit(player, warp);
            });
            default -> {
                // Unknown action key; ignore safely.
            }
        }
    }

    private void reopenPage(Player player, WarpGuiHolder holder, int targetPage) {
        switch (holder.type()) {
            case BROWSE -> plugin.warpGui().openBrowse(player, targetPage, holder.sortMode(), holder.favoritesOnly());
            case SERVER_WARPS -> plugin.warpGui().openServerWarps(player, targetPage);
            case MANAGE -> plugin.warpGui().openManage(player, targetPage);
            default -> {
            }
        }
    }

    private void withEditableWarp(Player player, WarpGuiHolder holder, java.util.function.Consumer<PlayerWarp> consumer) {
        String targetName = holder.targetWarpName();
        if (targetName == null || targetName.isBlank()) {
            player.closeInventory();
            return;
        }
        Optional<PlayerWarp> optional = plugin.storage().getWarp(targetName);
        if (optional.isEmpty()) {
            player.closeInventory();
            Text.send(player, msg("prefix"), msg("warp-not-found"));
            playClickError(player);
            return;
        }
        PlayerWarp warp = optional.get();
        if (!warp.ownerUuid().equals(player.getUniqueId()) && !player.hasPermission("playerwarps.admin")) {
            player.closeInventory();
            Text.send(player, msg("prefix"), msg("not-owner"));
            playClickError(player);
            return;
        }
        consumer.accept(warp);
    }

    private void playUiClick(Player player) {
        Text.playSound(player, "ui.button.click", 0.6f, 1.15f);
    }

    private void playClickError(Player player) {
        Text.playSound(player, "entity.villager.no", 0.6f, 1.0f);
    }

    private String msg(String key) {
        return plugin.message(key);
    }
}
