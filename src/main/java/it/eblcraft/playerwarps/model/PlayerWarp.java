package it.eblcraft.playerwarps.model;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public class PlayerWarp {
    private final String name;
    private final UUID ownerUuid;
    private final String ownerName;
    private final String worldName;
    private final double x;
    private final double y;
    private final double z;
    private final float yaw;
    private final float pitch;
    private final Material icon;
    private final String headOwner;
    private final UUID headOwnerUuid;
    private final String headTexture;
    private final List<String> descriptionLines;
    private final long visits;
    private final long createdAt;
    private final String rankBadge;
    private final boolean suspended;

    public PlayerWarp(String name, UUID ownerUuid, String ownerName, Location location, Material icon, long createdAt) {
        this(
                name,
                ownerUuid,
                ownerName,
                Objects.requireNonNull(location.getWorld(), "Warp world cannot be null").getName(),
                location.getX(),
                location.getY(),
                location.getZ(),
                location.getYaw(),
                location.getPitch(),
                icon,
                null,
                null,
                null,
                List.of(),
                0L,
                createdAt,
                null,
                false
        );
    }

    public PlayerWarp(
            String name,
            UUID ownerUuid,
            String ownerName,
            String worldName,
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            Material icon,
            String headOwner,
            UUID headOwnerUuid,
            String headTexture,
            List<String> descriptionLines,
            long visits,
            long createdAt,
            String rankBadge
    ) {
        this(name, ownerUuid, ownerName, worldName, x, y, z, yaw, pitch,
                icon, headOwner, headOwnerUuid, headTexture, descriptionLines, visits, createdAt, rankBadge, false);
    }

    public PlayerWarp(
            String name,
            UUID ownerUuid,
            String ownerName,
            String worldName,
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            Material icon,
            String headOwner,
            UUID headOwnerUuid,
            String headTexture,
            List<String> descriptionLines,
            long visits,
            long createdAt,
            String rankBadge,
            boolean suspended
    ) {
        this.name = name;
        this.ownerUuid = ownerUuid;
        this.ownerName = ownerName;
        this.worldName = worldName;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        this.icon = icon == null ? Material.ENDER_PEARL : icon;
        this.headOwner = headOwner;
        this.headOwnerUuid = headOwnerUuid;
        this.headTexture = headTexture;
        this.descriptionLines = cleanDescriptionLines(descriptionLines);
        this.visits = Math.max(0L, visits);
        this.createdAt = createdAt;
        this.rankBadge = rankBadge;
        this.suspended = suspended;
    }

    public String name() { return name; }
    public UUID ownerUuid() { return ownerUuid; }
    public String ownerName() { return ownerName; }
    public String worldName() { return worldName; }
    public double x() { return x; }
    public double y() { return y; }
    public double z() { return z; }
    public float yaw() { return yaw; }
    public float pitch() { return pitch; }
    public Material icon() { return icon; }
    public String headOwner() { return headOwner; }
    public UUID headOwnerUuid() { return headOwnerUuid; }
    public String headTexture() { return headTexture; }
    public String description() { return String.join("\n", descriptionLines); }
    public List<String> descriptionLines() { return Collections.unmodifiableList(descriptionLines); }
    public long visits() { return visits; }
    public long createdAt() { return createdAt; }
    public String rankBadge() { return rankBadge; }
    public boolean suspended() { return suspended; }

    public Location location() {
        World world = Bukkit.getWorld(worldName);
        if (world == null) return null;
        return new Location(world, x, y, z, yaw, pitch);
    }

    public PlayerWarp renamed(String newName) {
        return new PlayerWarp(newName, ownerUuid, ownerName, worldName, x, y, z, yaw, pitch,
                icon, headOwner, headOwnerUuid, headTexture, descriptionLines, visits, createdAt, rankBadge, suspended);
    }

    public PlayerWarp withLocation(Location location) {
        World world = Objects.requireNonNull(location.getWorld(), "Warp world cannot be null");
        return new PlayerWarp(name, ownerUuid, ownerName, world.getName(),
                location.getX(), location.getY(), location.getZ(), location.getYaw(), location.getPitch(),
                icon, headOwner, headOwnerUuid, headTexture, descriptionLines, visits, createdAt, rankBadge, suspended);
    }

    public PlayerWarp withIcon(Material newIcon, String newHeadOwner, UUID newHeadOwnerUuid, String newHeadTexture) {
        return new PlayerWarp(name, ownerUuid, ownerName, worldName, x, y, z, yaw, pitch,
                newIcon, newHeadOwner, newHeadOwnerUuid, newHeadTexture, descriptionLines, visits, createdAt, rankBadge, suspended);
    }

    public PlayerWarp withDescription(String newDescription) {
        return withDescriptionLines(newDescription == null || newDescription.isBlank() ? List.of() : List.of(newDescription));
    }

    public PlayerWarp withDescriptionLines(List<String> newDescriptionLines) {
        return new PlayerWarp(name, ownerUuid, ownerName, worldName, x, y, z, yaw, pitch,
                icon, headOwner, headOwnerUuid, headTexture, newDescriptionLines, visits, createdAt, rankBadge, suspended);
    }

    public PlayerWarp withVisits(long newVisits) {
        return new PlayerWarp(name, ownerUuid, ownerName, worldName, x, y, z, yaw, pitch,
                icon, headOwner, headOwnerUuid, headTexture, descriptionLines, newVisits, createdAt, rankBadge, suspended);
    }

    public PlayerWarp withOwnerName(String newOwnerName) {
        return new PlayerWarp(name, ownerUuid, newOwnerName, worldName, x, y, z, yaw, pitch,
                icon, headOwner, headOwnerUuid, headTexture, descriptionLines, visits, createdAt, rankBadge, suspended);
    }

    public PlayerWarp withRankBadge(String newRankBadge) {
        return new PlayerWarp(name, ownerUuid, ownerName, worldName, x, y, z, yaw, pitch,
                icon, headOwner, headOwnerUuid, headTexture, descriptionLines, visits, createdAt, newRankBadge, suspended);
    }

    public PlayerWarp withSuspended(boolean newSuspended) {
        return new PlayerWarp(name, ownerUuid, ownerName, worldName, x, y, z, yaw, pitch,
                icon, headOwner, headOwnerUuid, headTexture, descriptionLines, visits, createdAt, rankBadge, newSuspended);
    }

    private static List<String> cleanDescriptionLines(List<String> lines) {
        if (lines == null || lines.isEmpty()) return List.of();
        List<String> cleaned = new ArrayList<>();
        for (String line : lines) {
            if (line == null) continue;
            cleaned.add(line);
        }
        return List.copyOf(cleaned);
    }
}
