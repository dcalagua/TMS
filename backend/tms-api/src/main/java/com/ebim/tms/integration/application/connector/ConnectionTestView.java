package com.ebim.tms.integration.application.connector;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import org.jspecify.annotations.Nullable;

/**
 * What "Probar conexión" found. For Odoo: whether the login works and how many outgoing deliveries are in
 * the mapped states right now. For a webhook connector there is nothing for TMS to call - the shop calls
 * TMS - so the answer says whether a signed delivery has arrived yet.
 */
@DeclaredNullability
public record ConnectionTestView(boolean ok, String message, @Nullable Integer pendingDeliveries) {
}
