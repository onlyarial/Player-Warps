package it.eblcraft.playerwarps.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WarpNamesTest {

    @Test
    void normalizesColorsSpacesAndCase() {
        assertEquals("negozio vip", WarpNames.normalize("  &#4FD1FF&lNegozio   <gradient:#fff:#000>VIP</gradient>  "));
        assertEquals("cafe", WarpNames.normalize("ｃａｆｅ"));
    }

    @Test
    void validatesVisibleLengthAndControlCharacters() {
        assertTrue(WarpNames.isValid("&#4FD1FF&lShop", 4));
        assertFalse(WarpNames.isValid("&#4FD1FF&lShop", 3));
        assertFalse(WarpNames.isValid("&#4FD1FF   ", 32));
        assertFalse(WarpNames.isValid("Bad\nName", 32));
    }

    @Test
    void blocksReservedEnglishAndItalianSubcommands() {
        assertTrue(WarpNames.isReserved("set"));
        assertTrue(WarpNames.isReserved("crea"));
        assertTrue(WarpNames.isReserved("&#F5A347Elimina"));
        assertTrue(WarpNames.isReserved("SERVER"));
        assertTrue(WarpNames.isReserved("gestisci"));
        assertTrue(WarpNames.isReserved("rimuovievidenza"));
        assertFalse(WarpNames.isReserved("MercatoSpawn"));
        assertFalse(WarpNames.isReserved("CasaDiLiam"));
    }
}
