package it.eblcraft.playerwarps.rank;

import it.eblcraft.playerwarps.command.PWarpCommand;
import it.eblcraft.playerwarps.hook.LuckPermsHook;
import it.eblcraft.playerwarps.model.PlayerWarp;
import it.eblcraft.playerwarps.util.WarpNames;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WarpSuspensionServiceTest {
    private static final UUID OWNER = UUID.randomUUID();

    private static PlayerWarp warp(String name, long visits, long createdAt, boolean suspended) {
        return new PlayerWarp(
                name, OWNER, "Liam", "world", 0, 64, 0, 0f, 0f,
                Material.ENDER_PEARL, null, null, null, List.of(), visits, createdAt, "✦", suspended
        );
    }

    @Test
    void suspendsAllActiveWarpsWhenRankExpiresToZero() {
        List<PlayerWarp> owned = List.of(
                warp("Shop", 150, 100L, false),
                warp("Farm", 80, 200L, false),
                warp("Museo", 10, 300L, true)
        );

        WarpSuspensionService.ReconciliationPlan plan =
                WarpSuspensionService.planReconciliation(owned, 0, true);

        assertTrue(plan.hasChanges());
        assertEquals(2, plan.toSuspend().size());
        assertEquals(0, plan.toReactivate().size());
        assertEquals(0, plan.totalActiveAfter());
        assertEquals(3, plan.totalSuspendedAfter());
    }

    @Test
    void downgradeKeepsMostVisitedThenOldestWarpsActive() {
        List<PlayerWarp> owned = List.of(
                warp("A_Low", 10, 50L, false),
                warp("B_Top", 500, 300L, false),
                warp("C_TieNew", 100, 400L, false),
                warp("D_TieOld", 100, 100L, false)
        );

        WarpSuspensionService.ReconciliationPlan plan =
                WarpSuspensionService.planReconciliation(owned, 2, true);

        assertEquals(2, plan.totalActiveAfter());
        assertEquals(2, plan.totalSuspendedAfter());
        assertEquals(0, plan.toReactivate().size());
        Set<String> suspendedNames = Set.of(
                plan.toSuspend().get(0).name(),
                plan.toSuspend().get(1).name()
        );
        assertEquals(Set.of("A_Low", "C_TieNew"), suspendedNames);
    }

    @Test
    void renewalAndUnlimitedAndDisabledExpiryReactivateSavedWarps() {
        List<PlayerWarp> owned = List.of(
                warp("Shop", 200, 100L, true),
                warp("Farm", 120, 200L, true),
                warp("Museo", 50, 300L, true)
        );

        WarpSuspensionService.ReconciliationPlan diamante =
                WarpSuspensionService.planReconciliation(owned, 2, true);
        assertEquals(2, diamante.toReactivate().size());
        assertEquals(0, diamante.toSuspend().size());
        assertEquals(2, diamante.totalActiveAfter());
        assertEquals(1, diamante.totalSuspendedAfter());
        assertEquals("Shop", diamante.toReactivate().get(0).name());
        assertEquals("Farm", diamante.toReactivate().get(1).name());

        WarpSuspensionService.ReconciliationPlan unlimited =
                WarpSuspensionService.planReconciliation(owned, -1, true);
        assertEquals(3, unlimited.toReactivate().size());
        assertEquals(0, unlimited.totalSuspendedAfter());

        WarpSuspensionService.ReconciliationPlan disabled =
                WarpSuspensionService.planReconciliation(owned, 0, false);
        assertEquals(3, disabled.toReactivate().size());
        assertEquals(0, disabled.totalSuspendedAfter());
    }

    @Test
    void reconciliationIsIdempotentAndCopyMethodsPreserveSuspendedFlag() {
        PlayerWarp w = warp("Shop", 100, 100L, true);
        assertTrue(w.renamed("Shop2").suspended());
        assertTrue(w.withVisits(101).suspended());
        assertTrue(w.withOwnerName("NewName").suspended());
        assertTrue(w.withRankBadge("◆").suspended());
        assertFalse(w.withSuspended(false).suspended());

        WarpSuspensionService.ReconciliationPlan plan =
                WarpSuspensionService.planReconciliation(List.of(w), 0, true);
        assertFalse(plan.hasChanges());
        assertEquals(0, plan.totalActiveAfter());
        assertEquals(1, plan.totalSuspendedAfter());
    }

    @Test
    void offlineUserDataResolvesWithRankManagerParityAndSyncIsReserved() {
        RankProfile def = new RankProfile("default", 0, "default", null, "Utente", "",
                0, 3, 5, false, false, false, false, false, 0, false);
        RankProfile diamante = new RankProfile("diamante", 10, "diamante", "playerwarps.rank.diamante",
                "Diamante", "◆", 2, 2, 3, true, false, false, true, true, 3, true);

        LuckPermsHook.OfflineUserData data = new LuckPermsHook.OfflineUserData(
                Set.of("diamante"),
                Map.of("playerwarps.limit.4", true, "playerwarps.bypass.delay", false)
        );
        RankProfile resolved = RankManager.resolveFromInputs(
                data.hasPermission("playerwarps.admin"),
                data.groups(),
                data::hasPermission,
                data.grantedPermissions(),
                def,
                List.of(diamante),
                1,
                4
        );
        assertEquals("diamante", resolved.id());
        assertEquals(4, resolved.maxWarps());
        assertEquals(2, resolved.teleportDelaySeconds());
        assertTrue(WarpNames.isReserved("sync"));
        assertTrue(WarpNames.isReserved("sincronizza"));
        assertEquals("10m 5s", PWarpCommand.formatSeconds(605));
        assertEquals("1h", PWarpCommand.formatSeconds(3600));
        assertEquals("45s", PWarpCommand.formatSeconds(45));
    }
}
