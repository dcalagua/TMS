package com.ebim.tms.integration.application.connector;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import org.jspecify.annotations.Nullable;

/**
 * What one poll of one pulled connector did (Odoo, SAP Business One; ADR-038). «Sincronizar ahora» shows it.
 *
 * @param writtenBack how many write-backs (Odoo notes, SAP B1 tracking links) this poll made
 * @param cursor      where the next poll starts; null when the poll failed before reading
 * @param error       why the poll did not run or stopped, safe to show; null when it ran
 */
@DeclaredNullability
public record ConnectorPollResult(int read, int created, int updated, int held, int skipped, int failed,
        int duplicates, int writtenBack, @Nullable String cursor, @Nullable String error) {

    static ConnectorPollResult failed(String error) {
        return new ConnectorPollResult(0, 0, 0, 0, 0, 0, 0, 0, null, error);
    }
}
