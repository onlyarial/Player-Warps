package it.eblcraft.playerwarps.util;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.EnumSet;
import java.util.Set;

public final class SafeLocation {
    private static final Set<Material> HAZARDS = EnumSet.of(
            Material.LAVA,
            Material.FIRE,
            Material.SOUL_FIRE,
            Material.CAMPFIRE,
            Material.SOUL_CAMPFIRE,
            Material.CACTUS,
            Material.SWEET_BERRY_BUSH,
            Material.POWDER_SNOW,
            Material.WITHER_ROSE,
            Material.POINTED_DRIPSTONE,
            Material.MAGMA_BLOCK
    );

    private SafeLocation() {}

    public static boolean isSafe(Location loc) {
        if (loc == null) return false;
        World world = loc.getWorld();
        if (world == null) return false;

        int blockX = loc.getBlockX();
        int blockY = loc.getBlockY();
        int blockZ = loc.getBlockZ();

        if (blockY < world.getMinHeight() || blockY >= world.getMaxHeight() - 1) return false;

        Block feet = world.getBlockAt(blockX, blockY, blockZ);
        Block head = world.getBlockAt(blockX, blockY + 1, blockZ);

        if (!isSafeEmpty(feet) || !isSafeEmpty(head)) return false;

        Block below1 = world.getBlockAt(blockX, blockY - 1, blockZ);
        if (isSafeSupport(below1)) return true;

        if (isSafeEmpty(below1) && blockY - 2 >= world.getMinHeight()) {
            Block below2 = world.getBlockAt(blockX, blockY - 2, blockZ);
            return isSafeSupport(below2);
        }
        return false;
    }

    private static boolean isSafeEmpty(Block block) {
        Material type = block.getType();
        if (HAZARDS.contains(type)) return false;
        return block.isPassable();
    }

    private static boolean isSafeSupport(Block block) {
        Material type = block.getType();
        if (type.isAir() || HAZARDS.contains(type)) return false;
        return type.isSolid();
    }
}
