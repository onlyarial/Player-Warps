package it.eblcraft.playerwarps.gui;

public enum SortMode {
    DEFAULT("Predefinito"),
    VISITS("Più visitati"),
    RECENT("Più recenti"),
    NAME("Alfabetico");

    private final String label;

    SortMode(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public SortMode next() {
        SortMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }
}
