package it.eblcraft.playerwarps.hook;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.permission.Permission;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class VaultHook {
    private Economy economy;
    private Permission permission;

    public void setup() {
        economy = null;
        permission = null;
        if (!Bukkit.getPluginManager().isPluginEnabled("Vault")) return;

        RegisteredServiceProvider<Economy> econProvider =
                Bukkit.getServicesManager().getRegistration(Economy.class);
        if (econProvider != null) {
            economy = econProvider.getProvider();
        }

        RegisteredServiceProvider<Permission> permProvider =
                Bukkit.getServicesManager().getRegistration(Permission.class);
        if (permProvider != null) {
            permission = permProvider.getProvider();
        }
    }

    public Economy economy() {
        return economy;
    }

    public boolean hasEconomy() {
        return economy != null;
    }

    public Set<String> getPlayerGroups(Player player) {
        if (permission == null || player == null) return Collections.emptySet();
        try {
            String[] raw = permission.getPlayerGroups(player);
            if (raw == null || raw.length == 0) return Collections.emptySet();
            Set<String> groups = new HashSet<>();
            for (String g : raw) {
                if (g != null && !g.isBlank()) {
                    groups.add(g.toLowerCase(Locale.ROOT));
                }
            }
            return groups;
        } catch (UnsupportedOperationException ex) {
            return Collections.emptySet();
        }
    }
}
