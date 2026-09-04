package com.oncearial.playerwarps.util;

import com.oncearial.playerwarps.PlayerWarps;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class WarpCosts {
    private WarpCosts() {}

    public record Cost(List<ItemCosts.Cost> items, boolean moneyEnabled, double moneyAmount) {
        public boolean isEmpty() {
            return items.isEmpty() && (!moneyEnabled || moneyAmount <= 0.0D);
        }
    }

    public enum PaymentResult {
        PAID,
        MISSING_ITEMS,
        MISSING_MONEY,
        VAULT_UNAVAILABLE,
        WITHDRAW_FAILED
    }

    @SuppressWarnings("unchecked")
    public static Cost readCreateCost(PlayerWarps plugin) {
        FileConfiguration config = plugin.getConfig();
        return new Cost(
                ItemCosts.readCosts((List<Map<?, ?>>)(List<?>) config.getMapList("costs.create-warp")),
                config.getBoolean("costs.create-warp-money.enabled", false),
                config.getDouble("costs.create-warp-money.amount", 0.0D)
        );
    }

    @SuppressWarnings("unchecked")
    public static Cost readFeaturedCost(PlayerWarps plugin) {
        FileConfiguration config = plugin.getConfig();
        List<Map<?, ?>> itemCost = (List<Map<?, ?>>)(List<?>) config.getMapList("costs.featured-cost");
        if (itemCost.isEmpty()) {
            itemCost = (List<Map<?, ?>>)(List<?>) config.getMapList("featured-cost");
        }

        return new Cost(
                ItemCosts.readCosts(itemCost),
                config.getBoolean("costs.featured-money.enabled", false),
                config.getDouble("costs.featured-money.amount", 0.0D)
        );
    }

    public static PaymentResult pay(PlayerWarps plugin, Player player, Cost cost) {
        if (!ItemCosts.has(player, cost.items())) return PaymentResult.MISSING_ITEMS;

        Economy economy = plugin.economy();
        if (cost.moneyEnabled() && cost.moneyAmount() > 0.0D) {
            if (economy == null) return PaymentResult.VAULT_UNAVAILABLE;
            if (!economy.has(player, cost.moneyAmount())) return PaymentResult.MISSING_MONEY;
        }

        if (cost.moneyEnabled() && cost.moneyAmount() > 0.0D) {
            EconomyResponse response = economy.withdrawPlayer(player, cost.moneyAmount());
            if (!response.transactionSuccess()) return PaymentResult.WITHDRAW_FAILED;
        }

        ItemCosts.take(player, cost.items());

        return PaymentResult.PAID;
    }

    public static String pretty(PlayerWarps plugin, Cost cost) {
        List<String> parts = new ArrayList<>();
        if (!cost.items().isEmpty()) parts.add(ItemCosts.pretty(cost.items()));
        if (cost.moneyEnabled() && cost.moneyAmount() > 0.0D) parts.add(formatMoney(plugin, cost.moneyAmount()));
        if (parts.isEmpty()) return "nothing";
        return String.join(", ", parts);
    }

    private static String formatMoney(PlayerWarps plugin, double amount) {
        Economy economy = plugin.economy();
        if (economy != null) return economy.format(amount);
        return "$" + String.format(java.util.Locale.US, "%,.2f", amount);
    }
}
