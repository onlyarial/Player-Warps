package it.eblcraft.playerwarps.util;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Text {
    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private static final Pattern AMP_HEX_SHORT = Pattern.compile("&#([A-Fa-f0-9]{6})");
    private static final Pattern AMP_HEX_EXPANDED = Pattern.compile("(?i)&x(&[0-9a-f]){6}");
    private static final Pattern SECTION_HEX_EXPANDED = Pattern.compile("(?i)§x(§[0-9a-f]){6}");
    private static final Pattern LEGACY_CODE = Pattern.compile("(?i)[&§]([0-9a-fk-or])");
    private static final Pattern LEGACY_OBF = Pattern.compile("(?i)[&§]k");

    private static final Pattern MINI_HEX = Pattern.compile("(?i)</?(?:#[0-9a-f]{6}|color\\b[^>]*|c:[^>]*|gradient\\b[^>]*|rainbow\\b[^>]*)>");
    private static final Pattern MINI_OBF = Pattern.compile("(?i)</?(?:obf|obfuscated)>");
    private static final Pattern DANGEROUS_TAGS = Pattern.compile(
            "(?i)</?(?:click|hover|insertion|selector|nbt|translatable|lang|key|keybind|font|newline|br|score|pride|shadow)(?:[:\\s][^>]*)?>"
    );

    private static final char[] SMALL_CAPS_MAP = {
            'ᴀ', 'ʙ', 'ᴄ', 'ᴅ', 'ᴇ', 'ꜰ', 'ɢ', 'ʜ', 'ɪ', 'ᴊ', 'ᴋ', 'ʟ', 'ᴍ',
            'ɴ', 'ᴏ', 'ᴘ', 'ǫ', 'ʀ', 'ꜱ', 'ᴛ', 'ᴜ', 'ᴠ', 'ᴡ', 'x', 'ʏ', 'ᴢ'
    };

    private Text() {}

    /**
     * Converts legacy {@code &}/{@code §} color codes and hex notations into MiniMessage tags
     * while preserving native MiniMessage formatting tags.
     */
    public static String toMiniMessage(String input) {
        if (input == null || input.isEmpty()) return "";

        String result = replaceExpandedHex(input, AMP_HEX_EXPANDED);
        result = replaceExpandedHex(result, SECTION_HEX_EXPANDED);

        Matcher shortHex = AMP_HEX_SHORT.matcher(result);
        StringBuilder hexBuffer = new StringBuilder();
        while (shortHex.find()) {
            shortHex.appendReplacement(hexBuffer, Matcher.quoteReplacement("<#" + shortHex.group(1) + ">"));
        }
        shortHex.appendTail(hexBuffer);

        Matcher legacy = LEGACY_CODE.matcher(hexBuffer.toString());
        StringBuilder legacyBuffer = new StringBuilder();
        while (legacy.find()) {
            String replacement = legacyToTag(legacy.group(1).toLowerCase(Locale.ROOT).charAt(0));
            legacy.appendReplacement(legacyBuffer, Matcher.quoteReplacement(replacement));
        }
        legacy.appendTail(legacyBuffer);
        return legacyBuffer.toString();
    }

    public static Component parse(String input) {
        if (input == null || input.isEmpty()) return Component.empty();
        return MINI_MESSAGE.deserialize(toMiniMessage(input));
    }

    /**
     * Parses text for GUI titles, item display names, and lore with default italics disabled.
     */
    public static Component parseGui(String input) {
        if (input == null || input.isEmpty()) return Component.empty();
        return Component.empty().decoration(TextDecoration.ITALIC, false).append(parse(input));
    }

    public static String stripFormatting(String input) {
        if (input == null || input.isEmpty()) return "";
        return PLAIN.serialize(parse(input));
    }

    /**
     * Sanitizes player-supplied warp names and descriptions according to rank permissions,
     * always stripping dangerous interactive or layout Adventure tags.
     */
    public static String sanitizePlayerInput(String input, boolean allowColors, boolean allowHex, boolean allowObfuscated) {
        if (input == null || input.isEmpty()) return "";

        if (!allowColors) {
            String cleaned = AMP_HEX_SHORT.matcher(input).replaceAll("");
            cleaned = AMP_HEX_EXPANDED.matcher(cleaned).replaceAll("");
            cleaned = SECTION_HEX_EXPANDED.matcher(cleaned).replaceAll("");
            cleaned = LEGACY_CODE.matcher(cleaned).replaceAll("");
            cleaned = DANGEROUS_TAGS.matcher(cleaned).replaceAll("");
            return MINI_MESSAGE.escapeTags(cleaned);
        }

        String cleaned = DANGEROUS_TAGS.matcher(input).replaceAll("");
        // Run twice to defend against nested obfuscation tricks like <cl<click>ick:...>
        cleaned = DANGEROUS_TAGS.matcher(cleaned).replaceAll("");

        if (!allowObfuscated) {
            cleaned = LEGACY_OBF.matcher(cleaned).replaceAll("");
            cleaned = MINI_OBF.matcher(cleaned).replaceAll("");
        }

        if (!allowHex) {
            cleaned = AMP_HEX_SHORT.matcher(cleaned).replaceAll("");
            cleaned = AMP_HEX_EXPANDED.matcher(cleaned).replaceAll("");
            cleaned = SECTION_HEX_EXPANDED.matcher(cleaned).replaceAll("");
            cleaned = MINI_HEX.matcher(cleaned).replaceAll("");
            cleaned = MINI_HEX.matcher(cleaned).replaceAll("");
        }

        return cleaned;
    }

    /**
     * Converts ASCII letters to Unicode Small Caps while preserving Italian accented letters.
     */
    public static String smallCaps(String input) {
        if (input == null || input.isEmpty()) return "";
        StringBuilder out = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c >= 'a' && c <= 'z') {
                out.append(SMALL_CAPS_MAP[c - 'a']);
            } else if (c >= 'A' && c <= 'Z') {
                out.append(SMALL_CAPS_MAP[c - 'A']);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    public static void send(CommandSender sender, String prefix, String message) {
        if (message == null || message.isEmpty()) return;
        sender.sendMessage(parse((prefix == null ? "" : prefix) + message));
    }

    public static void sendRaw(CommandSender sender, String message) {
        if (message == null || message.isEmpty()) return;
        sender.sendMessage(parse(message));
    }

    /**
     * Plays a sound via Adventure Key, accepting both Mojang keys ({@code ui.button.click})
     * and legacy enum names ({@code UI_BUTTON_CLICK}). Invalid keys are silently ignored.
     */
    public static void playSound(Player player, String key, float volume, float pitch) {
        if (player == null || key == null || key.isBlank()) return;
        String normalized = key.trim().toLowerCase(Locale.ROOT);
        if (!normalized.contains(".") && normalized.contains("_")) {
            normalized = normalizeLegacySoundKey(normalized);
        }
        try {
            Key soundKey = Key.key(normalized);
            player.playSound(Sound.sound(soundKey, Sound.Source.MASTER, volume, pitch));
        } catch (Exception ignored) {
            // Invalid sound key configured by admin; ignore safely without breaking gameplay.
        }
    }

    private static String normalizeLegacySoundKey(String legacyEnum) {
        String lower = legacyEnum.toLowerCase(Locale.ROOT);
        // Handle common multi-word Mojang namespaces first (e.g. BLOCK_NOTE_BLOCK_PLING -> block.note_block.pling)
        String[] prefixes = {
                "block_note_block_", "block_amethyst_block_", "block_wooden_door_", "block_iron_door_",
                "block_chest_", "block_ender_chest_", "block_beacon_", "block_anvil_", "block_portal_",
                "block_glass_", "block_stone_", "entity_enderman_", "entity_player_", "entity_experience_orb_",
                "entity_villager_", "entity_item_", "entity_firework_rocket_", "ui_toast_", "ui_button_",
                "ui_cartography_table_", "item_chorus_fruit_"
        };
        for (String prefix : prefixes) {
            if (lower.startsWith(prefix)) {
                int firstUnderscore = prefix.indexOf('_');
                String category = prefix.substring(0, firstUnderscore);
                String middle = prefix.substring(firstUnderscore + 1, prefix.length() - 1);
                String rest = lower.substring(prefix.length());
                return category + "." + middle + "." + rest;
            }
        }
        int first = lower.indexOf('_');
        if (first > 0) {
            return lower.substring(0, first) + "." + lower.substring(first + 1);
        }
        return lower;
    }

    private static String replaceExpandedHex(String input, Pattern pattern) {
        Matcher matcher = pattern.matcher(input);
        StringBuilder buffer = new StringBuilder();
        while (matcher.find()) {
            String raw = matcher.group();
            StringBuilder hex = new StringBuilder(6);
            for (int i = 3; i < raw.length(); i += 2) {
                hex.append(raw.charAt(i));
            }
            matcher.appendReplacement(buffer, Matcher.quoteReplacement("<#" + hex + ">"));
        }
        matcher.appendTail(buffer);
        return buffer.toString();
    }

    private static String legacyToTag(char code) {
        return switch (code) {
            case '0' -> "<black>";
            case '1' -> "<dark_blue>";
            case '2' -> "<dark_green>";
            case '3' -> "<dark_aqua>";
            case '4' -> "<dark_red>";
            case '5' -> "<dark_purple>";
            case '6' -> "<gold>";
            case '7' -> "<gray>";
            case '8' -> "<dark_gray>";
            case '9' -> "<blue>";
            case 'a' -> "<green>";
            case 'b' -> "<aqua>";
            case 'c' -> "<red>";
            case 'd' -> "<light_purple>";
            case 'e' -> "<yellow>";
            case 'f' -> "<white>";
            case 'k' -> "<obfuscated>";
            case 'l' -> "<bold>";
            case 'm' -> "<strikethrough>";
            case 'n' -> "<underlined>";
            case 'o' -> "<italic>";
            case 'r' -> "<reset>";
            default -> "";
        };
    }
}
