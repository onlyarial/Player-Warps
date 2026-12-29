package it.eblcraft.playerwarps.gui;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import it.eblcraft.playerwarps.PlayerWarps;
import it.eblcraft.playerwarps.model.PlayerWarp;
import it.eblcraft.playerwarps.model.ServerWarp;
import it.eblcraft.playerwarps.model.SponsoredEntry;
import it.eblcraft.playerwarps.rank.RankProfile;
import it.eblcraft.playerwarps.storage.SponsoredStorage;
import it.eblcraft.playerwarps.util.Text;
import it.eblcraft.playerwarps.util.WarpNames;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

public class WarpGui {
    public static final String PDC_ACTION = "pwarp_action";
    public static final String PDC_WARP_NAME = "warp_name";
    public static final String PDC_SERVER_WARP_ID = "server_warp_id";

    private record ResolvedSponsored(SponsoredEntry entry, PlayerWarp warp) {}

    private final PlayerWarps plugin;
    private final NamespacedKey actionKey;
    private final NamespacedKey warpNameKey;
    private final NamespacedKey serverWarpIdKey;

    public WarpGui(PlayerWarps plugin) {
        this.plugin = plugin;
        this.actionKey = new NamespacedKey(plugin, PDC_ACTION);
        this.warpNameKey = new NamespacedKey(plugin, PDC_WARP_NAME);
        this.serverWarpIdKey = new NamespacedKey(plugin, PDC_SERVER_WARP_ID);
    }

    public NamespacedKey actionKey() { return actionKey; }
    public NamespacedKey warpNameKey() { return warpNameKey; }
    public NamespacedKey serverWarpIdKey() { return serverWarpIdKey; }

    public void openDefault(Player player) {
        String defaultMenu = plugin.getConfig().getString("settings.default-menu", "server").toLowerCase(Locale.ROOT);
        if (defaultMenu.equals("server")
                && plugin.essentialsHook().isAvailable()
                && player.hasPermission("playerwarps.serverwarps")) {
            openServerWarps(player, 0);
            return;
        }
        openBrowse(player, 0, SortMode.VISITS, false);
    }

    public void openServerWarps(Player player, int page) {
        long now = System.currentTimeMillis();
        List<ServerWarp> warps = plugin.essentialsHook().getAccessibleWarps(player);
        FileConfiguration gui = plugin.serverWarpsGuiConfig();
        int size = normalizeSize(gui.getInt("server.size", 54));

        boolean showSponsored = plugin.showSponsoredInServerMenu();
        List<Integer> sponsoredSlots = gui.getIntegerList("server.sponsored.slots");
        List<Integer> warpSlots = new ArrayList<>(gui.getIntegerList("server.warp-slots"));
        if (showSponsored && !sponsoredSlots.isEmpty()) {
            warpSlots.removeAll(sponsoredSlots);
        } else {
            for (int slot : sponsoredSlots) {
                if (!warpSlots.contains(slot)) warpSlots.add(slot);
            }
            warpSlots.sort(Integer::compareTo);
        }
        if (warpSlots.isEmpty()) {
            for (int i = 10; i < (showSponsored ? 35 : 44); i++) {
                if (i % 9 != 0 && i % 9 != 8) warpSlots.add(i);
            }
        }

        int perPage = Math.max(1, warpSlots.size());
        int totalPages = Math.max(1, (int) Math.ceil(warps.size() / (double) perPage));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        String title = gui.getString("server.title", "<gradient:#C084FC:#F5A347><b>✦ Warp del Server</b></gradient>");
        Inventory inv = Bukkit.createInventory(
                new WarpGuiHolder(WarpGuiHolder.Type.SERVER_WARPS, safePage, totalPages, SortMode.VISITS, false, null),
                size,
                Text.parseGui(title)
        );

        RankProfile rank = plugin.rankManager().resolve(player);
        int owned = plugin.storage().countOwned(player.getUniqueId());
        Map<String, String> ctx = baseContext(player, safePage, totalPages, rank, owned, warps.size(), SortMode.VISITS, false);

        applyDecorativeItems(inv, gui, "server.items", ctx, showSponsored, true);
        fillEmptySlots(inv, gui, "server.empty-slot", warpSlots, ctx);

        if (warps.isEmpty()) {
            int emptySlot = gui.getInt("server.empty-state.slot", 22);
            if (emptySlot >= 0 && emptySlot < size) {
                inv.setItem(emptySlot, buildConfigItem(gui, "server.empty-state", ctx, null, false));
            }
        } else {
            int start = safePage * perPage;
            for (int i = 0; i < warpSlots.size() && start + i < warps.size(); i++) {
                int slot = warpSlots.get(i);
                if (slot >= 0 && slot < size) {
                    inv.setItem(slot, buildServerWarpItem(gui, "server.warp-item", warps.get(start + i)));
                }
            }
        }

        if (showSponsored && !sponsoredSlots.isEmpty()) {
            List<ResolvedSponsored> resolved = resolveSponsoredForSlots(now, sponsoredSlots.size());
            renderSponsoredRow(inv, gui, "server", player, sponsoredSlots, resolved, now, ctx);
        }

        placeTabs(inv, gui, "server.tabs", ctx, false, true);
        placeNavigation(inv, gui, "server.navigation", safePage, totalPages, ctx);

        if (plugin.rankManager().canManage(player)) {
            placeButton(inv, gui, "server.controls.manage", ctx, "open_manage", false);
        } else {
            placeButton(inv, gui, "server.controls.unlock", ctx, "show_store", true);
        }

        player.openInventory(inv);
    }

    private List<ResolvedSponsored> resolveSponsoredForSlots(long now, int maxSlots) {
        if (maxSlots <= 0) return List.of();
        List<ResolvedSponsored> resolved = new ArrayList<>();
        for (SponsoredEntry entry : plugin.sponsored().getActiveEntries(now)) {
            if (resolved.size() >= maxSlots) break;
            Optional<PlayerWarp> warpOpt = plugin.storage().getWarp(entry.warpKey());
            if (warpOpt.isEmpty() || warpOpt.get().suspended()) continue;
            resolved.add(new ResolvedSponsored(entry, warpOpt.get()));
        }
        return resolved;
    }

