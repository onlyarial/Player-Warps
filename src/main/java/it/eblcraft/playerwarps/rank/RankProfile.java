package it.eblcraft.playerwarps.rank;

public record RankProfile(
        String id,
        int priority,
        String groupName,
        String permission,
        String displayName,
        String badge,
        int maxWarps,
        int teleportDelaySeconds,
        int teleportCooldownSeconds,
        boolean allowColors,
        boolean allowHex,
        boolean allowFeatured,
        boolean allowCustomIcon,
        boolean allowDescription,
        int maxDescriptionLines,
        boolean ranked
) {
    public boolean isUnlimited() {
        return maxWarps < 0;
    }

    public boolean canCreate() {
        return maxWarps != 0;
    }

    public String formattedLimit() {
        return isUnlimited() ? "∞" : String.valueOf(maxWarps);
    }
}
