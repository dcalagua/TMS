package com.ebim.tms.intelligence.api;

import com.ebim.tms.intelligence.application.documents.DocumentContext;
import com.ebim.tms.intelligence.application.documents.DocumentExtractionView;
import com.ebim.tms.intelligence.application.documents.DocumentFile;
import com.ebim.tms.intelligence.application.documents.DocumentReader;
import com.ebim.tms.intelligence.application.documents.ReadableDocumentType;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.PayloadTooLargeException;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * IA-2 (ADR-035 addendum): read a document photo or PDF into fields a person confirms. Writes
 * nothing; the form it pre-fills saves through its own endpoint.
 */
@RestController
@RequestMapping("${tms.api.base-path}/intelligence/documents")
@Tag(name = "Intelligence", description = "AI-assisted briefings and explanations (deterministic rules + model narration)")
public class DocumentIntelligenceController {

    private final DocumentReader reader;

    public DocumentIntelligenceController(DocumentReader reader) {
        this.reader = reader;
    }

    /**
     * {@code intelligence.copilot:read} here, plus the document type's own permission in the service
     * ({@code settlement.invoice:manage}, {@code orders.order:read}, {@code planning.document_delivery:read}).
     * 200 with {@code aiStatus} explaining an empty answer when AI is off; 429 when the daily budget is
     * spent; 400 for an unsupported file, 413 above 10 MB; 404 for a context id of another company.
     */
    @PostMapping(value = "/extract", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('intelligence.copilot:read')")
    @Operation(summary = "Read a logistics document (photo or PDF) into fields for a person to confirm; saves nothing")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public DocumentExtractionView extract(CompanyScope scope,
            @RequestPart("file") MultipartFile file,
            @RequestParam("documentType") String documentType,
            @RequestParam(required = false) UUID tripId,
            @RequestParam(required = false) UUID orderId,
            @RequestParam(required = false) UUID documentDeliveryId,
            @RequestParam(required = false) UUID carrierId) {
        ReadableDocumentType type;
        try {
            type = ReadableDocumentType.valueOf(documentType.trim());
        } catch (IllegalArgumentException unknown) {
            throw new InvalidRequestException("documentType must be INVOICE, REMISSION_GUIDE or SIGNED_CARGO.");
        }
        // Refused on the declared part size before the bytes are pulled onto the heap (review NS-04).
        if (file.getSize() > DocumentFile.MAX_BYTES) {
            throw new PayloadTooLargeException("The document exceeds 10 MB.");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
        return reader.read(scope, type, bytes, file.getOriginalFilename(),
                new DocumentContext(tripId, orderId, documentDeliveryId, carrierId));
    }
}
