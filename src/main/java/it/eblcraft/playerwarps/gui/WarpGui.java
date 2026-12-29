package it.eblcraft.playerwarps.gui;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import it.eblcraft.playerwarps.PlayerWarps;
import it.eblcraft.playerwarps.model.PlayerWarp;
import it.eblcraft.playerwarps.model.ServerWarp;
import it.eblcraft.playerwarps.rank.RankProfile;
import it.eblcraft.playerwarps.util.Text;
import it.eblcraft.playerwarps.util.WarpCosts;
import it.eblcraft.playerwarps.util.WarpNames;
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
import java.util.Set;
import java.util.UUID;

public class WarpGui {
    public static final String PDC_ACTION = "pwarp_action";
    public static final String PDC_WARP_NAME = "warp_name";
    public static final String PDC_SERVER_WARP_ID = "server_warp_id";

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

    public void openBrowse(Player player, int page) {
        openBrowse(player, page, SortMode.DEFAULT, false);
    }

    public void openBrowse(Player player, int page, SortMode sortMode, boolean favoritesOnly) {
        SortMode effectiveSort = sortMode == null ? SortMode.DEFAULT : sortMode;
        List<String> favorites = plugin.favorites().favorites(player.getUniqueId());
        Set<String> favoriteSet = new HashSet<>(favorites);
        boolean showFeatured = featuredEnabled() && !favoritesOnly;

        List<PlayerWarp> warps = new ArrayList<>(plugin.storage().getWarps());
        if (favoritesOnly) {
            warps.removeIf(w -> !favoriteSet.contains(WarpNames.normalize(w.name())));
        } else if (showFeatured) {
            Set<String> featuredSet = new HashSet<>(plugin.featured().getFeatured());
            warps.removeIf(w -> featuredSet.contains(WarpNames.normalize(w.name())));
        }

        sortWarps(warps, favorites, effectiveSort);

        FileConfiguration gui = plugin.mainGuiConfig();
        int size = normalizeSize(gui.getInt("browse.size", 54));
        List<Integer> featuredSlots = gui.getIntegerList("browse.featured.slots");
        List<Integer> warpSlots = new ArrayList<>(gui.getIntegerList("browse.warp-slots"));
        if (!showFeatured) {
            for (int slot : featuredSlots) {
                if (!warpSlots.contains(slot)) warpSlots.add(slot);
            }
            warpSlots.sort(Integer::compareTo);
        }
        if (warpSlots.isEmpty()) {
            for (int i = 9; i < Math.min(45, size); i++) warpSlots.add(i);
        }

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
        int totalWarps = plugin.storage().getWarps().size();
        Map<String, String> ctx = baseContext(safePage, totalPages, rank, owned, totalWarps, effectiveSort, favoritesOnly);

        applyDecorativeItems(inv, gui, "browse.items", ctx, showFeatured, plugin.essentialsHook().isAvailable());

        if (showFeatured && !featuredSlots.isEmpty()) {
            fillEmptySlots(inv, gui, "browse.featured-empty", featuredSlots, ctx);
            List<String> featuredNames = plugin.featured().getFeatured();
            for (int i = 0; i < featuredSlots.size(); i++) {
                int slot = featuredSlots.get(i);
                if (slot < 0 || slot >= size) continue;
                if (i < featuredNames.size()) {
                    Optional<PlayerWarp> warp = plugin.storage().getWarp(featuredNames.get(i));
                    if (warp.isPresent()) {
                        inv.setItem(slot, buildPlayerWarpItem(gui, "browse.warp-item", warp.get(), player, true, false));
                    }
                }
            }
        }

        fillEmptySlots(inv, gui, "browse.empty-slot", warpSlots, ctx);

        if (warps.isEmpty()) {
            String emptyPath = favoritesOnly ? "browse.empty-favorites" : "browse.empty-state";
            int emptySlot = gui.getInt(emptyPath + ".slot", 31);
            if (emptySlot >= 0 && emptySlot < size) {
                inv.setItem(emptySlot, buildConfigItem(gui, emptyPath, ctx, null, false));
            }
        } else {
            int start = safePage * perPage;
            for (int i = 0; i < warpSlots.size() && start + i < warps.size(); i++) {
                int slot = warpSlots.get(i);
                if (slot >= 0 && slot < size) {
                    inv.setItem(slot, buildPlayerWarpItem(gui, "browse.warp-item", warps.get(start + i), player, false, false));
                }
            }
        }

        placeTabs(inv, gui, "browse.tabs", ctx, true, false);
        placeNavigation(inv, gui, "browse.navigation", safePage, totalPages, ctx);

        placeButton(inv, gui, "browse.controls.sort", ctx, "sort", effectiveSort != SortMode.DEFAULT);
        placeButton(inv, gui, "browse.controls.favorites", ctx, "favorites_toggle", favoritesOnly);
        if (plugin.rankManager().canManage(player)) {
            placeButton(inv, gui, "browse.controls.manage", ctx, "open_manage", false);
        } else {
            placeButton(inv, gui, "browse.controls.unlock", ctx, "show_store", true);
        }

        player.openInventory(inv);
    }

