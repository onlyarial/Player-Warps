package it.eblcraft.playerwarps.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

public class WarpGuiHolder implements InventoryHolder {
    public enum Type {
        SERVER_WARPS,
        BROWSE,
        MANAGE,
        EDIT,
        CONFIRM_DELETE,
        SPONSOR_SELECT,
        SPONSOR_CONFIRM_1,
        SPONSOR_CONFIRM_2
    }

    private final Type type;
    private final int page;
    private final int totalPages;
    private final SortMode sortMode;
    private final boolean favoritesOnly;
    private final String targetWarpName;
    private final long openedAtMs;

    public WarpGuiHolder(Type type, int page, int totalPages, SortMode sortMode, boolean favoritesOnly, String targetWarpName) {
        this.type = type;
        this.page = page;
        this.totalPages = Math.max(1, totalPages);
        this.sortMode = sortMode == null ? SortMode.VISITS : sortMode;
        this.favoritesOnly = favoritesOnly;
        this.targetWarpName = targetWarpName;
        this.openedAtMs = System.currentTimeMillis();
    }

    public Type type() { return type; }
    public int page() { return page; }
    public int totalPages() { return totalPages; }
    public SortMode sortMode() { return sortMode; }
    public boolean favoritesOnly() { return favoritesOnly; }
    public String targetWarpName() { return targetWarpName; }
    public long openedAtMs() { return openedAtMs; }

    @Override
    public Inventory getInventory() { return null; }
}
