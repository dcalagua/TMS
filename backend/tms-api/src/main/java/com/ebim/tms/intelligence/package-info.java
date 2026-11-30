/**
 * AI assistance (ADR-035): the reusable core every AI feature calls, and the first features on it.
 *
 * <p>The rules, which every feature added here keeps:
 * <ul>
 *   <li>deterministic rules decide what is a finding; the model only narrates or explains them;</li>
 *   <li>the model receives no tools and changes nothing - a person confirms any action;</li>
 *   <li>off by default: the installation ({@code tms.ai.enabled}) AND the company
 *       ({@code company_settings.ai_enabled}) must both say yes, and the Noop adapter is always
 *       registered so the path without AI is the ordinary path;</li>
 *   <li>every call is metered in {@code tms.ai_usage} against a daily per-company token budget;</li>
 *   <li>prompts and responses are never logged; facts are minimised before they leave (no driver
 *       names, phones or addresses unless a feature needs them);</li>
 *   <li>if the model fails, the deterministic findings are still returned.</li>
 * </ul>
 *
 * <p>Other modules are read through their application services and never through their
 * repositories; nothing outside {@code intelligence.infrastructure} may import {@code com.anthropic}.
 */
package com.ebim.tms.intelligence;
