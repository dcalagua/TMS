package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.port.OriginShipmentNumberingStorePort;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.OriginLookupPort;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.settings.CompanySettingsPort;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shipment numbering per origin (V94, ADR-042). An origin with a prefix numbers its shipments with
 * its own counter; one without keeps the company prefix and the installation-wide sequence.
 */
@Service
public class OriginShipmentNumberingService {

    private final OriginShipmentNumberingStorePort store;
    private final OriginLookupPort origins;
    private final CompanySettingsPort companySettings;
    private final AuditActorProvider auditActorProvider;

    public OriginShipmentNumberingService(OriginShipmentNumberingStorePort store, OriginLookupPort origins,
            CompanySettingsPort companySettings, AuditActorProvider auditActorProvider) {
        this.store = store;
        this.origins = origins;
        this.companySettings = companySettings;
        this.auditActorProvider = auditActorProvider;
    }

    /** One origin's numbering as the «Orígenes» form shows it. */
    @DeclaredNullability
    public record OriginShipmentNumberingView(UUID originId, String prefix, long lastValue, String nextNumber) {
    }

    /** The request: the prefix, e.g. {@code CAL-}. */
    public record OriginShipmentNumberingRequest(
            @jakarta.validation.constraints.NotBlank
            @jakarta.validation.constraints.Pattern(regexp = "^[A-Za-z][A-Za-z0-9]{0,5}-$",
                    message = "must be a letter, up to five letters or digits, and a hyphen, e.g. CAL-")
            String prefix) {
    }

    @Transactional(readOnly = true)
    public List<OriginShipmentNumberingView> list(CompanyScope scope) {
        return store.all(scope.companyId()).stream().map(OriginShipmentNumberingService::toView).toList();
    }

    @Transactional
    public OriginShipmentNumberingView set(CompanyScope scope, UUID originId, OriginShipmentNumberingRequest request) {
        origins.findActiveInCompany(originId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Origin not found or inactive."));
        String prefix = request.prefix().trim().toUpperCase(Locale.ROOT);
        // The company prefix draws its digits from the installation-wide sequence; sharing it with an
        // origin counter would let the two issue the same number.
        if (prefix.equals(companySettings.settingsOf(scope.companyId()).shipmentNumberPrefix())) {
            throw new InvalidRequestException("The prefix '" + prefix
                    + "' is the company's shipment prefix; give the origin its own (e.g. CAL-).");
        }
        try {
            store.upsertPrefix(scope.companyId(), originId, prefix, auditActorProvider.requireAppUserId());
        } catch (DataIntegrityViolationException taken) {
            throw new ConflictException("Another origin of this company already numbers its shipments with '"
                    + prefix + "'.");
        }
        return store.find(scope.companyId(), originId).map(OriginShipmentNumberingService::toView)
                .orElseThrow(() -> new IllegalStateException("numbering row vanished after upsert"));
    }

    /**
     * The shipment number for a new trip departing from {@code originId}: its own prefix and counter
     * when the origin has them, otherwise empty and the caller keeps the company numbering.
     */
    @Transactional
    public Optional<String> nextNumber(UUID companyId, UUID originId) {
        // One statement: the increment and the prefix it was issued with come back together.
        return store.next(companyId, originId).map(numbering -> format(numbering.prefix(), numbering.lastValue()));
    }

    static String format(String prefix, long value) {
        return prefix + String.format(Locale.ROOT, "%08d", value);
    }

    private static OriginShipmentNumberingView toView(OriginShipmentNumberingStorePort.Numbering numbering) {
        return new OriginShipmentNumberingView(numbering.originLocationId(), numbering.prefix(), numbering.lastValue(),
                format(numbering.prefix(), numbering.lastValue() + 1));
    }
}
