package net.blumonium.frequencylens.network;

/** The two independent kinds of highlight the lens can show, each only while a matching lens is held. */
public enum HighlightChannel {
    /** Storages sharing the lens's linked frequency. */
    FREQUENCY,
    /** Storages whose shared contents hold the lens's filter item or fluid. */
    SEARCH
}
