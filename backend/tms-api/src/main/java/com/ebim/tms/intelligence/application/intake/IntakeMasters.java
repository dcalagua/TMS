package com.ebim.tms.intelligence.application.intake;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The company's masters as {@link MasterResolver} reads them: already bound to one company, so the
 * resolver never sees a company id and cannot compare one wrongly (the same guarantee the bulk
 * import's {@code MasterSnapshot} gives). Only active masters, and only locations holding the role
 * the order needs - what the order form and {@code OrderService} would accept.
 *
 * <p>{@link CompanyIntakeMasters} is the production implementation over the masterdata module's
 * application layer; the unit tests use an in-memory one.
 */
interface IntakeMasters {

    /** A master as the resolver needs it. {@code id} is null for a material (keyed by code). */
    record Entry(UUID id, String code, String name) {
    }

    /** Active origins with these codes, keyed by upper-case code. */
    Map<String, Entry> originsByCode(Collection<String> codes);

    /** Active destinations with these codes, keyed by upper-case code. */
    Map<String, Entry> destinationsByCode(Collection<String> codes);

    /** Active origins whose code, name or external reference contains {@code term}. */
    List<Entry> searchOrigins(String term, int limit);

    /** Active destinations whose code, name or external reference contains {@code term}. */
    List<Entry> searchDestinations(String term, int limit);

    /** Active origins, at most {@code limit} - for "the text named no origin". */
    List<Entry> origins(int limit);

    /** Material profiles with these codes, keyed by upper-case code. */
    Map<String, Entry> materialsByCode(Collection<String> codes);

    /** Material profiles whose code or description contains {@code term}. */
    List<Entry> searchMaterials(String term, int limit);
}
