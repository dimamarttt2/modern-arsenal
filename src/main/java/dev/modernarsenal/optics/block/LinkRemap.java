package dev.modernarsenal.optics.block;

/** Rewrites a linked block position (packed) in saved data, for a schematic; null drops the link. */
@FunctionalInterface
public interface LinkRemap {

    Long map(long pos);
}