    private void renderSponsoredRow(
            Inventory inv,
            FileConfiguration gui,
            String basePath,
            Player viewer,
            List<Integer> slots,
            List<ResolvedSponsored> resolved,
            long now,
            Map<String, String> ctx
    ) {
        ItemStack emptyItem = buildConfigItem(gui, basePath + ".sponsored-empty", ctx, "sponsor_empty_slot", false);
        for (int slot : slots) {
            if (slot >= 0 && slot < inv.getSize()) {
                inv.setItem(slot, emptyItem);
            }
        }

        String sponsoredItemPath = basePath + ".sponsored-warp-item";
        String warpItemPath = gui.isConfigurationSection(sponsoredItemPath)
                ? sponsoredItemPath
                : basePath + ".warp-item";
        for (int i = 0; i < resolved.size() && i < slots.size(); i++) {
            ResolvedSponsored entry = resolved.get(i);
            int slot = slots.get(i);
            if (slot >= 0 && slot < inv.getSize()) {
                inv.setItem(slot, buildPlayerWarpItem(gui, warpItemPath, entry.warp(), viewer, entry.entry(), now, false));
            }
        }
    }

    public void openBrowse(Player player, int page) {
        openBrowse(player, page, SortMode.VISITS, false);
    }

    public void openBrowse(Player player, int page, SortMode sortMode, boolean favoritesOnly) {
        SortMode effectiveSort = sortMode == null ? SortMode.VISITS : sortMode;
        long now = System.currentTimeMillis();
        List<String> favorites = plugin.favorites().favorites(player.getUniqueId());

        List<PlayerWarp> warps = new ArrayList<>(plugin.storage().getActiveWarps());
        if (favoritesOnly) {
            warps.removeIf(w -> !favorites.contains(WarpNames.normalize(w.name())));
        }
        int totalMatchingWarps = warps.size();

        FileConfiguration gui = plugin.mainGuiConfig();
        int size = normalizeSize(gui.getInt("browse.size", 54));

        boolean showSponsored = plugin.showSponsoredInPlayersMenu();
        List<Integer> sponsoredSlots = gui.getIntegerList("browse.sponsored.slots");
        List<Integer> warpSlots = new ArrayList<>(gui.getIntegerList("browse.warp-slots"));
        if (showSponsored && !sponsoredSlots.isEmpty()) {
            warpSlots.removeAll(sponsoredSlots);
        } else {
            for (int slot : sponsoredSlots) {
                if (!warpSlots.contains(slot)) warpSlots.add(slot);
            }
            warpSlots.sort(Integer::compareTo);
        }
        if (warpSlots.isEmpty()) {
            for (int i = (showSponsored ? 19 : 10); i < 44; i++) {
                if (i % 9 != 0 && i % 9 != 8) warpSlots.add(i);
            }
        }

        List<ResolvedSponsored> resolvedSponsored = (showSponsored && !sponsoredSlots.isEmpty())
                ? resolveSponsoredForSlots(now, sponsoredSlots.size())
                : List.of();
        if (!favoritesOnly && !resolvedSponsored.isEmpty()) {
            Set<String> sponsoredKeys = new HashSet<>();
            for (ResolvedSponsored item : resolvedSponsored) {
                sponsoredKeys.add(WarpNames.normalize(item.warp().name()));
            }
            warps.removeIf(w -> sponsoredKeys.contains(WarpNames.normalize(w.name())));
        }

        sortWarps(warps, favorites, effectiveSort);

        int perPage = Math.max(1, warpSlots.size());
        int totalPages = Math.max(1, (int) Math.ceil(warps.size() / (double) perPage));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        String title = gui.getString("browse.title", "<gradient:#4FD1FF:#F5A347><b>✦ Player Warps</b></gradient>");
        Inventory inv = Bukkit.createInventory(
                new WarpGuiHolder(WarpGuiHolder.Type.BROWSE, safePage, totalPages, effectiveSort, favoritesOnly, null),
                size,
                Text.parseGui(title)
        );

        RankProfile rank = plugin.rankManager().resolve(player);
        int owned = plugin.storage().countOwned(player.getUniqueId());
        Map<String, String> ctx = baseContext(player, safePage, totalPages, rank, owned, totalMatchingWarps, effectiveSort, favoritesOnly);

        applyDecorativeItems(inv, gui, "browse.items", ctx, showSponsored, plugin.essentialsHook().isAvailable());
        fillEmptySlots(inv, gui, "browse.empty-slot", warpSlots, ctx);

        if (showSponsored && !sponsoredSlots.isEmpty()) {
            renderSponsoredRow(inv, gui, "browse", player, sponsoredSlots, resolvedSponsored, now, ctx);
        }

        if (favoritesOnly && warps.isEmpty()) {
            int emptySlot = gui.getInt("browse.empty-favorites.slot", 31);
            if (emptySlot >= 0 && emptySlot < size) {
                inv.setItem(emptySlot, buildConfigItem(gui, "browse.empty-favorites", ctx, null, false));
            }
        } else if (!favoritesOnly && totalMatchingWarps == 0) {
            int emptySlot = gui.getInt("browse.empty-state.slot", 31);
            if (emptySlot >= 0 && emptySlot < size) {
                inv.setItem(emptySlot, buildConfigItem(gui, "browse.empty-state", ctx, null, false));
            }
        } else {
            int start = safePage * perPage;
            for (int i = 0; i < warpSlots.size() && start + i < warps.size(); i++) {
                int slot = warpSlots.get(i);
                if (slot >= 0 && slot < size) {
                    PlayerWarp warp = warps.get(start + i);
                    SponsoredEntry entry = plugin.sponsored().getEntry(warp.name(), now).orElse(null);
                    inv.setItem(slot, buildPlayerWarpItem(gui, "browse.warp-item", warp, player, entry, now, false));
                }
            }
        }

        placeTabs(inv, gui, "browse.tabs", ctx, true, false);
        placeNavigation(inv, gui, "browse.navigation", safePage, totalPages, ctx);

        placeButton(inv, gui, "browse.controls.sort", ctx, "sort", effectiveSort != SortMode.VISITS);
        placeButton(inv, gui, "browse.controls.favorites", ctx, "favorites_toggle", favoritesOnly);
        if (plugin.rankManager().canManage(player)) {
            placeButton(inv, gui, "browse.controls.manage", ctx, "open_manage", false);
        } else {
            placeButton(inv, gui, "browse.controls.unlock", ctx, "show_store", true);
        }

        player.openInventory(inv);
    }

