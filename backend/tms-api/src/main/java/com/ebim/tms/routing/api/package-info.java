/**
 * The routing module has no HTTP API of its own, and that is deliberate.
 *
 * <p>Its inbound side is {@link com.ebim.tms.shared.reference.RoutingPort} and
 * {@link com.ebim.tms.shared.reference.RouteGeometryPort}, implemented in {@code application} and
 * reached by every module that needs a distance; the screens that show a distance ask the module
 * that owns the decision (planning, masterdata), never this one. This package exists so the module
 * keeps the four-layer skeleton (J-01): a controller, if one is ever justified, goes here and talks
 * to {@code application} only.
 */
package com.ebim.tms.routing.api;
