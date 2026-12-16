/**
 * The AI module has no HTTP API of its own, and that is deliberate (ADR-030).
 *
 * <p>Its inbound side is {@link com.ebim.tms.shared.reference.StopSequenceAdvisorPort}, implemented
 * in {@code application} and reached by masterdata's «Optimizar paradas» endpoint, which owns the
 * route being edited. This package exists so the module keeps the four-layer skeleton (J-01): a
 * controller, if one is ever justified, goes here and talks to {@code application} only.
 */
package com.ebim.tms.ai.api;