    public void openManage(Player player, int page) {
        long now = System.currentTimeMillis();
        List<PlayerWarp> warps = new ArrayList<>(plugin.storage().ownedBy(player.getUniqueId()));
        warps.sort(Comparator.comparing(PlayerWarp::suspended)
                .thenComparing(w -> Text.stripFormatting(w.name()).toLowerCase(Locale.ROOT)));

        FileConfiguration gui = plugin.manageGuiConfig();
        int size = normalizeSize(gui.getInt("manage.size", 54));
        List<Integer> warpSlots = gui.getIntegerList("manage.warp-slots");
        if (warpSlots.isEmpty()) {
            for (int i = 10; i < 44; i++) {
                if (i % 9 != 0 && i % 9 != 8) warpSlots.add(i);
            }
        }

        int perPage = Math.max(1, warpSlots.size());
        int totalPages = Math.max(1, (int) Math.ceil(warps.size() / (double) perPage));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        String title = gui.getString("manage.title", "<gradient:#F5A347:#F1DFBB><b>✦ I Miei Player Warps</b></gradient>");
        Inventory inv = Bukkit.createInventory(
                new WarpGuiHolder(WarpGuiHolder.Type.MANAGE, safePage, totalPages, SortMode.VISITS, false, null),
                size,
                Text.parseGui(title)
        );

        RankProfile rank = plugin.rankManager().resolve(player);
        Map<String, String> ctx = baseContext(player, safePage, totalPages, rank, warps.size(), warps.size(), SortMode.VISITS, false);

        applyDecorativeItems(inv, gui, "manage.items", ctx, false, plugin.essentialsHook().isAvailable());
        fillEmptySlots(inv, gui, "manage.empty-slot", warpSlots, ctx);

        if (warps.isEmpty()) {
            int emptySlot = gui.getInt("manage.empty-state.slot", 22);
            if (emptySlot >= 0 && emptySlot < size) {
                inv.setItem(emptySlot, buildConfigItem(gui, "manage.empty-state", ctx, null, false));
            }
        } else {
            int start = safePage * perPage;
            for (int i = 0; i < warpSlots.size() && start + i < warps.size(); i++) {
                int slot = warpSlots.get(i);
                if (slot >= 0 && slot < size) {
                    PlayerWarp warp = warps.get(start + i);
                    SponsoredEntry entry = plugin.sponsored().getEntry(warp.name(), now).orElse(null);
                    String itemPath = warp.suspended() && gui.isConfigurationSection("manage.suspended-warp-item")
                            ? "manage.suspended-warp-item"
                            : "manage.warp-item";
                    inv.setItem(slot, buildPlayerWarpItem(gui, itemPath, warp, player, entry, now, true));
                }
            }
        }

        placeButton(inv, gui, "manage.navigation.back", ctx, "open_browse", false);
        placeNavigation(inv, gui, "manage.navigation", safePage, totalPages, ctx);

        player.openInventory(inv);
    }

    public void openEdit(Player player, PlayerWarp warp) {
        long now = System.currentTimeMillis();
        FileConfiguration gui = plugin.editGuiConfig();
        int size = normalizeSize(gui.getInt("edit.size", 36));
        String plainName = Text.stripFormatting(warp.name());
        String rawTitle = gui.getString("edit.title", "<#10171E>Modifica: <reset>%warp%");
        Inventory inv = Bukkit.createInventory(
                new WarpGuiHolder(WarpGuiHolder.Type.EDIT, 0, 1, SortMode.VISITS, false, warp.name()),
                size,
                Text.parseGui(rawTitle.replace("%warp%", warp.name()).replace("%warp_plain%", plainName))
        );

        RankProfile rank = plugin.rankManager().resolve(player);
        SponsoredEntry entry = plugin.sponsored().getEntry(warp.name(), now).orElse(null);
        boolean isSponsored = entry != null;
        String remaining = isSponsored ? SponsoredEntry.formatRemaining(entry.remainingMillis(now)) : "-";
        String sponsorStatus = isSponsored
                ? "<#4ADE80>Attivo (" + remaining + ")"
                : "<#B8C8D4>Non attivo";

        Map<String, String> ctx = new HashMap<>();
        ctx.put("%warp%", warp.name());
        ctx.put("%warp_plain%", plainName);
        ctx.put("%world%", worldDisplayName(warp.worldName()));
        ctx.put("%x%", String.valueOf(Math.round(warp.x())));
        ctx.put("%y%", String.valueOf(Math.round(warp.y())));
        ctx.put("%z%", String.valueOf(Math.round(warp.z())));
        ctx.put("%visits%", String.valueOf(warp.visits()));
        ctx.put("%sponsor_status%", sponsorStatus);
        ctx.put("%sponsor_cost%", String.valueOf(plugin.sponsoredCostCoins()));
        ctx.put("%sponsor_duration%", SponsoredEntry.formatRemaining(plugin.sponsoredDurationMillis() == 0 ? -1L : plugin.sponsoredDurationMillis()));
        ctx.put("%blazecoins%", formattedBalance(player));
        ctx.put("%desc_count%", String.valueOf(warp.descriptionLines().size()));
        ctx.put("%rank%", rank.displayName());
        ctx.put("%store_url%", plugin.rankManager().storeUrl());

        applyDecorativeItems(inv, gui, "edit.items", ctx, false, false);

        int previewSlot = gui.getInt("edit.preview-slot", 4);
        if (previewSlot >= 0 && previewSlot < size) {
            inv.setItem(previewSlot, buildPlayerWarpItem(gui, "edit.preview-item", warp, player, entry, now, true));
        }

        placeButton(inv, gui, "edit.actions.move", ctx, "edit_move", false);
        placeButton(inv, gui, "edit.actions.icon", ctx, "edit_icon", false);
        placeButton(inv, gui, "edit.actions.rename", ctx, "edit_rename", false);

        ItemStack descItem = buildDescriptionButton(gui, "edit.actions.description", ctx, warp.descriptionLines());
        int descSlot = gui.getInt("edit.actions.description.slot", 20);
        if (descSlot >= 0 && descSlot < size && descItem != null) {
            inv.setItem(descSlot, descItem);
        }

        if (plugin.sponsoredEnabled()) {
            boolean canSponsor = plugin.rankManager().canSponsor(player);
            String sponsorPath = canSponsor ? "edit.actions.sponsor" : "edit.actions.sponsor-locked";
            placeButton(inv, gui, sponsorPath, ctx, canSponsor ? "edit_sponsor" : "edit_sponsor_locked", isSponsored);
        }

        placeButton(inv, gui, "edit.actions.teleport", ctx, "edit_teleport", false);
        placeButton(inv, gui, "edit.actions.back", ctx, "open_manage", false);
        placeButton(inv, gui, "edit.actions.delete", ctx, "edit_delete", false);

        player.openInventory(inv);
    }

