package it.eblcraft.playerwarps.hook;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class LuckPermsHook {
    private LuckPerms luckPerms;

    public void setup() {
        luckPerms = null;
        if (!Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) return;
        RegisteredServiceProvider<LuckPerms> provider =
                Bukkit.getServicesManager().getRegistration(LuckPerms.class);
        if (provider != null) {
            luckPerms = provider.getProvider();
        }
    }

    public boolean isAvailable() {
        return luckPerms != null;
    }

    public Set<String> getPlayerGroups(Player player) {
        if (luckPerms == null || player == null) return Collections.emptySet();
        User user = luckPerms.getUserManager().getUser(player.getUniqueId());
        if (user == null) return Collections.emptySet();

        Set<String> groups = new HashSet<>();
        String primary = user.getPrimaryGroup();
        if (primary != null && !primary.isBlank()) {
            groups.add(primary.toLowerCase(Locale.ROOT));
        }
        for (Group inherited : user.getInheritedGroups(user.getQueryOptions())) {
            String name = inherited.getName();
            if (name != null && !name.isBlank()) {
                groups.add(name.toLowerCase(Locale.ROOT));
            }
        }
        return groups;
    }
}
