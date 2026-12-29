package it.eblcraft.playerwarps.listener;

import it.eblcraft.playerwarps.PlayerWarps;
import it.eblcraft.playerwarps.util.Text;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

import java.util.List;
import java.util.Locale;

public class AliasListener implements Listener {
    private final PlayerWarps plugin;

    public AliasListener(PlayerWarps plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onCommand(PlayerCommandPreprocessEvent event) {
        List<String> aliases = plugin.getConfig().getStringList("settings.gui-aliases");
        if (aliases.isEmpty()) return;

        String rawMessage = event.getMessage().trim();
        if (rawMessage.length() <= 1 || !rawMessage.startsWith("/")) return;

        // Only intercept bare alias calls (no arguments) so subcommands are never hijacked.
        String[] parts = rawMessage.substring(1).split("\\s+");
        if (parts.length != 1) return;

        String command = parts[0].toLowerCase(Locale.ROOT);
        Player player = event.getPlayer();

        for (String alias : aliases) {
            if (alias == null || alias.isBlank()) continue;
            String cleaned = alias.replace("/", "").trim().toLowerCase(Locale.ROOT);
            if (!command.equals(cleaned)) continue;

            event.setCancelled(true);
            if (!player.hasPermission("playerwarps.gui")) {
                Text.send(player, plugin.message("prefix"), plugin.message("no-permission"));
                return;
            }
            plugin.warpGui().openBrowse(player, 0);
            return;
        }
    }
}