    public void openServerWarps(Player player, int page) {
        List<ServerWarp> warps = plugin.essentialsHook().getAccessibleWarps(player);
        FileConfiguration gui = plugin.serverWarpsGuiConfig();
        int size = normalizeSize(gui.getInt("server.size", 54));

        List<Integer> warpSlots = gui.getIntegerList("server.warp-slots");
        if (warpSlots.isEmpty()) {
            for (int i = 9; i < Math.min(45, size); i++) warpSlots.add(i);
        }

        int perPage = Math.max(1, warpSlots.size());
        int totalPages = Math.max(1, (int) Math.ceil(warps.size() / (double) perPage));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        String title = gui.getString("server.title", "<gradient:#C084FC:#F5A347><b>✦ Warp del Server</b></gradient>");
        Inventory inv = Bukkit.createInventory(
                new WarpGuiHolder(WarpGuiHolder.Type.SERVER_WARPS, safePage, totalPages, SortMode.DEFAULT, false, null),
                size,
                Text.parseGui(title)
        );

        RankProfile rank = plugin.rankManager().resolve(player);
        int owned = plugin.storage().countOwned(player.getUniqueId());
        Map<String, String> ctx = baseContext(safePage, totalPages, rank, owned, warps.size(), SortMode.DEFAULT, false);

        applyDecorativeItems(inv, gui, "server.items", ctx, false, true);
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

        placeTabs(inv, gui, "server.tabs", ctx, false, true);
        placeNavigation(inv, gui, "server.navigation", safePage, totalPages, ctx);

        player.openInventory(inv);
    }

    public void openManage(Player player, int page) {
        List<PlayerWarp> warps = new ArrayList<>(plugin.storage().ownedBy(player.getUniqueId()));
        warps.sort(Comparator.comparing(w -> Text.stripFormatting(w.name()).toLowerCase(Locale.ROOT)));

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
                new WarpGuiHolder(WarpGuiHolder.Type.MANAGE, safePage, totalPages, SortMode.DEFAULT, false, null),
                size,
                Text.parseGui(title)
        );