    public void openConfirmDelete(Player player, PlayerWarp warp) {
        int size = 27;
        Inventory inv = Bukkit.createInventory(
                new WarpGuiHolder(WarpGuiHolder.Type.CONFIRM_DELETE, 0, 1, SortMode.VISITS, false, warp.name()),
                size,
                Text.parseGui("<#EF4444><b>Elimina warp?</b>")
        );

        ItemStack border = simpleItem(Material.RED_STAINED_GLASS_PANE, " ", List.of(), null, false);
        ItemStack filler = simpleItem(Material.GRAY_STAINED_GLASS_PANE, " ", List.of(), null, false);
        for (int i = 0; i < size; i++) {
            inv.setItem(i, (i < 9 || i >= 18) ? border : filler);
        }

        ItemStack preview = new ItemStack(warp.icon());
        applyHead(preview, warp.headOwnerUuid(), warp.headOwner(), warp.headTexture());
        ItemMeta previewMeta = preview.getItemMeta();
        if (previewMeta != null) {
            previewMeta.displayName(Text.parseGui("<#F5A347><b>" + warp.name() + "</b>"));
            previewMeta.lore(List.of(
                    Text.parseGui("<#B8C8D4>▸ " + Text.smallCaps("mondo") + ": <#EDF4F8>" + worldDisplayName(warp.worldName())),
                    Text.parseGui("<#B8C8D4>▸ " + Text.smallCaps("visite") + ": <#EDF4F8>" + warp.visits()),
                    Text.parseGui(""),
                    Text.parseGui("<#EF4444>Questa azione è irreversibile!")
            ));
            previewMeta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            preview.setItemMeta(previewMeta);
        }
        inv.setItem(13, preview);

        inv.setItem(11, simpleItem(
                Material.LIME_CONCRETE,
                "<#4ADE80><b>✔ Conferma eliminazione</b>",
                List.of(
                        "<#B8C8D4>Rimuovi definitivamente questo warp.",
                        "",
                        "<#4ADE80>▸ " + Text.smallCaps("clicca per eliminare")
                ),
                "confirm_delete",
                true
        ));

        inv.setItem(15, simpleItem(
                Material.RED_CONCRETE,
                "<#EF4444><b>✖ Annulla</b>",
                List.of(
                        "<#B8C8D4>Torna al menu di modifica.",
                        "",
                        "<#F1DFBB>▸ " + Text.smallCaps("clicca per tornare indietro")
                ),
                "cancel_delete",
                false
        ));

        player.openInventory(inv);
    }

