package com.ebim.tms.intelligence.application.intake;

import com.ebim.tms.orders.application.imports.OrderImportFormat;
import com.ebim.tms.orders.application.imports.OrderImportParser;
import com.ebim.tms.shared.api.InvalidRequestException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Turns an uploaded file into the text IA-4 reads: an .xlsx or .csv sheet becomes tab-separated
 * rows (read by the bulk import's own parser, so Apache POI stays where ModuleBoundaryTest keeps
 * it), anything else (.txt, .eml) is read as UTF-8 text. The file is not stored.
 */
@Component
public class IntakeFileReader {

    /** A paste, not an import: a few hundred rows at most. */
    public static final int MAX_BYTES = 2 * 1024 * 1024;

    private final OrderImportParser parser;

    public IntakeFileReader(OrderImportParser parser) {
        this.parser = parser;
    }

    public OrderIntakeRequest toRequest(byte[] content, String fileName, OrderIntakeSource source) {
        if (content == null || content.length == 0) {
            throw new InvalidRequestException("A file is required.");
        }
        if (content.length > MAX_BYTES) {
            throw new InvalidRequestException("The file is larger than 2 MB. Use the order import for large files.");
        }
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        OrderImportFormat format = name.endsWith(".xlsx") || name.endsWith(".csv")
                ? OrderImportFormat.detect(content, fileName) : null;
        String text;
        OrderIntakeSource kind = source;
        if (format != null) {
            List<List<String>> grid = parser.grid(content, format);
            text = grid.stream()
                    .filter(row -> row.stream().anyMatch(cell -> cell != null && !cell.isBlank()))
                    .map(row -> row.stream().map(cell -> cell == null ? "" : cell.replace('\t', ' ').strip())
                            .collect(Collectors.joining("\t")))
                    .collect(Collectors.joining("\n"));
            kind = source == null ? OrderIntakeSource.SPREADSHEET : source;
        } else {
            text = new String(content, StandardCharsets.UTF_8);
            if (kind == null && name.endsWith(".eml")) {
                kind = OrderIntakeSource.EMAIL;
            }
        }
        if (text.isBlank()) {
            throw new InvalidRequestException("The file has no text to read.");
        }
        if (text.length() > OrderIntakeRequest.MAX_TEXT) {
            throw new InvalidRequestException("The file has more than " + OrderIntakeRequest.MAX_TEXT
                    + " characters of text. Split it, or use the order import for large files.");
        }
        return new OrderIntakeRequest(text, kind, fileName);
    }
}
