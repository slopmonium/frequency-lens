package net.blumonium.frequencylens.network;

/** The two independent kinds of highlight the lens can show. */
public enum HighlightChannel {
    /** Drawers sharing the lens's linked frequency; drawn only while a linked lens is held. */
    FREQUENCY,
    /** Drawers whose frequency contains the lens's filter item; drawn until the filter is cleared. */
    ITEM_SEARCH
}
