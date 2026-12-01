package com.ebim.tms.shared.security;

import java.util.List;

/**
 * The origins a tracking widget key allows to call its lookup cross-origin (V86, ADR-029 addendum 2). Read by
 * {@code PublicTrackingSecurityConfig}'s CORS configuration; implemented by {@code orders}, which owns the
 * widget, so the security chain names no business module.
 */
public interface WidgetCorsOrigins {

    /** The canonical origins of an enabled widget with this key; empty for an unknown or disabled one. */
    List<String> allowedOrigins(String widgetKey);
}
