package com.ebim.tms.intelligence.application.addresses;

import com.ebim.tms.intelligence.application.AiNarrationStatus;

/**
 * IA-5's answer: the address split into the parts a geocoder and the location form understand.
 * Every part is {@code null} unless {@code aiStatus} is {@code GENERATED}. Nothing is saved: the
 * person decides whether to use it.
 *
 * @param original the address as it was typed, one line
 * @param street street, avenue or road with its type spelled out ("Avenida Javier Prado Este")
 * @param reference what is not an address - landmarks, "frente al Jockey" - kept for the driver
 * @param normalizedLine built in Java from the parts (never the model's own line), the query a
 *     geocoder gets
 * @param confidence the model's certainty, 0..1
 */
public record AddressNormalizationView(
        AiNarrationStatus aiStatus,
        String aiModel,
        boolean aiCached,
        String original,
        String street,
        String number,
        String district,
        String city,
        String region,
        String country,
        String reference,
        String normalizedLine,
        Double confidence) {

    public boolean generated() {
        return aiStatus == AiNarrationStatus.GENERATED;
    }

    static AddressNormalizationView without(AiNarrationStatus status, String original) {
        return new AddressNormalizationView(status, null, false, original, null, null, null, null, null, null, null,
                null, null);
    }
}
