package it.eblcraft.playerwarps.model;

import org.bukkit.Location;
import org.bukkit.Material;

import java.util.List;

public record ServerWarp(
        String id,
        String displayName,
        Location location,
        Material icon,
        String headTexture,
        List<String> descriptionLines,
        int order
) {
    public ServerWarp {
        descriptionLines = descriptionLines == null ? List.of() : List.copyOf(descriptionLines);
        icon = icon == null ? Material.LODESTONE : icon;
    }
}
