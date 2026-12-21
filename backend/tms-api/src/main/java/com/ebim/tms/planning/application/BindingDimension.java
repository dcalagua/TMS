package com.ebim.tms.planning.application;

/** The dimension of a load closest to its vehicle's limit (ADR-022 section 7): what fills the truck. */
public enum BindingDimension {
    WEIGHT,
    VOLUME,
    FLOOR,
    /** The tallest stack against the vehicle's height; never a sum. */
    HEIGHT,
    PALLETS
}
