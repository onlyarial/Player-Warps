package it.eblcraft.playerwarps.rank;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RankManagerTest {

    private static final RankProfile DEFAULT = new RankProfile(
            "default", 0, "default", null, "Utente", "",
            0, 3, 5, false, false, false, false, false, 0, false
    );

    private static final RankProfile DIAMANTE = new RankProfile(
            "diamante", 10, "diamante", "playerwarps.rank.diamante", "Diamante", "◆",
            2, 2, 3, true, false, false, true, true, 3, true
    );

    private static final RankProfile NETHERITE = new RankProfile(
            "netherite", 20, "netherite", "playerwarps.rank.netherite", "Netherite", "✦",
            5, 1, 0, true, true, true, true, true, 6, true
    );

    private static final List<RankProfile> TIERS = List.of(DIAMANTE, NETHERITE);

    @Test
    void unrankedDefaultCannotCreateWarps() {
        RankProfile resolved = RankManager.resolveFromInputs(
                false, Set.of("default"), p -> false, List.of(), DEFAULT, TIERS, 1, 4
        );
        assertEquals("default", resolved.id());
        assertFalse(resolved.canCreate());
        assertFalse(resolved.ranked());
        assertEquals(0, resolved.maxWarps());
    }

    @Test
    void diamanteGetsColorsButNoHexOrFeatured() {
        RankProfile resolved = RankManager.resolveFromInputs(
                false, Set.of("diamante"), p -> false, List.of(), DEFAULT, TIERS, 1, 4
        );
        assertEquals("diamante", resolved.id());
        assertTrue(resolved.canCreate());
        assertEquals(2, resolved.maxWarps());
        assertTrue(resolved.allowColors());
        assertFalse(resolved.allowHex());
        assertFalse(resolved.allowFeatured());
        assertEquals(2, resolved.teleportDelaySeconds());
        assertEquals(3, resolved.teleportCooldownSeconds());
    }

    @Test
    void netheriteBeatsDiamanteWhenBothPresent() {
        Set<String> perms = Set.of("playerwarps.rank.diamante", "playerwarps.rank.netherite");
        RankProfile resolved = RankManager.resolveFromInputs(
                false, Set.of("diamante"), perms::contains, perms, DEFAULT, TIERS, 1, 4
        );
        assertEquals("netherite", resolved.id());
        assertEquals(5, resolved.maxWarps());
        assertTrue(resolved.allowColors());
        assertTrue(resolved.allowHex());
        assertTrue(resolved.allowFeatured());
        assertEquals(1, resolved.teleportDelaySeconds());
        assertEquals(0, resolved.teleportCooldownSeconds());
    }

    @Test
    void numericLimitPermissionRaisesMaxWarps() {
        Set<String> perms = Set.of("playerwarps.limit.10");
        RankProfile resolved = RankManager.resolveFromInputs(
                false, Set.of("diamante"), perms::contains, perms, DEFAULT, TIERS, 1, 4
        );
        assertEquals(10, resolved.maxWarps());
        assertTrue(resolved.ranked());
    }

    @Test
    void unlimitedPermissionAndAdminBypassLimits() {
        Set<String> unlimitedPerm = Set.of("playerwarps.limit.unlimited");
        RankProfile unlimited = RankManager.resolveFromInputs(
                false, Set.of("default"), unlimitedPerm::contains, unlimitedPerm, DEFAULT, TIERS, 1, 4
        );
        assertTrue(unlimited.isUnlimited());
        assertEquals("∞", unlimited.formattedLimit());

        RankProfile admin = RankManager.resolveFromInputs(
                true, Set.of(), p -> false, List.of(), DEFAULT, TIERS, 1, 4
        );
        assertEquals("admin", admin.id());
        assertTrue(admin.isUnlimited());
        assertTrue(admin.allowHex());
        assertTrue(admin.allowFeatured());
        assertEquals(0, admin.teleportDelaySeconds());
        assertEquals(0, admin.teleportCooldownSeconds());
    }
}
