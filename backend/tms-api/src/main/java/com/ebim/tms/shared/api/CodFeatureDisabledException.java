package com.ebim.tms.shared.api;

import java.io.Serial;

/**
 * A cash-on-delivery action refused because the company has not switched it on (ADR-046): a collection on
 * a failed delivery, or anything about collection tasks. A {@link ConflictException}, answered with its own
 * problem code ({@code cod-feature-disabled}) so the app can say why instead of retrying.
 */
public class CodFeatureDisabledException extends ConflictException {

    @Serial
    private static final long serialVersionUID = 1L;

    public CodFeatureDisabledException(String message) {
        super(message);
    }
}
