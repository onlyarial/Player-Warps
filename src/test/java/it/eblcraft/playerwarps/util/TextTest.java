package it.eblcraft.playerwarps.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextTest {

    @Test
    void convertsLegacyAndHexColorsToMiniMessage() {
        assertEquals("<#ff66cc><bold>Ciao", Text.toMiniMessage("&#ff66cc&lCiao"));
        assertEquals("<#F5A347>Test", Text.toMiniMessage("&x&F&5&A&3&4&7Test"));
        assertEquals("<green>Ok <reset>No", Text.toMiniMessage("&aOk &rNo"));
        assertEquals("<gradient:#4FD1FF:#F5A347>EBLCraft</gradient>",
                Text.toMiniMessage("<gradient:#4FD1FF:#F5A347>EBLCraft</gradient>"));
    }

    @Test
    void stripsAllFormattingCleanly() {
        assertEquals("Mio Warp", Text.stripFormatting("&#ff66cc&lMio <gradient:#4FD1FF:#F5A347>Warp</gradient>"));
        assertEquals("Spawn", Text.stripFormatting("§x§f§5§a§3§4§7§lSpawn"));
    }

    @Test
    void convertsAsciiToSmallCapsAndPreservesAccents() {
        assertEquals("ᴘʀᴏᴘʀɪᴇᴛᴀʀɪᴏ", Text.smallCaps("proprietario"));
        assertEquals("ᴘɪù ᴠɪꜱɪᴛᴀᴛɪ", Text.smallCaps("Più visitati"));
    }

    @Test
    void sanitizesPlayerInputAccordingToPermissions() {
        String raw = "<click:run_command:'/op me'><hover:show_text:'x'>&kSecret &aCiao &#ff0000Hex <gradient:#000:#fff>Grad</gradient>";

        // No colors allowed: strips legacy and escapes tags
        String plainOnly = Text.sanitizePlayerInput(raw, false, false, false);
        assertFalse(plainOnly.contains("<click"));
        assertFalse(plainOnly.contains("<hover"));
        assertFalse(plainOnly.contains("&k"));
        assertFalse(plainOnly.contains("&a"));
        assertFalse(plainOnly.contains("&#ff0000"));
        assertTrue(plainOnly.contains("\\<gradient:#000:#fff>"));
        assertTrue(Text.stripFormatting(plainOnly).contains("<gradient:#000:#fff>"));

        // Classic colors only (Diamante): strips dangerous tags, obfuscated, hex, and gradients
        String colorsOnly = Text.sanitizePlayerInput(raw, true, false, false);
        assertFalse(colorsOnly.contains("<click"));
        assertFalse(colorsOnly.contains("<hover"));
        assertFalse(colorsOnly.contains("&k"));
        assertFalse(colorsOnly.contains("&#ff0000"));
        assertFalse(colorsOnly.contains("<gradient"));
        assertTrue(colorsOnly.contains("&aCiao"));

        // Colors + Hex (Netherite): keeps hex/gradients, still strips dangerous tags & obfuscated
        String withHex = Text.sanitizePlayerInput(raw, true, true, false);
        assertFalse(withHex.contains("<click"));
        assertFalse(withHex.contains("<hover"));
        assertFalse(withHex.contains("&k"));
        assertTrue(withHex.contains("&#ff0000Hex"));
        assertTrue(withHex.contains("<gradient:#000:#fff>Grad</gradient>"));
    }
}
