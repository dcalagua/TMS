package com.ebim.tms.intelligence.application.smartimport;

/**
 * The shape of a target field's value. Decides which {@link ImportTransform}s a field accepts and
 * how {@link CellValues} normalises the cell before the master's own validation sees it.
 */
public enum FieldKind {
    /** Free text: a name, an address, a note. */
    TEXT,
    /** An identifier: letters, digits, hyphen, underscore. */
    CODE,
    /** A whole number. */
    INTEGER,
    /** A decimal number, comma or dot separated in the file, dot in TMS. */
    DECIMAL,
    /** A time of day, HH:mm. */
    TIME,
    /** A calendar date, yyyy-MM-dd. */
    DATE,
    LATITUDE,
    LONGITUDE,
    PHONE,
    EMAIL,
    /** One value of a closed list ({@link TargetField#allowedValues()}). */
    ENUM,
    /** One or more values of a closed list, comma or semicolon separated. */
    ENUM_LIST
}
