package com.ebim.tms.intelligence.application.smartimport;

/** A previewed row's verdict. */
public enum RowStatus {
    /** It can be imported as it is. */
    VALID,
    /** It can be imported, but something is worth a look. */
    WARNING,
    /** It cannot be imported until it is corrected. */
    ERROR,
    /** Already in the master by its code, plate or document: importing it is a no-op. */
    DUPLICATE
}
