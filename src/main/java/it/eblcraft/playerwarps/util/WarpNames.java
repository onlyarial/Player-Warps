package it.eblcraft.playerwarps.util;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;

public final class WarpNames {
    private static final Set<String> RESERVED = Set.of(
            "help", "aiuto",
            "set", "create", "crea", "imposta",
            "delete", "del", "remove", "elimina", "rimuovi",
            "rename", "rinomina",
            "move", "setloc", "sposta",
            "seticon", "icon", "icona",
            "favorite", "fav", "preferito", "preferiti",
            "description", "desc", "setdesc", "descrizione",
            "feature", "setfeatured", "evidenza",
            "unfeature", "rimuovievidenza",
            "sponsor", "sponsorizza",
            "unsponsor", "rimuovisponsor",
            "list", "menu", "gui", "lista",
            "manage", "gestisci", "miei",
            "edit", "modifica",
            "server", "official", "essentials", "ufficiali",
            "players", "player", "giocatori",
            "info",
            "sync", "sincronizza",
            "reload", "ricarica"
    );

    private WarpNames() {}

    public static String join(String[] args, int start) {
        return join(args, start, args.length);
    }

    public static String join(String[] args, int start, int endExclusive) {
        StringBuilder builder = new StringBuilder();
        for (int i = start; i < endExclusive; i++) {
            if (i > start) builder.append(' ');
            builder.append(args[i]);
        }
        return builder.toString().trim();
    }

    public static String normalize(String input) {
        if (input == null) return "";
        String stripped = Text.stripFormatting(input);
        String normalized = Normalizer.normalize(stripped, Normalizer.Form.NFKC);
        return normalized.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    public static boolean isValid(String input, int maxVisibleLength) {
        if (input == null) return false;
        String visible = Text.stripFormatting(input).trim();
        if (visible.isEmpty()) return false;
        if (maxVisibleLength >= 0 && visible.length() > maxVisibleLength) return false;

        for (int i = 0; i < visible.length(); i++) {
            if (Character.isISOControl(visible.charAt(i))) return false;
        }
        return true;
    }

    public static boolean isReserved(String input) {
        return RESERVED.contains(normalize(input));
    }
}