        RankProfile rank = plugin.rankManager().resolve(player);
        int owned = warps.size();
        Map<String, String> ctx = baseContext(safePage, totalPages, rank, owned, owned, SortMode.DEFAULT, false);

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
                    inv.setItem(slot, buildPlayerWarpItem(gui, "manage.warp-item", warps.get(start + i), player, false, true));
                }
            }
        }

        placeButton(inv, gui, "manage.navigation.back", ctx, "open_browse", false);
        placeNavigation(inv, gui, "manage.navigation", safePage, totalPages, ctx);

        player.openInventory(inv);
    }

    public void openEdit(Player player, PlayerWarp warp) {
        FileConfiguration gui = plugin.editGuiConfig();
        int size = normalizeSize(gui.getInt("edit.size", 36));
        String plainName = Text.stripFormatting(warp.name());
        String rawTitle = gui.getString("edit.title", "<#10171E>Modifica: <reset>%warp%");
        Inventory inv = Bukkit.createInventory(
                new WarpGuiHolder(WarpGuiHolder.Type.EDIT, 0, 1, SortMode.DEFAULT, false, warp.name()),
                size,
                Text.parseGui(rawTitle.replace("%warp%", warp.name()).replace("%warp_plain%", plainName))
        );

        RankProfile rank = plugin.rankManager().resolve(player);
        boolean isFeatured = plugin.featured().isFeatured(warp.name());
        String featuredStatus = isFeatured ? "<#4ADE80>Attivo" : "<#B8C8D4>Non attivo";
        String featuredCost = WarpCosts.pretty(plugin, WarpCosts.readFeaturedCost(plugin));
        List<String> currentDesc = warp.descriptionLines();

        Map<String, String> ctx = new HashMap<>();
        ctx.put("%warp%", warp.name());
        ctx.put("%warp_plain%", plainName);
        ctx.put("%world%", worldDisplayName(warp.worldName()));
        ctx.put("%x%", String.valueOf(Math.round(warp.x())));
        ctx.put("%y%", String.valueOf(Math.round(warp.y())));
        ctx.put("%z%", String.valueOf(Math.round(warp.z())));
        ctx.put("%visits%", String.valueOf(warp.visits()));
        ctx.put("%featured_status%", featuredStatus);
        ctx.put("%featured_cost%", featuredCost);
        ctx.put("%desc_count%", String.valueOf(currentDesc.size()));
        ctx.put("%rank%", rank.displayName());
        ctx.put("%store_url%", plugin.rankManager().storeUrl());

        applyDecorativeItems(inv, gui, "edit.items", ctx, false, false);

        int previewSlot = gui.getInt("edit.preview-slot", 4);
        if (previewSlot >= 0 && previewSlot < size) {
            inv.setItem(previewSlot, buildPlayerWarpItem(gui, "edit.preview-item", warp, player, isFeatured, true));
        }

        placeButton(inv, gui, "edit.actions.move", ctx, "edit_move", false);
        placeButton(inv, gui, "edit.actions.icon", ctx, "edit_icon", false);
        placeButton(inv, gui, "edit.actions.rename", ctx, "edit_rename", false);

        ItemStack descItem = buildDescriptionButton(gui, "edit.actions.description", ctx, currentDesc);
        int descSlot = gui.getInt("edit.actions.description.slot", 20);
        if (descSlot >= 0 && descSlot < size && descItem != null) {
            inv.setItem(descSlot, descItem);
        }

        if (featuredEnabled()) {
            boolean canFeature = rank.allowFeatured() || player.hasPermission("playerwarps.admin");
            String featurePath = canFeature ? "edit.actions.feature" : "edit.actions.feature-locked";
            placeButton(inv, gui, featurePath, ctx, canFeature ? "edit_feature" : "edit_feature_locked", isFeatured);
        }

        placeButton(inv, gui, "edit.actions.teleport", ctx, "edit_teleport", false);
        placeButton(inv, gui, "edit.actions.back", ctx, "open_manage", false);
        placeButton(inv, gui, "edit.actions.delete", ctx, "edit_delete", false);

        player.openInventory(inv);
    }

    public void openConfirmDelete(Player player, PlayerWarp warp) {
        int size = 27;
        Inventory inv = Bukkit.createInventory(
                new WarpGuiHolder(WarpGuiHolder.Type.CONFIRM_DELETE, 0, 1, SortMode.DEFAULT, false, warp.name()),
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

    private ItemStack buildPlayerWarpItem(
            FileConfiguration gui,
            String path,
            PlayerWarp warp,
            Player viewer,
            boolean isFeatured,
            boolean manageView
    ) {
        ItemStack item = new ItemStack(warp.icon());
        applyHead(item, warp.headOwnerUuid(), warp.headOwner(), warp.headTexture());

        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        boolean isOwner = viewer != null && warp.ownerUuid().equals(viewer.getUniqueId());
        boolean isAdmin = viewer != null && viewer.hasPermission("playerwarps.admin");
        boolean favorite = viewer != null && plugin.favorites().isFavorite(viewer.getUniqueId(), warp.name());

        String star = favorite ? gui.getString("placeholders.favorite-star", "<#F5A347>★ ") : "";
        String ownerTag = isOwner ? gui.getString("placeholders.owner-tag", " <#B8C8D4>(" + Text.smallCaps("tuo") + ")") : "";
        String featuredBadge = isFeatured ? gui.getString("placeholders.featured-badge", "<#C084FC>✦ " + Text.smallCaps("in evidenza")) : "";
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
        placeholders.put("%featured_badge%", featuredBadge);
        placeholders.put("%x%", String.valueOf(Math.round(warp.x())));
        placeholders.put("%y%", String.valueOf(Math.round(warp.y())));
        placeholders.put("%z%", String.valueOf(Math.round(warp.z())));

        String rawName = gui.getString(path + ".name", "%favorite_star%<#EDF4F8><b>%warp%</b>%owner_tag%");
        meta.displayName(Text.parseGui(applyPlaceholders(rawName, placeholders)));

        List<String> templateLore = gui.getStringList(path + ".lore");
        if (templateLore.isEmpty()) {
            templateLore = List.of("%description%", "<#B8C8D4>▸ " + Text.smallCaps("proprietario") + ": <#EDF4F8>%owner%", "<#B8C8D4>▸ " + Text.smallCaps("visite") + ": <#EDF4F8>%visits%");
        }

        List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
        boolean showDesc = plugin.getConfig().getBoolean("settings.show-descriptions-in-gui", true);
        String noDesc = gui.getString("placeholders.no-description", "");

        for (String line : templateLore) {
            if (line.contains("%featured_badge%") && !isFeatured) continue;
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
        if (isFeatured && gui.getBoolean(path + ".featured-glow", true)) {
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

        List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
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
        List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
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
            boolean showFeatured,
            boolean showServerTab
    ) {
        ConfigurationSection section = gui.getConfigurationSection(path);
        if (section == null) return;

        for (String key : section.getKeys(false)) {
            if (key.equalsIgnoreCase("featured-panels") && !showFeatured) continue;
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
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>(rawLore.size());
            for (String line : rawLore) {
                lore.add(Text.parseGui(applyPlaceholders(line, ctx)));
            }
            meta.lore(lore);
        }

        if (glow) {
            meta.setEnchantmentGlintOverride(true);
        }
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
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>(loreLines.size());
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

    /**
     * Applies a custom texture or cached player profile without blocking the server main thread.
     */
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
            if (sortMode == SortMode.DEFAULT) {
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
                case NAME, DEFAULT -> compareByName(a, b);
            };
        });
    }

    private int compareByName(PlayerWarp a, PlayerWarp b) {
        return Text.stripFormatting(a.name()).compareToIgnoreCase(Text.stripFormatting(b.name()));
    }

    private Map<String, String> baseContext(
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
        ctx.put("%max_warps%", rank.formattedLimit());
        ctx.put("%total_warps%", String.valueOf(totalWarps));
        ctx.put("%rank%", rank.displayName());
        ctx.put("%rank_badge%", rank.badge());
        ctx.put("%sort_mode%", sortMode.label());
        ctx.put("%favorites_state%", favoritesOnly ? "<#4ADE80>Attivo" : "<#B8C8D4>Tutti");
        ctx.put("%featured_cost%", WarpCosts.pretty(plugin, WarpCosts.readFeaturedCost(plugin)));
        ctx.put("%store_url%", plugin.rankManager().storeUrl());
        return ctx;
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

    private boolean featuredEnabled() {
        return plugin.getConfig().getBoolean("settings.featured-warps-enabled", true);
    }

    private int normalizeSize(int size) {
        int clamped = Math.max(9, Math.min(54, size));
        return (clamped / 9) * 9;
    }
}
