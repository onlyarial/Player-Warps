package it.eblcraft.playerwarps.listener;

import it.eblcraft.playerwarps.PlayerWarps;
import it.eblcraft.playerwarps.gui.WarpGuiHolder;
import it.eblcraft.playerwarps.hook.BlazeCommonsHook;
import it.eblcraft.playerwarps.model.PlayerWarp;
import it.eblcraft.playerwarps.model.ServerWarp;
import it.eblcraft.playerwarps.model.SponsoredEntry;
import it.eblcraft.playerwarps.storage.SponsoredStorage;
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

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class GuiListener implements Listener {
    private static final long CONFIRM_STEP2_MIN_DELAY_MS = 500L;

    private final PlayerWarps plugin;
    private final Set<UUID> inFlightPurchases = ConcurrentHashMap.newKeySet();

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
            handleAction(player, holder, action, pdc);
            return;
        }

        if (holder.type() == WarpGuiHolder.Type.SERVER_WARPS) {
            String serverWarpId = pdc.get(plugin.warpGui().serverWarpIdKey(), PersistentDataType.STRING);
            if (serverWarpId != null && !serverWarpId.isBlank()) {
                handleServerWarpClick(player, serverWarpId);
                return;
            }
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

        if (holder.type() == WarpGuiHolder.Type.BROWSE || holder.type() == WarpGuiHolder.Type.SERVER_WARPS) {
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
                reopenPage(player, holder, holder.page());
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
            if (warp.suspended() && !player.hasPermission("playerwarps.admin")) {
                Text.send(player, msg("prefix"), msg("warp-suspended-owner")
                        .replace("%warp%", warp.name())
                        .replace("%store_url%", plugin.rankManager().storeUrl()));
                playClickError(player);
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
        }
    }

    private void handleServerWarpClick(Player player, String serverWarpId) {
        if (!player.hasPermission("playerwarps.serverwarps")
                || !plugin.essentialsHook().canAccessWarp(player, serverWarpId)) {
            player.closeInventory();
            Text.send(player, msg("prefix"), msg("server-warp-no-permission"));
            playClickError(player);
            return;
        }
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

    private void handleAction(Player player, WarpGuiHolder holder, String action, PersistentDataContainer pdc) {
        switch (action) {
            case "close" -> {
                playUiClick(player);
                player.closeInventory();
            }
            case "open_browse" -> {
                if (!player.hasPermission("playerwarps.gui")) {
                    Text.send(player, msg("prefix"), msg("no-permission"));
                    playClickError(player);
                    return;
                }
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
            case "sponsor_empty_slot" -> startSponsorFlowFromGui(player);
            case "sponsor_pick" -> {
                String pickedName = pdc.get(plugin.warpGui().warpNameKey(), PersistentDataType.STRING);
                if (pickedName == null || pickedName.isBlank()) return;
                Optional<PlayerWarp> opt = plugin.storage().getWarp(pickedName);
                if (opt.isEmpty()) {
                    player.closeInventory();
                    Text.send(player, msg("prefix"), msg("warp-not-found"));
                    playClickError(player);
                    return;
                }
                PlayerWarp warp = opt.get();
                if (!warp.ownerUuid().equals(player.getUniqueId()) && !player.hasPermission("playerwarps.admin")) {
                    Text.send(player, msg("prefix"), msg("not-owner"));
                    playClickError(player);
                    return;
                }
                if (!validateSponsorEligibility(player, warp)) return;
                playUiClick(player);
                plugin.warpGui().openSponsorConfirmStep1(player, warp);
            }
            case "sponsor_step1_confirm" -> withEditableWarp(player, holder, warp -> {
                if (!validateSponsorEligibility(player, warp)) return;
                playUiClick(player);
                plugin.warpGui().openSponsorConfirmStep2(player, warp);
            });
            case "sponsor_step2_pay" -> withEditableWarp(player, holder, warp -> {
                if (System.currentTimeMillis() - holder.openedAtMs() < CONFIRM_STEP2_MIN_DELAY_MS) {
                    Text.send(player, msg("prefix"), msg("sponsor-wait-confirm"));
                    playClickError(player);
                    return;
                }
                executeSponsoredPurchase(player, warp);
            });
            case "sponsor_cancel" -> {
                playUiClick(player);
                plugin.warpGui().openDefault(player);
            }
            case "edit_move" -> withEditableWarp(player, holder, warp -> {
                if (!ensureNotSuspended(player, warp)) return;
                if (!plugin.commandHandler().checkMoveCooldown(player)) return;
                if (!plugin.commandHandler().checkLocationAllowed(player, player.getLocation(), warp.name())) return;
                PlayerWarp updated = warp.withLocation(player.getLocation());
                plugin.storage().replaceWarp(warp.name(), updated);
                plugin.commandHandler().markMoveCooldown(player);
                Text.send(player, msg("prefix"), msg("warp-moved").replace("%warp%", updated.name()));
                Text.playSound(player, "entity.enderman.teleport", 0.7f, 1.3f);
                plugin.warpGui().openEdit(player, updated);
            });
            case "edit_icon" -> withEditableWarp(player, holder, warp -> {
                if (!ensureNotSuspended(player, warp)) return;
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
                if (!ensureNotSuspended(player, warp)) return;
                player.closeInventory();
                playUiClick(player);
                String plain = Text.stripFormatting(warp.name());
                Text.send(player, msg("prefix"),
                        msg("edit-prompt-rename").replace("%warp_plain%", plain).replace("%warp%", warp.name()));
            });
            case "edit_description" -> withEditableWarp(player, holder, warp -> {
                if (!ensureNotSuspended(player, warp)) return;
                player.closeInventory();
                playUiClick(player);
                String plain = Text.stripFormatting(warp.name());
                Text.send(player, msg("prefix"),
                        msg("edit-prompt-description").replace("%warp_plain%", plain).replace("%warp%", warp.name()));
            });
            case "edit_sponsor" -> withEditableWarp(player, holder, warp -> {
                if (!ensureNotSuspended(player, warp)) return;
                if (!validateSponsorEligibility(player, warp)) return;
                playUiClick(player);
                plugin.warpGui().openSponsorConfirmStep1(player, warp);
            });
            case "edit_sponsor_locked" -> {
                playClickError(player);
                Text.send(player, msg("prefix"),
                        msg("sponsor-rank-required").replace("%store_url%", plugin.rankManager().storeUrl()));
            }
            case "edit_teleport" -> withEditableWarp(player, holder, warp -> {
                if (!ensureNotSuspended(player, warp)) return;
                if (!player.hasPermission("playerwarps.use")) {
                    player.closeInventory();
                    Text.send(player, msg("prefix"), msg("no-permission"));
                    playClickError(player);
                    return;
                }
                player.closeInventory();
                plugin.teleportListener().startPlayerWarpTeleport(player, warp);
            });
            case "edit_delete" -> withEditableWarp(player, holder, warp -> {
                playUiClick(player);
                plugin.warpGui().openConfirmDelete(player, warp);
            });
            case "confirm_delete" -> withEditableWarp(player, holder, warp -> {
                UUID ownerUuid = warp.ownerUuid();
                plugin.storage().removeWarp(warp.name());
                Text.send(player, msg("prefix"), msg("warp-deleted").replace("%warp%", warp.name()));
                Text.playSound(player, "block.anvil.break", 0.5f, 1.2f);
                if (plugin.storage().countSuspendedOwned(ownerUuid) > 0) {
                    Player ownerOnline = plugin.getServer().getPlayer(ownerUuid);
                    if (ownerOnline != null && ownerOnline.isOnline()) {
                        plugin.suspensionService().reconcilePlayer(ownerOnline, true);
                    }
                }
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

    private boolean ensureNotSuspended(Player player, PlayerWarp warp) {
        if (!warp.suspended() || player.hasPermission("playerwarps.admin")) return true;
        Text.send(player, msg("prefix"), msg("warp-suspended-owner")
                .replace("%warp%", warp.name())
                .replace("%store_url%", plugin.rankManager().storeUrl()));
        playClickError(player);
        return false;
    }

    private void startSponsorFlowFromGui(Player player) {
        if (!plugin.sponsoredEnabled()) {
            Text.send(player, msg("prefix"), msg("sponsor-disabled"));
            playClickError(player);
            return;
        }
        if (!plugin.rankManager().canSponsor(player)) {
            Text.send(player, msg("prefix"), msg("sponsor-rank-required").replace("%store_url%", plugin.rankManager().storeUrl()));
            playClickError(player);
            return;
        }

        List<PlayerWarp> allOwned = plugin.storage().ownedBy(player.getUniqueId());
        if (allOwned.isEmpty()) {
            if (!plugin.rankManager().canCreate(player) && !player.hasPermission("playerwarps.admin")) {
                Text.send(player, msg("prefix"), msg("rank-required").replace("%store_url%", plugin.rankManager().storeUrl()));
            } else {
                Text.send(player, msg("prefix"), msg("sponsor-no-warps"));
            }
            playClickError(player);
            return;
        }
        List<PlayerWarp> activeOwned = allOwned.stream().filter(w -> !w.suspended()).toList();
        if (activeOwned.isEmpty()) {
            ensureNotSuspended(player, allOwned.get(0));
            return;
        }
        if (activeOwned.size() == 1) {
            PlayerWarp only = activeOwned.get(0);
            if (!validateSponsorEligibility(player, only)) return;
            playUiClick(player);
            plugin.warpGui().openSponsorConfirmStep1(player, only);
            return;
        }
        playUiClick(player);
        plugin.warpGui().openSponsorSelect(player);
    }

    private boolean validateSponsorEligibility(Player player, PlayerWarp warp) {
        if (!plugin.sponsoredEnabled()) {
            Text.send(player, msg("prefix"), msg("sponsor-disabled"));
            playClickError(player);
            return false;
        }
        if (!ensureNotSuspended(player, warp)) return false;
        boolean isAdmin = player.hasPermission("playerwarps.admin");
        if (!isAdmin && !plugin.rankManager().canSponsor(player)) {
            Text.send(player, msg("prefix"), msg("sponsor-rank-required").replace("%store_url%", plugin.rankManager().storeUrl()));
            playClickError(player);
            return false;
        }

        int maxSlots = plugin.sponsoredSlotCount();
        int maxPerPlayer = plugin.getConfig().getInt("sponsored.max-per-player", 1);
        boolean allowExtend = plugin.getConfig().getBoolean("sponsored.allow-extend", true);
        long now = System.currentTimeMillis();

        SponsoredStorage.SponsorOutcome check = plugin.sponsored().previewSponsor(
                warp.name(), player.getUniqueId(), maxSlots, maxPerPlayer, allowExtend, isAdmin, now
        );
        switch (check) {
            case SLOTS_FULL -> {
                Text.send(player, msg("prefix"), msg("sponsor-slots-full"));
                playClickError(player);
                return false;
            }
            case PLAYER_LIMIT_REACHED -> {
                Text.send(player, msg("prefix"), msg("sponsor-player-limit").replace("%max%", String.valueOf(maxPerPlayer)));
                playClickError(player);
                return false;
            }
            case ALREADY_SPONSORED -> {
                Text.send(player, msg("prefix"), msg("sponsor-already-active").replace("%warp%", warp.name()));
                playClickError(player);
                return false;
            }
            default -> {
            }
        }

        boolean adminFree = isAdmin && plugin.getConfig().getBoolean("sponsored.admin-free", true);
        int cost = plugin.sponsoredCostCoins();
        if (!adminFree && cost > 0) {
            if (!plugin.blazeCommonsHook().isAvailable()) {
                Text.send(player, msg("prefix"), msg("blazecoins-unavailable"));
                playClickError(player);
                return false;
            }
            OptionalInt balance = plugin.blazeCommonsHook().getBalance(player.getUniqueId());
            if (balance.isPresent() && balance.getAsInt() < cost) {
                Text.send(player, msg("prefix"), msg("blazecoins-insufficient")
                        .replace("%cost%", String.valueOf(cost))
                        .replace("%balance%", String.valueOf(balance.getAsInt())));
                playClickError(player);
                return false;
            }
        }
        return true;
    }

    private void executeSponsoredPurchase(Player player, PlayerWarp warp) {
        UUID playerUuid = player.getUniqueId();
        if (!inFlightPurchases.add(playerUuid)) {
            Text.send(player, msg("prefix"), msg("sponsor-processing"));
            return;
        }

        try {
            if (!validateSponsorEligibility(player, warp)) {
                inFlightPurchases.remove(playerUuid);
                return;
            }

            boolean isAdmin = player.hasPermission("playerwarps.admin");
            boolean adminFree = isAdmin && plugin.getConfig().getBoolean("sponsored.admin-free", true);
            int cost = adminFree ? 0 : plugin.sponsoredCostCoins();
            long durationMs = plugin.sponsoredDurationMillis();
            int maxSlots = plugin.sponsoredSlotCount();
            int maxPerPlayer = plugin.getConfig().getInt("sponsored.max-per-player", 1);
            boolean allowExtend = plugin.getConfig().getBoolean("sponsored.allow-extend", true);
            String plainWarp = Text.stripFormatting(warp.name());
            String buyerName = player.getName();

            player.closeInventory();

            if (cost <= 0) {
                SponsoredStorage.SponsorOutcome outcome = plugin.sponsored().sponsor(
                        warp.name(), playerUuid, buyerName, durationMs, maxSlots, maxPerPlayer, allowExtend, isAdmin, System.currentTimeMillis()
                );
                notifySponsorOutcome(player, warp.name(), outcome);
                inFlightPurchases.remove(playerUuid);
                return;
            }

            Text.send(player, msg("prefix"), msg("sponsor-processing"));
            String txDesc = "Sponsorizzazione warp " + plainWarp + " (" + SponsoredEntry.formatRemaining(durationMs == 0 ? -1L : durationMs) + ")";

            plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                BlazeCommonsHook.TxResult result = plugin.blazeCommonsHook().debit(playerUuid, cost, txDesc);
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    try {
                        if (!result.success()) {
                            if (player.isOnline()) {
                                Text.send(player, msg("prefix"), blazeCoinsErrorMessage(result.errorCode(), cost));
                                playClickError(player);
                            }
                            return;
                        }

                        if (!plugin.storage().exists(warp.name())) {
                            issueAutomaticRefund(playerUuid, cost, "Rimborso automatico: warp eliminato (" + plainWarp + ")");
                            if (player.isOnline()) {
                                Text.send(player, msg("prefix"), msg("sponsor-refunded").replace("%cost%", String.valueOf(cost)));
                            }
                            return;
                        }

                        SponsoredStorage.SponsorOutcome outcome = plugin.sponsored().sponsor(
                                warp.name(), playerUuid, buyerName, durationMs, maxSlots, maxPerPlayer, allowExtend, isAdmin, System.currentTimeMillis()
                        );
                        if (outcome != SponsoredStorage.SponsorOutcome.ADDED && outcome != SponsoredStorage.SponsorOutcome.EXTENDED) {
                            issueAutomaticRefund(playerUuid, cost, "Rimborso automatico: slot non disponibile (" + plainWarp + ")");
                            if (player.isOnline()) {
                                Text.send(player, msg("prefix"), msg("sponsor-refunded").replace("%cost%", String.valueOf(cost)));
                            }
                            return;
                        }

                        if (player.isOnline()) {
                            notifySponsorOutcome(player, warp.name(), outcome);
                        }
                    } finally {
                        inFlightPurchases.remove(playerUuid);
                    }
                });
            });
        } catch (Exception ex) {
            inFlightPurchases.remove(playerUuid);
            plugin.getLogger().warning("Errore imprevisto durante sponsorizzazione: " + ex.getMessage());
        }
    }

    private void issueAutomaticRefund(UUID playerUuid, int cost, String reason) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            BlazeCommonsHook.TxResult refund = plugin.blazeCommonsHook().credit(playerUuid, cost, reason);
            if (!refund.success()) {
                plugin.getLogger().severe("IMPOSSIBILE rimborsare automaticamente " + cost
                        + " BlazeCoins a " + playerUuid + " (errore: " + refund.errorCode() + "). Motivo: " + reason);
            }
        });
    }

    private void notifySponsorOutcome(Player player, String warpName, SponsoredStorage.SponsorOutcome outcome) {
        long now = System.currentTimeMillis();
        String remaining = plugin.sponsored().getEntry(warpName, now)
                .map(e -> SponsoredEntry.formatRemaining(e.remainingMillis(now)))
                .orElse(SponsoredEntry.formatRemaining(plugin.sponsoredDurationMillis() == 0 ? -1L : plugin.sponsoredDurationMillis()));

        if (outcome == SponsoredStorage.SponsorOutcome.EXTENDED) {
            Text.send(player, msg("prefix"), msg("sponsor-extended")
                    .replace("%warp%", warpName)
                    .replace("%remaining%", remaining));
        } else if (outcome == SponsoredStorage.SponsorOutcome.ADDED) {
            Text.send(player, msg("prefix"), msg("sponsor-success")
                    .replace("%warp%", warpName)
                    .replace("%remaining%", remaining));
        } else {
            Text.send(player, msg("prefix"), msg("sponsor-slots-full"));
            playClickError(player);
            return;
        }
        Text.playSound(player, "entity.player.levelup", 0.7f, 1.35f);
    }

    private String blazeCoinsErrorMessage(String code, int cost) {
        if (code == null) return msg("blazecoins-error");
        return switch (code) {
            case "BALANCE_INSUFFICIENT" -> msg("blazecoins-insufficient")
                    .replace("%cost%", String.valueOf(cost))
                    .replace("%balance%", "0");
            case "PUBSUB_NOT_CONNECTED" -> msg("blazecoins-pubsub-offline");
            case "UNAVAILABLE" -> msg("blazecoins-unavailable");
            default -> msg("blazecoins-error").replace("%error%", code);
        };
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

    private void withEditableWarp(Player player, WarpGuiHolder holder, Consumer<PlayerWarp> consumer) {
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
