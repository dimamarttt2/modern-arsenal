package dev.modernarsenal.compat.cbc;

/** The roll CBC's cannon entity has no angle of its own for: about its barrel, in radians. */
public interface RolledCannon {

    float modernarsenal$roll();

    void modernarsenal$roll(float roll);
}
