package com.ebim.tms.intelligence.application.smartimport;

/** How much a mapping or row issue weighs: only {@code ERROR} stops the import. */
public enum IssueSeverity {
    ERROR,
    WARNING,
    INFO
}
