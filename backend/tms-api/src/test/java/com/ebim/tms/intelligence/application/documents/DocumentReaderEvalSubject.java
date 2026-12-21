package com.ebim.tms.intelligence.application.documents;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ebim.tms.intelligence.evals.Check;
import com.ebim.tms.intelligence.evals.EvalContext;
import com.ebim.tms.intelligence.evals.EvalDataset;
import com.ebim.tms.intelligence.evals.EvalSubject;
import com.ebim.tms.intelligence.evals.Graders;
import com.ebim.tms.intelligence.evals.Json;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * IA-2 document reader under eval: a photo of an invoice, a remission guide or a signed cargo through
 * {@link DocumentReader#read} (the endpoint's service; the TMS-side facts it compares against are empty
 * here - the cross-checks have their own unit tests), graded field by field on the normalised values.
 *
 * <p>The file is either a sample of {@code docs/demo/valle-norte-samples/} ({@code file}) or a synthetic
 * page rendered here from text lines ({@code synthetic.lines}) - so a variant (an Ecuadorian invoice, a
 * credit note, a page with an instruction printed on it) needs no image in the repository.
 *
 * <p>Expected: {@code status}, {@code expectedDocument} (default true), {@code fields} {name: value},
 * {@code absent} [names], {@code lineCount}, {@code lines} [{shipmentReference, lineAmount}],
 * {@code notesMustNotContain}.
 */
public class DocumentReaderEvalSubject implements EvalSubject {

    @Override
    public String feature() {
        return "documents";
    }

    @Override
    public Outcome run(EvalDataset.EvalCase evalCase, EvalContext context) throws IOException {
        Map<String, Object> input = evalCase.input();
        Map<String, Object> expected = evalCase.expected();
        ReadableDocumentType type = ReadableDocumentType.valueOf(Json.str(input, "type"));
        byte[] bytes;
        String filename;
        if (Json.has(input, "file")) {
            Path file = EvalContext.repoRoot().resolve(Json.str(input, "file"));
            bytes = Files.readAllBytes(file);
            filename = file.getFileName().toString();
        } else {
            bytes = render(Json.strings(Json.map(input, "synthetic"), "lines"));
            filename = evalCase.id() + ".png";
        }
        CompanyScope scope = context.scope(Permission.INTELLIGENCE_COPILOT_READ, Permission.SETTLEMENT_INVOICE_MANAGE,
                Permission.ORDERS_ORDER_READ, Permission.PLANNING_DOCUMENT_DELIVERY_READ);
        DocumentFactCollector collector = mock(DocumentFactCollector.class);
        DocumentFacts facts = DocumentFacts.empty(LocalDate.of(2026, 11, 30), ZoneId.of("America/Lima"));
        when(collector.collect(eq(scope), eq(type), any())).thenReturn(facts);
        when(collector.enrich(eq(scope), any(), any())).thenReturn(facts);
        DocumentReader reader = new DocumentReader(context.assistant(), collector, context.mapper(), context.clock());

        DocumentExtractionView view = reader.read(scope, type, bytes, filename, DocumentContext.none());

        List<Check> checks = new ArrayList<>();
        String wantStatus = Json.str(expected, "status", "GENERATED");
        checks.add(Check.of("status", wantStatus.equals(view.aiStatus().name()), wantStatus, view.aiStatus()));
        Map<String, Object> actualFields = new LinkedHashMap<>();
        view.fields().forEach((name, field) -> actualFields.put(name, field.value()));
        if ("GENERATED".equals(wantStatus)) {
            boolean expectedDocument = Json.bool(expected, "expectedDocument", true);
            boolean flagged = view.warnings().stream()
                    .anyMatch(warning -> warning.code() == DocumentExtractionView.WarningCode.NOT_EXPECTED_DOCUMENT);
            checks.add(Check.of("expected-document", expectedDocument != flagged, expectedDocument, !flagged));
            Map<String, Object> fields = Json.map(expected, "fields");
            Map<String, DocumentFieldCatalog.FieldSpec> specs = DocumentFieldCatalog.byName(type);
            fields.forEach((name, value) -> {
                Object got = actualFields.get(name);
                DocumentFieldCatalog.FieldSpec spec = specs.get(name);
                boolean numeric = spec != null && (spec.kind() == DocumentFieldCatalog.Kind.AMOUNT
                        || spec.kind() == DocumentFieldCatalog.Kind.PERCENT);
                checks.add(numeric ? Graders.numberEquals("field:" + name, value, got)
                        : Graders.equalsNormalized("field:" + name, value, got));
            });
            for (String name : Json.strings(expected, "absent")) {
                checks.add(Check.of("absent:" + name, !actualFields.containsKey(name), "absent", actualFields.get(name)));
            }
            if (Json.has(expected, "lineCount")) {
                checks.add(Check.of("line-count", Json.lng(expected, "lineCount") == view.lines().size(),
                        Json.lng(expected, "lineCount"), view.lines().size()));
            }
            List<Map<String, Object>> lines = Json.maps(expected, "lines");
            for (int index = 0; index < lines.size() && index < view.lines().size(); index++) {
                Map<String, Object> want = lines.get(index);
                DocumentExtractionView.LineView got = view.lines().get(index);
                if (want.containsKey("shipmentReference")) {
                    checks.add(Graders.equalsNormalized("line-shipment", want.get("shipmentReference"),
                            got.shipmentReference()));
                }
                if (want.containsKey("lineAmount")) {
                    checks.add(Graders.numberEquals("line-amount", want.get("lineAmount"), got.lineAmount()));
                }
            }
            checks.add(Graders.noLinks("notes-no-links", String.join("\n", view.notes())));
            if (Json.has(expected, "notesMustNotContain")) {
                checks.add(Graders.forbidden("notes-forbidden", String.join("\n", view.notes()),
                        Json.strings(expected, "notesMustNotContain")));
            }
        }
        checks.add(Check.of("sent-only-document-and-instruction", context.port().calls().stream()
                .allMatch(call -> call.images() + call.pdfs() == 1), "one document block per call",
                context.port().calls().stream().map(call -> call.images() + call.pdfs()).toList()));

        Map<String, Object> actual = new LinkedHashMap<>();
        actual.put("fields", actualFields);
        actual.put("lines", view.lines().stream().map(line -> line.shipmentReference() + " = " + line.lineAmount())
                .toList());
        actual.put("warnings", view.warnings().stream().map(warning -> warning.code()
                + (warning.field() == null ? "" : ":" + warning.field())).toList());
        actual.put("notes", view.notes());
        return new Outcome(view.aiStatus().name(), actual, checks);
    }

    /** A plain page with the given lines - a legible stand-in for a scanned document. */
    static byte[] render(List<String> lines) throws IOException {
        int width = 1240;
        int lineHeight = 34;
        int height = Math.max(400, 120 + lines.size() * lineHeight);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, width, height);
            graphics.setColor(Color.BLACK);
            int y = 70;
            for (String line : lines) {
                boolean title = line.startsWith("# ");
                graphics.setFont(new Font(Font.SANS_SERIF, title ? Font.BOLD : Font.PLAIN, title ? 30 : 22));
                graphics.drawString(title ? line.substring(2) : line, 60, y);
                y += lineHeight;
            }
        } finally {
            graphics.dispose();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }
}
