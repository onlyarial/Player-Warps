package it.eblcraft.playerwarps.model;

import java.util.UUID;

public record SponsoredEntry(
        String warpKey,
        UUID buyerUuid,
        String buyerName,
        long startedAt,
        long expiresAt
) {
    private static final long MINUTE_MS = 60_000L;
    private static final long HOUR_MS = 3_600_000L;
    private static final long DAY_MS = 86_400_000L;

    public boolean isPermanent() {
        return expiresAt <= 0L;
    }

    public boolean isExpired(long nowMs) {
        return expiresAt > 0L && expiresAt <= nowMs;
    }

    public long remainingMillis(long nowMs) {
        if (isPermanent()) return -1L;
        return Math.max(0L, expiresAt - nowMs);
    }

    public SponsoredEntry withExtendedExpiry(long addedMillis, long nowMs) {
        if (isPermanent() || addedMillis <= 0L) {
            return new SponsoredEntry(warpKey, buyerUuid, buyerName, startedAt, 0L);
        }
        long base = Math.max(expiresAt, nowMs);
        return new SponsoredEntry(warpKey, buyerUuid, buyerName, startedAt, base + addedMillis);
    }

    public SponsoredEntry withWarpKey(String newWarpKey) {
        return new SponsoredEntry(newWarpKey, buyerUuid, buyerName, startedAt, expiresAt);
    }

    public static String formatRemaining(long remainingMillis) {
        if (remainingMillis < 0L) return "Permanente";
        if (remainingMillis == 0L) return "Scaduto";

        long days = remainingMillis / DAY_MS;
        long hours = (remainingMillis % DAY_MS) / HOUR_MS;
        long minutes = (remainingMillis % HOUR_MS) / MINUTE_MS;

        if (days > 0L) {
            return hours > 0L ? days + "g " + hours + "h" : days + "g";
        }
        if (hours > 0L) {
            return minutes > 0L ? hours + "h " + minutes + "m" : hours + "h";
        }
        if (minutes > 0L) {
            return minutes + "m";
        }
        return "< 1m";
    }
}
