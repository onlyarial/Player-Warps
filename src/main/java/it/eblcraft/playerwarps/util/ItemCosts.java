package it.eblcraft.playerwarps.util;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ItemCosts {
    private ItemCosts() {}

    public record Cost(Material material, int amount) {}

    public static List<Cost> readCosts(List<Map<?, ?>> raw) {
        List<Cost> costs = new ArrayList<>();
        for (Map<?, ?> map : raw) {
            if (map == null || !map.containsKey("material")) continue;
            Material mat = Material.matchMaterial(String.valueOf(map.get("material")));
            if (mat == null) continue;

            int amount = 1;
            Object amountObject = map.get("amount");
            if (amountObject != null) {
                try {
                    amount = Integer.parseInt(String.valueOf(amountObject).trim());
                } catch (NumberFormatException ignored) {
                    continue;
                }
            }
            if (amount > 0) costs.add(new Cost(mat, amount));
        }
        return costs;
    }

    public static boolean isPlainItem(ItemStack item, Material mat) {
        if (item == null || item.getType() != mat) return false;
        if (!item.hasItemMeta()) return true;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return true;
        return !meta.hasDisplayName()
                && !meta.hasLore()
                && !meta.hasEnchants()
                && !meta.hasCustomModelDataComponent()
                && meta.getPersistentDataContainer().isEmpty();
    }

    public static boolean has(Player player, List<Cost> costs) {
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (Cost cost : costs) {
            int found = 0;
            for (ItemStack item : contents) {
                if (isPlainItem(item, cost.material())) {
                    found += item.getAmount();
                    if (found >= cost.amount()) break;
                }
            }
            if (found < cost.amount()) return false;
        }
        return true;
    }

    public static void take(Player player, List<Cost> costs) {
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (Cost cost : costs) {
            int remaining = cost.amount();
            for (int i = 0; i < contents.length && remaining > 0; i++) {
                ItemStack item = contents[i];
                if (!isPlainItem(item, cost.material())) continue;
                int remove = Math.min(item.getAmount(), remaining);
                item.setAmount(item.getAmount() - remove);
                remaining -= remove;
                if (item.getAmount() <= 0) contents[i] = null;
            }
        }
        player.getInventory().setStorageContents(contents);
        player.updateInventory();
    }

    public static String pretty(List<Cost> costs, String emptyLabel) {
        if (costs == null || costs.isEmpty()) return emptyLabel == null ? "Nessuno" : emptyLabel;
        List<String> parts = new ArrayList<>();
        for (Cost cost : costs) {
            parts.add(cost.amount() + "x " + cost.material().name().toLowerCase(Locale.ROOT).replace('_', ' '));
        }
        return String.join(", ", parts);
    }
}
