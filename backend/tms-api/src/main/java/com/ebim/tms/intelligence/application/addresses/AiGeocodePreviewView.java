package com.ebim.tms.intelligence.application.addresses;

import com.ebim.tms.masterdata.application.GeocodePreviewView;
import com.ebim.tms.masterdata.domain.GeocodeDecision;
import com.ebim.tms.shared.geocoding.GeocodeResult;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The geocoder's candidates for an address, with IA-5's normalisation beside them.
 *
 * @param locationId the location this preview is for (bulk retry), or {@code null}
 * @param preview the candidates to show - from the raw address or the normalised one, see
 *     {@code usedNormalized}. Nothing has been written; the person applies one.
 * @param usedNormalized true when the raw address was ambiguous or not found and the normalised line
 *     did better
 * @param rawStatus what the address as typed gave, so the screen can say "sin IA no se encontraba"
 * @param outcome {@link GeocodeDecision}'s verdict on {@code preview} - the same rule the bulk job uses
 */
@DeclaredNullability
public record AiGeocodePreviewView(
        @Nullable UUID locationId,
        AddressNormalizationView normalization,
        GeocodePreviewView preview,
        boolean usedNormalized,
        GeocodeResult.Status rawStatus,
        GeocodeDecision.Outcome rawOutcome,
        GeocodeDecision.Outcome outcome,
        GeocodeDecision.Reason reason) {
}
