package com.ebim.tms.planning.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.List;

/** A tracked document with its history and evidence (ADR-018). */
@DeclaredNullability
public record DocumentDeliveryDetailView(DocumentDeliveryRowView delivery, List<DocumentDeliveryEventView> events,
        List<DocumentEvidenceView> evidence) {
}
