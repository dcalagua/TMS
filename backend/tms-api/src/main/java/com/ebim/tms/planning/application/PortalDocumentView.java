package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.DocumentDeliveryReason;
import com.ebim.tms.planning.domain.DocumentDeliveryStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.LogisticsDocumentPort;
import com.ebim.tms.shared.reference.LogisticsDocumentType;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A document on a trip as the carrier sees it (ADR-018). No amount: what an invoice is worth is
 * none of the carrier's business. {@code editable} is false once the office has the copy back.
 * {@code fiscal} (ADR-028) is the authority's identity of the document - an Ecuadorian guide's clave
 * de acceso, for a roadside check - or null when the ERP sent none.
 */
@DeclaredNullability
public record PortalDocumentView(
        UUID id,
        UUID documentId,
        LogisticsDocumentType documentType,
        String documentNumber,
        List<String> orderNumbers,
        @Nullable String customerName,
        DocumentDeliveryStatus status,
        @Nullable DocumentDeliveryReason reasonCode,
        @Nullable String remark,
        @Nullable OffsetDateTime reportedAt,
        @Nullable OffsetDateTime recordedAt,
        @Nullable OffsetDateTime returnedAt,
        boolean editable,
        List<DocumentEvidenceRefView> evidence,
        LogisticsDocumentPort.@Nullable FiscalIdentity fiscal) {
}