    public void openSponsorSelect(Player player) {
        long now = System.currentTimeMillis();
        List<PlayerWarp> owned = new ArrayList<>();
        for (PlayerWarp w : plugin.storage().ownedBy(player.getUniqueId())) {
            if (!w.suspended()) owned.add(w);
        }
        owned.sort(Comparator.comparing(w -> Text.stripFormatting(w.name()).toLowerCase(Locale.ROOT)));

        int size = 27;
        Inventory inv = Bukkit.createInventory(
                new WarpGuiHolder(WarpGuiHolder.Type.SPONSOR_SELECT, 0, 1, SortMode.VISITS, false, null),
                size,
                Text.parseGui("<gradient:#F5A347:#C084FC><b>✦ Scegli Warp da Sponsorizzare</b></gradient>")
        );

        ItemStack border = simpleItem(Material.ORANGE_STAINED_GLASS_PANE, " ", List.of(), null, false);
        ItemStack filler = simpleItem(Material.GRAY_STAINED_GLASS_PANE, " ", List.of(), null, false);
        for (int i = 0; i < size; i++) {
            inv.setItem(i, (i < 9 || i >= 18) ? border : filler);
        }

        int cost = plugin.sponsoredCostCoins();
        String duration = SponsoredEntry.formatRemaining(plugin.sponsoredDurationMillis() == 0 ? -1L : plugin.sponsoredDurationMillis());
        inv.setItem(4, simpleItem(
                Material.NETHER_STAR,
                "<#F5A347><b>✦ Slot Sponsorizzato</b>",
                List.of(
                        "<#B8C8D4>▸ " + Text.smallCaps("costo") + ": <#F5A347><b>" + cost + " BlazeCoins</b>",
                        "<#B8C8D4>▸ " + Text.smallCaps("durata") + ": <#EDF4F8>" + duration,
                        "<#B8C8D4>▸ " + Text.smallCaps("saldo") + ": <#F1DFBB>" + formattedBalance(player),
                        "",
                        "<#B8C8D4>Seleziona uno dei tuoi warp qui sotto."
                ),
                null,
                false
        ));

        int[] pickSlots = {10, 11, 12, 13, 14, 15, 16};
        for (int i = 0; i < owned.size() && i < pickSlots.length; i++) {
            PlayerWarp warp = owned.get(i);
            SponsoredEntry active = plugin.sponsored().getEntry(warp.name(), now).orElse(null);
            ItemStack item = new ItemStack(warp.icon());
            applyHead(item, warp.headOwnerUuid(), warp.headOwner(), warp.headTexture());
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(Text.parseGui("<#F5A347><b>" + warp.name() + "</b>"));
                List<Component> lore = new ArrayList<>();
                lore.add(Text.parseGui("<#B8C8D4>▸ " + Text.smallCaps("mondo") + ": <#EDF4F8>" + worldDisplayName(warp.worldName())));
                lore.add(Text.parseGui("<#B8C8D4>▸ " + Text.smallCaps("visite") + ": <#F1DFBB>" + warp.visits()));
                if (active != null) {
                    lore.add(Text.parseGui("<#C084FC>✦ " + Text.smallCaps("attivo") + " (" + SponsoredEntry.formatRemaining(active.remainingMillis(now)) + ")"));
                    lore.add(Text.parseGui(""));
                    lore.add(Text.parseGui("<#F5A347>▸ " + Text.smallCaps("clicca") + " <#B8C8D4>— Estendi durata"));
                    meta.setEnchantmentGlintOverride(true);
                } else {
                    lore.add(Text.parseGui(""));
                    lore.add(Text.parseGui("<#4ADE80>▸ " + Text.smallCaps("clicca") + " <#B8C8D4>— Seleziona"));
                }
                meta.lore(lore);
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "sponsor_pick");
                meta.getPersistentDataContainer().set(warpNameKey, PersistentDataType.STRING, warp.name());
                item.setItemMeta(meta);
            }
            inv.setItem(pickSlots[i], item);
        }

        inv.setItem(18, simpleItem(Material.ARROW, "<#F1DFBB><b>← Indietro</b>",
                List.of("<#B8C8D4>Torna al menu principale."), "sponsor_cancel", false));
        inv.setItem(26, simpleItem(Material.BARRIER, "<#EF4444><b>✖ Chiudi</b>",
                List.of("<#B8C8D4>Chiudi questo menu."), "close", false));

        player.openInventory(inv);
    }

    public void openSponsorConfirmStep1(Player player, PlayerWarp warp) {
        long now = System.currentTimeMillis();
        int size = 27;
        Inventory inv = Bukkit.createInventory(
                new WarpGuiHolder(WarpGuiHolder.Type.SPONSOR_CONFIRM_1, 0, 1, SortMode.VISITS, false, warp.name()),
                size,
                Text.parseGui("<#F5A347><b>Sponsorizza — Passo 1/2</b>")
        );

        ItemStack border = simpleItem(Material.ORANGE_STAINED_GLASS_PANE, " ", List.of(), null, false);
        ItemStack filler = simpleItem(Material.GRAY_STAINED_GLASS_PANE, " ", List.of(), null, false);
        for (int i = 0; i < size; i++) {
            inv.setItem(i, (i < 9 || i >= 18) ? border : filler);
        }

        boolean adminFree = player.hasPermission("playerwarps.admin") && plugin.getConfig().getBoolean("sponsored.admin-free", true);
        int cost = adminFree ? 0 : plugin.sponsoredCostCoins();
        long durationMs = plugin.sponsoredDurationMillis();
        String durationStr = SponsoredEntry.formatRemaining(durationMs == 0 ? -1L : durationMs);
        SponsoredEntry existing = plugin.sponsored().getEntry(warp.name(), now).orElse(null);
        boolean isExtend = existing != null;

        OptionalInt balanceOpt = plugin.blazeCommonsHook().getBalance(player.getUniqueId());
        String balanceText;
        String afterText;
        if (adminFree) {
            balanceText = "<#4ADE80>Staff (Gratis)";
            afterText = "<#4ADE80>0 BlazeCoins addebitati";
        } else if (!plugin.blazeCommonsHook().isAvailable()) {
            balanceText = "<#EF4444>BlazeCommons3 offline";
            afterText = "<#EF4444>Acquisto non disponibile";
        } else if (balanceOpt.isEmpty()) {
            balanceText = "<#EF4444>Saldo non disponibile";
            afterText = "<#EF4444>Riprova tra poco";
        } else {
            int bal = balanceOpt.getAsInt();
            int after = bal - cost;
            balanceText = "<#F1DFBB>" + bal + " BlazeCoins";
            afterText = after >= 0 ? "<#4ADE80>" + after + " BlazeCoins" : "<#EF4444>Insufficienti (" + after + ")";
        }

        List<Component> summaryLore = new ArrayList<>();
        summaryLore.add(Text.parseGui("<#B8C8D4>▸ " + Text.smallCaps("tipo") + ": " + (isExtend ? "<#C084FC>Estensione durata" : "<#4FD1FF>Nuovo slot sponsorizzato")));
        summaryLore.add(Text.parseGui("<#B8C8D4>▸ " + Text.smallCaps("costo") + ": <#F5A347><b>" + (adminFree ? "GRATIS" : cost + " BlazeCoins") + "</b>"));
        summaryLore.add(Text.parseGui("<#B8C8D4>▸ " + Text.smallCaps("durata") + ": <#EDF4F8>" + durationStr));
        summaryLore.add(Text.parseGui("<#B8C8D4>▸ " + Text.smallCaps("saldo attuale") + ": " + balanceText));
        summaryLore.add(Text.parseGui("<#B8C8D4>▸ " + Text.smallCaps("saldo finale") + ": " + afterText));
        if (isExtend) {
            summaryLore.add(Text.parseGui("<#B8C8D4>▸ " + Text.smallCaps("scadenza attuale") + ": <#C084FC>" + SponsoredEntry.formatRemaining(existing.remainingMillis(now))));
        }
        summaryLore.add(Text.parseGui(""));
        summaryLore.add(Text.parseGui("<#F1DFBB>Dopo questo passaggio ti verrà"));
        summaryLore.add(Text.parseGui("<#F1DFBB>chiesta una seconda conferma."));

        ItemStack summary = new ItemStack(warp.icon());
        applyHead(summary, warp.headOwnerUuid(), warp.headOwner(), warp.headTexture());
        ItemMeta meta = summary.getItemMeta();
        if (meta != null) {
            meta.displayName(Text.parseGui("<#F5A347><b>" + warp.name() + "</b>"));
            meta.lore(summaryLore);
            meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            summary.setItemMeta(meta);
        }
        inv.setItem(13, summary);

        inv.setItem(11, simpleItem(
                Material.YELLOW_CONCRETE,
                "<#FACC15><b>➜ Continua (Passo 1/2)</b>",
                List.of(
                        "<#B8C8D4>Controlla i dettagli a destra",
                        "<#B8C8D4>e passa alla conferma finale.",
                        "",
                        "<#FACC15>▸ " + Text.smallCaps("nessun addebito ora")
                ),
                "sponsor_step1_confirm",
                false
        ));

        inv.setItem(15, simpleItem(
                Material.RED_CONCRETE,
                "<#EF4444><b>✖ Annulla</b>",
                List.of(
                        "<#B8C8D4>Annulla e torna indietro.",
                        "",
                        "<#F1DFBB>▸ " + Text.smallCaps("clicca per uscire")
                ),
                "sponsor_cancel",
                false
        ));

        player.openInventory(inv);
    }

    public void openSponsorConfirmStep2(Player player, PlayerWarp warp) {
        int size = 27;
        Inventory inv = Bukkit.createInventory(
                new WarpGuiHolder(WarpGuiHolder.Type.SPONSOR_CONFIRM_2, 0, 1, SortMode.VISITS, false, warp.name()),
                size,
                Text.parseGui("<#4ADE80><b>Conferma Acquisto (2/2)</b>")
        );

        ItemStack border = simpleItem(Material.LIME_STAINED_GLASS_PANE, " ", List.of(), null, false);
        ItemStack filler = simpleItem(Material.GRAY_STAINED_GLASS_PANE, " ", List.of(), null, false);
        for (int i = 0; i < size; i++) {
            inv.setItem(i, (i < 9 || i >= 18) ? border : filler);
        }

        boolean adminFree = player.hasPermission("playerwarps.admin") && plugin.getConfig().getBoolean("sponsored.admin-free", true);
        int cost = adminFree ? 0 : plugin.sponsoredCostCoins();
        long durationMs = plugin.sponsoredDurationMillis();
        String durationStr = SponsoredEntry.formatRemaining(durationMs == 0 ? -1L : durationMs);

        // Intentionally swap sides relative to Step 1 so an accidental double-click cancels instead of paying.
        inv.setItem(11, simpleItem(
                Material.RED_CONCRETE,
                "<#EF4444><b>✖ Annulla</b>",
                List.of(
                        "<#B8C8D4>Nessun BlazeCoin verrà scalato.",
                        "",
                        "<#F1DFBB>▸ " + Text.smallCaps("clicca per annullare")
                ),
                "sponsor_cancel",
                false
        ));

        inv.setItem(13, simpleItem(
                Material.GOLD_INGOT,
                "<gradient:#F5A347:#F1DFBB><b>⚠ Conferma Finale</b></gradient>",
                List.of(
                        "<#B8C8D4>▸ " + Text.smallCaps("warp") + ": <#EDF4F8>" + warp.name(),
                        "<#B8C8D4>▸ " + Text.smallCaps("importo") + ": <#F5A347><b>" + (adminFree ? "GRATIS (Staff)" : cost + " BlazeCoins") + "</b>",
                        "<#B8C8D4>▸ " + Text.smallCaps("durata") + ": <#EDF4F8>" + durationStr,
                        "",
                        "<#EF4444>L'acquisto in BlazeCoins non è",
                        "<#EF4444>rimborsabile (salvo errori tecnici)."
                ),
                null,
                true
        ));

        inv.setItem(15, simpleItem(
                Material.LIME_CONCRETE,
                "<#4ADE80><b>✔ CONFERMA E PAGA</b>",
                List.of(
                        "<#B8C8D4>Addebita <#F5A347><b>" + (adminFree ? "0" : cost) + " BlazeCoins</b>",
                        "<#B8C8D4>e attiva subito la sponsorizzazione!",
                        "",
                        "<#4ADE80>▸ " + Text.smallCaps("clicca per acquistare")
                ),
                "sponsor_step2_pay",
                true
        ));

        player.openInventory(inv);
    }

    private ItemStack buildPlayerWarpItem(
            FileConfiguration gui,
            String path,
            PlayerWarp warp,
            Player viewer,
            SponsoredEntry sponsoredEntry,
            long nowMs,
            boolean manageView
    ) {
        ItemStack item = new ItemStack(warp.icon());
        applyHead(item, warp.headOwnerUuid(), warp.headOwner(), warp.headTexture());

        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        boolean isSponsored = sponsoredEntry != null && !warp.suspended();
        boolean isSuspended = warp.suspended();
        boolean isOwner = viewer != null && warp.ownerUuid().equals(viewer.getUniqueId());
        boolean isAdmin = viewer != null && viewer.hasPermission("playerwarps.admin");
        boolean favorite = viewer != null && plugin.favorites().isFavorite(viewer.getUniqueId(), warp.name());

        String star = favorite ? gui.getString("placeholders.favorite-star", "<#F5A347>★ ") : "";
        String ownerTag = isOwner ? gui.getString("placeholders.owner-tag", " <#B8C8D4>(ᴛᴜᴏ)") : "";
        String remaining = isSponsored ? SponsoredEntry.formatRemaining(sponsoredEntry.remainingMillis(nowMs)) : "";
        String sponsoredBadge = isSponsored
                ? gui.getString("placeholders.featured-badge", "<#F5A347>✦ ꜱᴘᴏɴꜱᴏʀɪᴢᴢᴀᴛᴏ <#52606D>• <#F1DFBB>%remaining%").replace("%remaining%", remaining)
                : "";
        String suspendedBadge = isSuspended
                ? gui.getString("placeholders.suspended-badge", "<#EF4444>✖ ꜱᴏꜱᴘᴇꜱᴏ <#52606D>• <#B8C8D4>Rank scaduto")
                : "";
        String favStatus = favorite
                ? gui.getString("placeholders.favorite-yes", "<#F5A347>★ Sì")
                : gui.getString("placeholders.favorite-no", "<#B8C8D4>☆ No");
        String rankBadge = warp.rankBadge() == null || warp.rankBadge().isBlank() ? "" : warp.rankBadge() + " ";

        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("%favorite_star%", star);
        placeholders.put("%warp%", warp.name());
        placeholders.put("%warp_plain%", Text.stripFormatting(warp.name()));
        placeholders.put("%owner_tag%", ownerTag);
        placeholders.put("%owner%", warp.ownerName());
        placeholders.put("%rank_badge%", rankBadge);
        placeholders.put("%world%", worldDisplayName(warp.worldName()));
        placeholders.put("%world_raw%", warp.worldName());
        placeholders.put("%visits%", String.valueOf(warp.visits()));
        placeholders.put("%favorite_status%", favStatus);
        placeholders.put("%featured_badge%", sponsoredBadge);
        placeholders.put("%suspended_badge%", suspendedBadge);
        placeholders.put("%remaining%", remaining);
        placeholders.put("%x%", String.valueOf(Math.round(warp.x())));
        placeholders.put("%y%", String.valueOf(Math.round(warp.y())));
        placeholders.put("%z%", String.valueOf(Math.round(warp.z())));
        placeholders.put("%store_url%", plugin.rankManager().storeUrl());

        String rawName = gui.getString(path + ".name", "%favorite_star%<#EDF4F8><b>%warp%</b>%owner_tag%");
        meta.displayName(Text.parseGui(applyPlaceholders(rawName, placeholders)));

        List<String> templateLore = gui.getStringList(path + ".lore");
        if (templateLore.isEmpty()) {
            templateLore = List.of(
                    "%suspended_badge%",
                    "%featured_badge%",
                    "%description%",
                    "<#B8C8D4>▸ " + Text.smallCaps("proprietario") + ": <#EDF4F8>%owner%",
                    "<#B8C8D4>▸ " + Text.smallCaps("visite") + ": <#EDF4F8>%visits%"
            );
        }

        List<Component> lore = new ArrayList<>();
        boolean showDesc = plugin.getConfig().getBoolean("settings.show-descriptions-in-gui", true);
        String noDesc = gui.getString("placeholders.no-description", "");

        for (String line : templateLore) {
            if (line.contains("%suspended_badge%") && !isSuspended) continue;
            if (line.contains("%featured_badge%") && !isSponsored) continue;
            if (line.contains("%edit_hint%")) {
                if (!manageView && (isOwner || isAdmin)) {
                    String hint = gui.getString("placeholders.edit-hint", "<#F5A347>▸ " + Text.smallCaps("shift + click sinistro") + " <#B8C8D4>— Modifica");
                    lore.add(Text.parseGui(applyPlaceholders(hint, placeholders)));
                }
                continue;
            }
            if (line.contains("%description%")) {
                if (!showDesc) continue;
                List<String> descLines = warp.descriptionLines();
                if (descLines.isEmpty()) {
                    if (!noDesc.isEmpty()) {
                        lore.add(Text.parseGui(applyPlaceholders(line.replace("%description%", noDesc), placeholders)));
                    }
                } else {
                    for (String descLine : descLines) {
                        lore.add(Text.parseGui(applyPlaceholders(line.replace("%description%", descLine), placeholders)));
                    }
                }
                continue;
            }
            lore.add(Text.parseGui(applyPlaceholders(line, placeholders)));
        }

        meta.lore(lore);
        if (!isSuspended && isSponsored && gui.getBoolean(path + ".featured-glow", true)) {
            meta.setEnchantmentGlintOverride(true);
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(warpNameKey, PersistentDataType.STRING, warp.name());
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildServerWarpItem(FileConfiguration gui, String path, ServerWarp warp) {
        ItemStack item = new ItemStack(warp.icon());
        applyHead(item, null, null, warp.headTexture());

        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("%warp%", warp.displayName());
        placeholders.put("%id%", warp.id());
        placeholders.put("%world%", worldDisplayName(warp.location().getWorld().getName()));
        placeholders.put("%x%", String.valueOf(Math.round(warp.location().getX())));
        placeholders.put("%y%", String.valueOf(Math.round(warp.location().getY())));
        placeholders.put("%z%", String.valueOf(Math.round(warp.location().getZ())));

        String rawName = gui.getString(path + ".name", "<#C084FC><b>%warp%</b>");
        meta.displayName(Text.parseGui(applyPlaceholders(rawName, placeholders)));

        List<Component> lore = new ArrayList<>();
        for (String line : gui.getStringList(path + ".lore")) {
            if (line.contains("%description%")) {
                if (warp.descriptionLines().isEmpty()) continue;
                for (String descLine : warp.descriptionLines()) {
                    lore.add(Text.parseGui(applyPlaceholders(line.replace("%description%", descLine), placeholders)));
                }
                continue;
            }
            lore.add(Text.parseGui(applyPlaceholders(line, placeholders)));
        }

        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(serverWarpIdKey, PersistentDataType.STRING, warp.id());
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildDescriptionButton(FileConfiguration gui, String path, Map<String, String> ctx, List<String> currentDesc) {
        Material material = Material.matchMaterial(gui.getString(path + ".material", "WRITABLE_BOOK"));
        if (material == null) material = Material.WRITABLE_BOOK;
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        meta.displayName(Text.parseGui(applyPlaceholders(gui.getString(path + ".name", "<#4FD1FF><b>Descrizione</b>"), ctx)));
        List<Component> lore = new ArrayList<>();
        for (String line : gui.getStringList(path + ".lore")) {
            if (line.contains("%current_description%")) {
                if (currentDesc.isEmpty()) {
                    lore.add(Text.parseGui(gui.getString(path + ".empty-line", "<#52606D>  Nessuna descrizione impostata")));
                } else {
                    for (String descLine : currentDesc) {
                        lore.add(Text.parseGui(line.replace("%current_description%", descLine)));
                    }
                }
                continue;
            }
            lore.add(Text.parseGui(applyPlaceholders(line, ctx)));
        }
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "edit_description");
        item.setItemMeta(meta);
        return item;
    }

    private void placeTabs(Inventory inv, FileConfiguration gui, String basePath, Map<String, String> ctx, boolean playersActive, boolean serverActive) {
        if (plugin.essentialsHook().isAvailable()) {
            placeButton(inv, gui, basePath + ".server", ctx, "open_server", serverActive);
        }
        placeButton(inv, gui, basePath + ".players", ctx, "open_browse", playersActive);
    }

    private void placeNavigation(Inventory inv, FileConfiguration gui, String basePath, int page, int totalPages, Map<String, String> ctx) {
        placeButton(inv, gui, basePath + ".close", ctx, "close", false);
        if (page > 0) {
            placeButton(inv, gui, basePath + ".previous", ctx, "prev_page", false);
        }
        placeButton(inv, gui, basePath + ".page", ctx, null, false);
        if (page + 1 < totalPages) {
            placeButton(inv, gui, basePath + ".next", ctx, "next_page", false);
        }
    }

    private void placeButton(Inventory inv, FileConfiguration gui, String path, Map<String, String> ctx, String action, boolean forceGlow) {
        if (!gui.isConfigurationSection(path)) return;
        int slot = gui.getInt(path + ".slot", -1);
        if (slot < 0 || slot >= inv.getSize()) return;
        boolean glow = forceGlow || gui.getBoolean(path + ".glow", false);
        inv.setItem(slot, buildConfigItem(gui, path, ctx, action, glow));
    }

    private void applyDecorativeItems(
            Inventory inv,
            FileConfiguration gui,
            String path,
            Map<String, String> ctx,
            boolean showSponsored,
            boolean showServerTab
    ) {
        ConfigurationSection section = gui.getConfigurationSection(path);
        if (section == null) return;

        for (String key : section.getKeys(false)) {
            if (key.equalsIgnoreCase("sponsored-panels") && !showSponsored) continue;
            if (key.equalsIgnoreCase("server-tab-filler") && showServerTab) continue;
            String itemPath = path + "." + key;
            ItemStack item = buildConfigItem(gui, itemPath, ctx, null, gui.getBoolean(itemPath + ".glow", false));
            for (int slot : gui.getIntegerList(itemPath + ".slots")) {
                if (slot >= 0 && slot < inv.getSize()) {
                    inv.setItem(slot, item);
                }
            }
        }
    }

    private void fillEmptySlots(Inventory inv, FileConfiguration gui, String path, List<Integer> slots, Map<String, String> ctx) {
        if (!gui.isConfigurationSection(path)) return;
        ItemStack filler = buildConfigItem(gui, path, ctx, null, false);
        for (int slot : slots) {
            if (slot >= 0 && slot < inv.getSize()) {
                inv.setItem(slot, filler);
            }
        }
    }

    private ItemStack buildConfigItem(FileConfiguration gui, String path, Map<String, String> ctx, String action, boolean glow) {
        Material material = Material.matchMaterial(gui.getString(path + ".material", "GRAY_STAINED_GLASS_PANE"));
        if (material == null) material = Material.GRAY_STAINED_GLASS_PANE;

        int amount = Math.max(1, Math.min(64, gui.getInt(path + ".amount", 1)));
        ItemStack item = new ItemStack(material, amount);
        String texture = gui.getString(path + ".head-texture", null);
        if (texture != null && !texture.isBlank()) {
            applyHead(item, null, null, texture);
        }

        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        meta.displayName(Text.parseGui(applyPlaceholders(gui.getString(path + ".name", " "), ctx)));
        List<String> rawLore = gui.getStringList(path + ".lore");
        if (!rawLore.isEmpty()) {
            List<Component> lore = new ArrayList<>(rawLore.size());
            for (String line : rawLore) {
                lore.add(Text.parseGui(applyPlaceholders(line, ctx)));
            }
            meta.lore(lore);
        }

        if (glow) meta.setEnchantmentGlintOverride(true);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        if (action != null && !action.isBlank()) {
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        }
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack simpleItem(Material material, String name, List<String> loreLines, String action, boolean glow) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.displayName(Text.parseGui(name));
        if (!loreLines.isEmpty()) {
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(Text.parseGui(line));
            }
            meta.lore(lore);
        }
        if (glow) meta.setEnchantmentGlintOverride(true);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        if (action != null) {
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        }
        item.setItemMeta(meta);
        return item;
    }

    private void applyHead(ItemStack item, UUID ownerUuid, String ownerName, String base64Texture) {
        if (item.getType() != Material.PLAYER_HEAD && item.getType() != Material.PLAYER_WALL_HEAD) return;
        ItemMeta rawMeta = item.getItemMeta();
        if (!(rawMeta instanceof SkullMeta skullMeta)) return;

        if (base64Texture != null && !base64Texture.isBlank()) {
            UUID profileId = ownerUuid != null
                    ? ownerUuid
                    : UUID.nameUUIDFromBytes(base64Texture.getBytes(StandardCharsets.UTF_8));
            PlayerProfile profile = Bukkit.createProfile(profileId, null);
            profile.setProperty(new ProfileProperty("textures", base64Texture));
            skullMeta.setPlayerProfile(profile);
            item.setItemMeta(skullMeta);
            return;
        }
        if (ownerUuid != null) {
            PlayerProfile profile = Bukkit.createProfile(ownerUuid, ownerName);
            skullMeta.setPlayerProfile(profile);
            item.setItemMeta(skullMeta);
            return;
        }
        if (ownerName != null && !ownerName.isBlank()) {
            OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(ownerName);
            if (cached != null) {
                skullMeta.setOwningPlayer(cached);
                item.setItemMeta(skullMeta);
            }
        }
    }

    private void sortWarps(List<PlayerWarp> warps, List<String> favorites, SortMode sortMode) {
        warps.sort((a, b) -> {
            if (sortMode == SortMode.FAVORITES) {
                int ai = favorites.indexOf(WarpNames.normalize(a.name()));
                int bi = favorites.indexOf(WarpNames.normalize(b.name()));
                boolean af = ai >= 0;
                boolean bf = bi >= 0;
                if (af && bf) return Integer.compare(ai, bi);
                if (af) return -1;
                if (bf) return 1;
            }
            return switch (sortMode) {
                case VISITS -> {
                    int cmp = Long.compare(b.visits(), a.visits());
                    yield cmp != 0 ? cmp : compareByName(a, b);
                }
                case RECENT -> {
                    int cmp = Long.compare(b.createdAt(), a.createdAt());
                    yield cmp != 0 ? cmp : compareByName(a, b);
                }
                case NAME, FAVORITES -> compareByName(a, b);
            };
        });
    }

    private int compareByName(PlayerWarp a, PlayerWarp b) {
        return Text.stripFormatting(a.name()).compareToIgnoreCase(Text.stripFormatting(b.name()));
    }

    private Map<String, String> baseContext(
            Player player,
            int page,
            int totalPages,
            RankProfile rank,
            int ownedWarps,
            int totalWarps,
            SortMode sortMode,
            boolean favoritesOnly
    ) {
        Map<String, String> ctx = new HashMap<>();
        ctx.put("%page%", String.valueOf(page));
        ctx.put("%page_display%", String.valueOf(page + 1));
        ctx.put("%previous_page%", String.valueOf(page));
        ctx.put("%next_page%", String.valueOf(page + 2));
        ctx.put("%total_pages%", String.valueOf(totalPages));
        ctx.put("%owned_warps%", String.valueOf(ownedWarps));
        ctx.put("%active_warps%", String.valueOf(player != null ? plugin.storage().countActiveOwned(player.getUniqueId()) : 0));
        ctx.put("%suspended_warps%", String.valueOf(player != null ? plugin.storage().countSuspendedOwned(player.getUniqueId()) : 0));
        ctx.put("%max_warps%", rank.formattedLimit());
        ctx.put("%total_warps%", String.valueOf(totalWarps));
        ctx.put("%rank%", rank.displayName());
        ctx.put("%rank_badge%", rank.badge());
        ctx.put("%sort_mode%", sortMode.label());
        ctx.put("%favorites_state%", favoritesOnly ? "<#4ADE80>Attivo" : "<#B8C8D4>Tutti");
        ctx.put("%sponsor_cost%", String.valueOf(plugin.sponsoredCostCoins()));
        ctx.put("%sponsor_duration%", SponsoredEntry.formatRemaining(plugin.sponsoredDurationMillis() == 0 ? -1L : plugin.sponsoredDurationMillis()));
        ctx.put("%blazecoins%", formattedBalance(player));
        ctx.put("%store_url%", plugin.rankManager().storeUrl());
        return ctx;
    }

    public String formattedBalance(Player player) {
        if (player == null || !plugin.blazeCommonsHook().isAvailable()) return "N/D";
        OptionalInt bal = plugin.blazeCommonsHook().getBalance(player.getUniqueId());
        return bal.isPresent() ? bal.getAsInt() + " BlazeCoins" : "N/D";
    }

    private String applyPlaceholders(String input, Map<String, String> ctx) {
        if (input == null || input.isEmpty()) return "";
        String out = input;
        for (Map.Entry<String, String> entry : ctx.entrySet()) {
            out = out.replace(entry.getKey(), entry.getValue() == null ? "" : entry.getValue());
        }
        return out;
    }

    public String worldDisplayName(String rawWorld) {
        if (rawWorld == null) return "Sconosciuto";
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("world-naming");
        if (section != null) {
            String value = section.getString(rawWorld);
            if (value != null) return value;
        }
        for (Map<?, ?> map : plugin.getConfig().getMapList("world-naming")) {
            Object value = map.get(rawWorld);
            if (value != null) return String.valueOf(value);
        }
        return rawWorld;
    }

    private int normalizeSize(int size) {
        int clamped = Math.max(9, Math.min(54, size));
        return (clamped / 9) * 9;
    }
}
