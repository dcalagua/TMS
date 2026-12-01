package com.ebim.tms.intelligence.application.smartimport;

/**
 * The built-in, deterministic mapping proposals - what the importer uses when AI is off, out of
 * budget or not permitted, and what fills the fields the model left unmapped.
 *
 * <p>Drivin's export column names are not public. {@link #DRIVIN} is a dictionary of the Spanish
 * headers routing tools of that family commonly use ("Código cliente", "Comuna", "Ventana inicio",
 * "Patente"...), matched with high confidence; {@link #AUTO} is the same dictionary matched with
 * medium confidence, plus TMS's own template headers. Neither is a promise about any vendor's file:
 * the person confirms every line.
 */
public enum ImportPreset {
    AUTO("IMPORTACION"),
    DRIVIN("DRIVIN");

    private final String sourceSystem;

    ImportPreset(String sourceSystem) {
        this.sourceSystem = sourceSystem;
    }

    /** The {@code externalSystem} written beside an imported location's external reference. */
    public String sourceSystem() {
        return sourceSystem;
    }
}
