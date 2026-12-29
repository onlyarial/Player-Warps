package it.eblcraft.playerwarps.storage;

import it.eblcraft.playerwarps.gui.SortMode;
import it.eblcraft.playerwarps.model.SponsoredEntry;
import it.eblcraft.playerwarps.util.WarpNames;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SponsoredEntryTest {
    private static final long MINUTE = 60_000L;
    private static final long HOUR = 3_600_000L;
    private static final long DAY = 86_400_000L;

    @Test
    void formatsRemainingDurationInItalian() {
        assertEquals("Permanente", SponsoredEntry.formatRemaining(-1L));
        assertEquals("Scaduto", SponsoredEntry.formatRemaining(0L));
        assertEquals("< 1m", SponsoredEntry.formatRemaining(15_000L));
        assertEquals("15m", SponsoredEntry.formatRemaining(15 * MINUTE));
        assertEquals("5h 20m", SponsoredEntry.formatRemaining(5 * HOUR + 20 * MINUTE));
        assertEquals("6g 14h", SponsoredEntry.formatRemaining(6 * DAY + 14 * HOUR));
        assertEquals("7g", SponsoredEntry.formatRemaining(7 * DAY));
    }

    @Test
    void detectsExpirationAndExtendsDurationFromCurrentOrActiveExpiry() {
        long now = 1_000_000_000L;
        UUID buyer = UUID.randomUUID();

        SponsoredEntry active = new SponsoredEntry("shop", buyer, "Liam", now - HOUR, now + 2 * DAY);
        assertFalse(active.isPermanent());
        assertFalse(active.isExpired(now));
        assertEquals(2 * DAY, active.remainingMillis(now));

        SponsoredEntry extended = active.withExtendedExpiry(7 * DAY, now);
        assertEquals(now + 9 * DAY, extended.expiresAt());

        SponsoredEntry expired = new SponsoredEntry("old", buyer, "Liam", now - 10 * DAY, now - MINUTE);
        assertTrue(expired.isExpired(now));
        assertEquals(0L, expired.remainingMillis(now));

        SponsoredEntry renewed = expired.withExtendedExpiry(7 * DAY, now);
        assertEquals(now + 7 * DAY, renewed.expiresAt());

        SponsoredEntry permanent = new SponsoredEntry("perm", buyer, "Staff", now, 0L);
        assertTrue(permanent.isPermanent());
        assertFalse(permanent.isExpired(now + 365 * DAY));
        assertEquals(0L, permanent.withExtendedExpiry(7 * DAY, now).expiresAt());
    }

    @Test
    void visitsIsDefaultSortModeAndSponsorWordsAreReserved() {
        assertEquals(SortMode.VISITS, SortMode.values()[0]);
        assertTrue(WarpNames.isReserved("sponsor"));
        assertTrue(WarpNames.isReserved("sponsorizza"));
        assertTrue(WarpNames.isReserved("unsponsor"));
        assertTrue(WarpNames.isReserved("rimuovisponsor"));
        assertTrue(WarpNames.isReserved("players"));
        assertTrue(WarpNames.isReserved("giocatori"));
    }
}
