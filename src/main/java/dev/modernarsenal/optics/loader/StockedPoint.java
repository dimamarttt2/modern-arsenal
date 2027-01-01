package dev.modernarsenal.optics.loader;

/** An arm's source that hands over one item at a time from a slot that holds many. */
public interface StockedPoint {

    /** How many the slot holds. */
    int modernarsenal$stock(int slot);
}
