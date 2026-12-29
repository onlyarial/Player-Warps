package it.eblcraft.playerwarps.listener;

import it.eblcraft.playerwarps.PlayerWarps;
import it.eblcraft.playerwarps.command.PWarpCommand;
import it.eblcraft.playerwarps.model.PlayerWarp;
import it.eblcraft.playerwarps.model.ServerWarp;
import it.eblcraft.playerwarps.rank.RankProfile;
import it.eblcraft.playerwarps.util.SafeLocation;
import it.eblcraft.playerwarps.util.Text;
import it.eblcraft.playerwarps.util.WarpNames;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public class TeleportListener implements Listener {
    private static final int TICK_INTERVAL = 2;

    private final PlayerWarps plugin;
    private final Map<UUID, PendingTeleport> pending = new HashMap<>();
    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private final Map<UUID, Long> ownerTeleportCooldowns = new HashMap<>();
    private final Map<String, Long> visitCooldowns = new HashMap<>();

    public TeleportListener(PlayerWarps plugin) {
        this.plugin = plugin;
    }

    public void startPlayerWarpTeleport(Player player, PlayerWarp warp) {
        boolean isAdmin = player.hasPermission("playerwarps.admin");
        if (warp.suspended() && !isAdmin) {
            sendSuspendedMessage(player, warp);
            return;
        }
        Location target = warp.location();
        if (target == null) {
            Text.send(player, msg("prefix"), msg("teleport-world-not-loaded"));
            return;
        }
        startTeleport(player, warp.name(), warp.name(), target, "teleport.player-warp", true, null, warp.ownerUuid());
    }

    public void startServerWarpTeleport(Player player, ServerWarp warp) {
        if (plugin.getConfig().getBoolean("server-warps.teleport-via-essentials", false)) {
            plugin.essentialsHook().teleportViaEssentials(player, warp.id());
            return;
        }
        Location target = warp.location();
        if (target == null || target.getWorld() == null) {
            Text.send(player, msg("prefix"), msg("teleport-world-not-loaded"));
            return;
        }
        startTeleport(player, warp.displayName(), null, target, "teleport.server-warp", false, warp.id(), null);
    }

    private void startTeleport(
            Player player,
            String displayName,
            String playerWarpName,
            Location target,
            String effectPath,
            boolean isPlayerWarp,
            String serverWarpId,
            UUID warpOwnerUuid
    ) {
        if (isPlayerWarp && !player.hasPermission("playerwarps.use")) {
            Text.send(player, msg("prefix"), msg("no-permission"));
            return;
        }
        if (!isPlayerWarp && serverWarpId != null
                && (!player.hasPermission("playerwarps.serverwarps")
                || !plugin.essentialsHook().canAccessWarp(player, serverWarpId))) {
            Text.send(player, msg("prefix"), msg("server-warp-no-permission"));
            return;
        }

        if (!plugin.getConfig().getBoolean("settings.allow-cross-world", true)
                && !target.getWorld().equals(player.getWorld())) {
            Text.send(player, msg("prefix"), msg("cross-world-disabled"));
            return;
        }

        boolean isAdmin = player.hasPermission("playerwarps.admin");
        boolean isOwner = isPlayerWarp && warpOwnerUuid != null && warpOwnerUuid.equals(player.getUniqueId());
        long now = System.currentTimeMillis();

        if (isOwner && !isAdmin) {
            if (!plugin.getConfig().getBoolean("anti-home-abuse.allow-owner-teleport", true)) {
                Text.send(player, msg("prefix"), msg("owner-teleport-disabled"));
                Text.playSound(player, "entity.villager.no", 0.6f, 1.0f);
                return;
            }
            if (!player.hasPermission("playerwarps.bypass.cooldown")) {
                Long ownerCdUntil = ownerTeleportCooldowns.get(player.getUniqueId());
                if (ownerCdUntil != null && ownerCdUntil > now) {
                    long remSec = Math.max(1L, (long) Math.ceil((ownerCdUntil - now) / 1000.0));
                    Text.send(player, msg("prefix"), msg("owner-teleport-cooldown")
                            .replace("%time%", PWarpCommand.formatSeconds(remSec)));
                    Text.playSound(player, "entity.villager.no", 0.6f, 1.0f);
                    return;
                }
            }
        }

        if (!isAdmin && plugin.getConfig().getBoolean("settings.safe-warp.check-on-teleport", true)
                && !SafeLocation.isSafe(target)) {
            Text.send(player, msg("prefix"), msg("teleport-unsafe"));
            Text.playSound(player, "entity.villager.no", 0.7f, 1.0f);
            return;
        }

        RankProfile rank = plugin.rankManager().resolve(player);
        Long expiresAt = cooldowns.get(player.getUniqueId());
        if (!isAdmin && expiresAt != null && expiresAt > now) {
            long remainingSeconds = Math.max(1L, (long) Math.ceil((expiresAt - now) / 1000.0));
            Text.send(player, msg("prefix"),
                    msg("teleport-cooldown").replace("%seconds%", String.valueOf(remainingSeconds)));
            Text.playSound(player, "entity.villager.no", 0.6f, 1.0f);
            return;
        }

        cancel(player, false);

        int delaySeconds = isAdmin ? 0 : Math.max(0, rank.teleportDelaySeconds());
        if (delaySeconds <= 0) {
            executeTeleport(player, displayName, playerWarpName, target, effectPath, isPlayerWarp, serverWarpId, warpOwnerUuid, rank);
            return;
        }

        long totalTicks = delaySeconds * 20L;
        BossBar bossBar = null;
        if (plugin.getConfig().getBoolean(effectPath + ".bossbar.enabled", true)) {
            String barText = plugin.getConfig().getString(effectPath + ".bossbar.text", "<#4FD1FF>Teletrasporto verso <#EDF4F8>%warp%</#EDF4F8>...");
            BossBar.Color barColor = parseBarColor(plugin.getConfig().getString(effectPath + ".bossbar.color", "BLUE"));
            BossBar.Overlay barStyle = parseBarOverlay(plugin.getConfig().getString(effectPath + ".bossbar.style", "PROGRESS"));
            bossBar = BossBar.bossBar(
                    Text.parse(barText.replace("%warp%", displayName).replace("%seconds%", String.valueOf(delaySeconds))),
                    1.0f,
                    barColor,
                    barStyle
            );
            player.showBossBar(bossBar);
        }

        Text.send(player, msg("prefix"),
                msg("teleport-starting").replace("%warp%", displayName).replace("%seconds%", String.valueOf(delaySeconds)));
        showCountdownTitle(player, displayName, delaySeconds, effectPath);
        playTickSound(player, effectPath);

        BossBar activeBar = bossBar;
        long[] elapsedTicks = {0L};
        int[] lastShownSecond = {delaySeconds};

        BukkitTask task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!player.isOnline()) {
                cancel(player, false);
                return;
            }

            elapsedTicks[0] += TICK_INTERVAL;
            long remainingTicks = Math.max(0L, totalTicks - elapsedTicks[0]);

            if (activeBar != null) {
                float progress = Math.max(0.0f, Math.min(1.0f, remainingTicks / (float) totalTicks));
                activeBar.progress(progress);
            }

            if (plugin.getConfig().getBoolean(effectPath + ".particles.enabled", true)) {
                spawnSwirl(player, effectPath, elapsedTicks[0]);
            }

            int remainingSeconds = (int) Math.ceil(remainingTicks / 20.0);
            if (remainingSeconds > 0 && remainingSeconds < lastShownSecond[0]) {
                lastShownSecond[0] = remainingSeconds;
                if (activeBar != null) {
                    String barText = plugin.getConfig().getString(effectPath + ".bossbar.text", "<#4FD1FF>Teletrasporto verso <#EDF4F8>%warp%</#EDF4F8>...");
                    activeBar.name(Text.parse(barText.replace("%warp%", displayName).replace("%seconds%", String.valueOf(remainingSeconds))));
                }
                showCountdownTitle(player, displayName, remainingSeconds, effectPath);
                playTickSound(player, effectPath);
            }

            if (remainingTicks <= 0L) {
                PendingTeleport removed = pending.remove(player.getUniqueId());
                if (removed != null) {
                    removed.task().cancel();
                    if (removed.bossBar() != null) player.hideBossBar(removed.bossBar());
                }
                executeTeleport(player, displayName, playerWarpName, target, effectPath, isPlayerWarp, serverWarpId, warpOwnerUuid, rank);
            }
        }, TICK_INTERVAL, TICK_INTERVAL);

        pending.put(player.getUniqueId(), new PendingTeleport(task, bossBar));
    }

    private void executeTeleport(
            Player player,
            String displayName,
            String playerWarpName,
            Location target,
            String effectPath,
            boolean isPlayerWarp,
            String serverWarpId,
            UUID warpOwnerUuid,
            RankProfile rank
    ) {
        if (!player.isOnline()) return;

        boolean isAdmin = player.hasPermission("playerwarps.admin");
        if (isPlayerWarp) {
            if (!player.hasPermission("playerwarps.use")) {
                Text.send(player, msg("prefix"), msg("no-permission"));
                return;
            }
            if (playerWarpName != null) {
                Optional<PlayerWarp> currentOpt = plugin.storage().getWarp(playerWarpName);
                if (currentOpt.isEmpty()) {
                    Text.send(player, msg("prefix"), msg("warp-not-found"));
                    return;
                }
                if (currentOpt.get().suspended() && !isAdmin) {
                    sendSuspendedMessage(player, currentOpt.get());
                    return;
                }
            }
        }
        if (!isPlayerWarp && serverWarpId != null
                && (!player.hasPermission("playerwarps.serverwarps")
                || !plugin.essentialsHook().canAccessWarp(player, serverWarpId))) {
            Text.send(player, msg("prefix"), msg("server-warp-no-permission"));
            return;
        }

        player.teleportAsync(target).thenAccept(success -> plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            if (!success) {
                Text.send(player, msg("prefix"), msg("teleport-world-not-loaded"));
                return;
            }
            long now = System.currentTimeMillis();
            boolean isOwner = isPlayerWarp && warpOwnerUuid != null && warpOwnerUuid.equals(player.getUniqueId());
            if (isPlayerWarp && playerWarpName != null) {
                boolean allowOwnerVisits = plugin.getConfig().getBoolean("anti-home-abuse.count-owner-visits", false);
                long visitCooldownMs = Math.max(0L, plugin.getConfig().getLong("anti-home-abuse.visit-count-cooldown-seconds", 300L)) * 1000L;
                if (!isOwner || allowOwnerVisits) {
                    String visitKey = player.getUniqueId() + ":" + WarpNames.normalize(playerWarpName);
                    Long lastVisit = visitCooldowns.get(visitKey);
                    if (visitCooldownMs == 0L || lastVisit == null || now - lastVisit >= visitCooldownMs) {
                        plugin.storage().incrementVisits(playerWarpName);
                        if (visitCooldownMs > 0L) {
                            if (visitCooldowns.size() > 4096) {
                                visitCooldowns.entrySet().removeIf(e -> now - e.getValue() >= visitCooldownMs);
                            }
                            visitCooldowns.put(visitKey, now);
                        }
                    }
                }
                if (isOwner && !isAdmin && !player.hasPermission("playerwarps.bypass.cooldown")) {
                    long ownerCdSec = Math.max(0L, plugin.getConfig().getLong("anti-home-abuse.owner-teleport-cooldown-seconds", 60L));
                    if (ownerCdSec > 0L) {
                        ownerTeleportCooldowns.put(player.getUniqueId(), now + ownerCdSec * 1000L);
                    }
                }
            }
            if (!isAdmin && rank.teleportCooldownSeconds() > 0) {
                cooldowns.put(player.getUniqueId(), now + (rank.teleportCooldownSeconds() * 1000L));
            }
            if (plugin.getConfig().getBoolean(effectPath + ".particles.enabled", true)) {
                spawnArrivalBurst(player, effectPath);
            }
            String arriveSound = plugin.getConfig().getString(effectPath + ".arrival-sound", "entity.enderman.teleport");
            float arriveVol = (float) plugin.getConfig().getDouble(effectPath + ".sound.volume", 0.8);
            Text.playSound(player, arriveSound, arriveVol, 1.15f);

            if (plugin.getConfig().getBoolean(effectPath + ".title.enabled", true)) {
                String doneTitle = plugin.getConfig().getString(effectPath + ".title.arrived-title", "<gradient:#4FD1FF:#F5A347><b>✦ Arrivato!</b></gradient>");
                String doneSub = plugin.getConfig().getString(effectPath + ".title.arrived-subtitle", "<#EDF4F8>%warp%</#EDF4F8>");
                player.showTitle(Title.title(
                        Text.parse(doneTitle.replace("%warp%", displayName)),
                        Text.parse(doneSub.replace("%warp%", displayName)),
                        Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(900), Duration.ofMillis(350))
                ));
            }
            Text.send(player, msg("prefix"), msg("teleported").replace("%warp%", displayName));
        }));
    }

    private void sendSuspendedMessage(Player player, PlayerWarp warp) {
        if (warp.ownerUuid().equals(player.getUniqueId())) {
            Text.send(player, msg("prefix"), msg("warp-suspended-owner")
                    .replace("%warp%", warp.name())
                    .replace("%store_url%", plugin.rankManager().storeUrl()));
        } else {
            Text.send(player, msg("prefix"), msg("warp-suspended-public"));
        }
        Text.playSound(player, "entity.villager.no", 0.7f, 1.0f);
    }

    private void showCountdownTitle(Player player, String displayName, int seconds, String effectPath) {
        if (plugin.getConfig().getBoolean(effectPath + ".title.enabled", true)) {
            String titleStr = plugin.getConfig().getString(effectPath + ".title.countdown-title", "<gradient:#4FD1FF:#3B82F6><b>TELETRASPORTO</b></gradient>");
            String subStr = plugin.getConfig().getString(effectPath + ".title.countdown-subtitle", "<#B8C8D4>Attendi <#EDF4F8><b>%seconds%s</b></#EDF4F8>...");
            player.showTitle(Title.title(
                    Text.parse(titleStr.replace("%warp%", displayName).replace("%seconds%", String.valueOf(seconds))),
                    Text.parse(subStr.replace("%warp%", displayName).replace("%seconds%", String.valueOf(seconds))),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(1200), Duration.ofMillis(200))
            ));
        }
        if (plugin.getConfig().getBoolean(effectPath + ".actionbar.enabled", true)) {
            String actionStr = plugin.getConfig().getString(effectPath + ".actionbar.text", "<#B8C8D4>Teletrasporto in <#F5A347><b>%seconds%s</b> <#B8C8D4>• Non muoverti");
            player.sendActionBar(Text.parse(actionStr.replace("%warp%", displayName).replace("%seconds%", String.valueOf(seconds))));
        }
    }

    private void playTickSound(Player player, String effectPath) {
        if (!plugin.getConfig().getBoolean(effectPath + ".sound.enabled", true)) return;
        String sound = plugin.getConfig().getString(effectPath + ".sound.tick-sound", "block.note_block.pling");
        float volume = (float) plugin.getConfig().getDouble(effectPath + ".sound.volume", 0.6);
        float pitch = (float) plugin.getConfig().getDouble(effectPath + ".sound.pitch", 1.2);
        Text.playSound(player, sound, volume, pitch);
    }

    private void spawnSwirl(Player player, String effectPath, long elapsedTicks) {
        Location center = player.getLocation();
        if (center.getWorld() == null) return;
        String hex = plugin.getConfig().getString(effectPath + ".particles.color", "#4FD1FF");
        float size = (float) plugin.getConfig().getDouble(effectPath + ".particles.size", 1.0);
        Particle.DustOptions dust = new Particle.DustOptions(parseColor(hex), Math.max(0.2f, size));

        double angle = elapsedTicks * 0.45;
        double radius = 0.85;
        double height = (elapsedTicks % 20) * 0.1;
        for (int i = 0; i < 2; i++) {
            double a = angle + (i * Math.PI);
            double x = Math.cos(a) * radius;
            double z = Math.sin(a) * radius;
            Location point = center.clone().add(x, height, z);
            center.getWorld().spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0, dust);
        }
    }

    private void spawnArrivalBurst(Player player, String effectPath) {
        Location center = player.getLocation().add(0, 1.0, 0);
        if (center.getWorld() == null) return;
        String hex = plugin.getConfig().getString(effectPath + ".particles.color", "#4FD1FF");
        int count = Math.max(5, plugin.getConfig().getInt(effectPath + ".particles.count", 24));
        Particle.DustOptions dust = new Particle.DustOptions(parseColor(hex), 1.15f);
        center.getWorld().spawnParticle(Particle.DUST, center, count, 0.55, 0.75, 0.55, 0.02, dust);
        center.getWorld().spawnParticle(Particle.PORTAL, center, Math.max(8, count / 2), 0.4, 0.6, 0.4, 0.15);
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        if (!plugin.getConfig().getBoolean("settings.cancel-teleport-on-move", true)) return;
        if (!pending.containsKey(event.getPlayer().getUniqueId())) return;
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) return;
        if (from.getBlockX() != to.getBlockX()
                || from.getBlockY() != to.getBlockY()
                || from.getBlockZ() != to.getBlockZ()) {
            cancel(event.getPlayer(), true);
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (!plugin.getConfig().getBoolean("settings.cancel-teleport-on-damage", true)) return;
        if (pending.containsKey(player.getUniqueId())) {
            cancel(player, true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cancel(event.getPlayer(), false);
    }

    public void cancelAll() {
        for (Map.Entry<UUID, PendingTeleport> entry : new HashMap<>(pending).entrySet()) {
            entry.getValue().task().cancel();
            if (entry.getValue().bossBar() != null) {
                Player player = plugin.getServer().getPlayer(entry.getKey());
                if (player != null) {
                    player.hideBossBar(entry.getValue().bossBar());
                }
            }
        }
        pending.clear();
    }

    public void clearCooldowns() {
        cooldowns.clear();
        ownerTeleportCooldowns.clear();
        visitCooldowns.clear();
    }

    private void cancel(Player player, boolean notify) {
        PendingTeleport teleport = pending.remove(player.getUniqueId());
        if (teleport == null) return;
        teleport.task().cancel();
        if (teleport.bossBar() != null) {
            player.hideBossBar(teleport.bossBar());
        }
        if (notify) {
            Text.send(player, msg("prefix"), msg("teleport-cancelled"));
            Text.playSound(player, "entity.villager.no", 0.6f, 0.95f);
        }
    }

    private BossBar.Color parseBarColor(String raw) {
        if (raw == null) return BossBar.Color.BLUE;
        try {
            return BossBar.Color.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return BossBar.Color.BLUE;
        }
    }

    private BossBar.Overlay parseBarOverlay(String raw) {
        if (raw == null) return BossBar.Overlay.PROGRESS;
        try {
            return BossBar.Overlay.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return BossBar.Overlay.PROGRESS;
        }
    }

    private Color parseColor(String hex) {
        if (hex == null) return Color.fromRGB(0x4FD1FF);
        String cleaned = hex.trim().replace("#", "");
        try {
            int rgb = Integer.parseInt(cleaned, 16);
            return Color.fromRGB(rgb);
        } catch (NumberFormatException ignored) {
            return Color.fromRGB(0x4FD1FF);
        }
    }

    private String msg(String key) {
        return plugin.message(key);
    }

    private record PendingTeleport(BukkitTask task, BossBar bossBar) {}
}
