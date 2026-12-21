package com.ebim.tms.intelligence.application.intake;

import com.ebim.tms.intelligence.domain.AiConfidence;
import com.ebim.tms.orders.domain.OrderPriority;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * One order the text seems to ask for, in the shape of the order create request
 * ({@code OrderRequest}) plus what a person needs to check it: how each master was resolved, the
 * model's confidence per field family, and the deterministic issues found.
 *
 * <p>A draft is a proposal. Nothing is created until the person presses «Crear N pedidos», which
 * sends each draft through the ordinary {@code POST /api/v1/orders} - every business rule, audit
 * and tenancy check of a hand-made order applies.
 *
 * @param confidence field family ({@code origin}, {@code destination}, {@code customer},
 *     {@code serviceDate}, {@code window}, {@code lines}) to {@code HIGH | MEDIUM | LOW}
 * @param issues deterministic findings; any {@link Issue.Severity#ERROR} keeps the draft from
 *     being {@link #ready}
 * @param ready origin and destination resolved and no ERROR issue: creatable as it stands
 * @param sourceExcerpt the fragment of the text this order was read from, so the person can compare
 */
@DeclaredNullability
public record OrderDraftView(
        int index,
        MasterMatch origin,
        MasterMatch destination,
        @Nullable String customerName,
        @Nullable String customerReference,
        @Nullable LocalDate serviceDate,
        OrderPriority priority,
        @Nullable LocalTime windowStart,
        @Nullable LocalTime windowEnd,
        @Nullable BigDecimal declaredWeightKg,
        @Nullable BigDecimal declaredPallets,
        List<Line> lines,
        Map<String, AiConfidence> confidence,
        List<Issue> issues,
        @Nullable String sourceExcerpt,
        boolean ready) {

    /**
     * One line. {@code materialCode} is what the order will carry: the master's code when the
     * material resolved, else the code the text gave (a material outside the profile master is
     * still a valid order line - TMS does not own the material catalogue).
     */
    @DeclaredNullability
    public record Line(
            int lineNumber,
            MasterMatch material,
            @Nullable String materialCode,
            @Nullable String materialDescription,
            @Nullable BigDecimal quantity,
            @Nullable String uom,
            AiConfidence confidence) {
    }

    /**
     * A deterministic finding about one field. The code is stable and the screen words it in
     * Spanish; {@code detail} carries the offending value when there is one.
     *
     * @param field {@code origin}, {@code destination}, {@code serviceDate}, {@code window},
     *     {@code declaredWeightKg}, {@code declaredPallets}, {@code lines}, or {@code lines[n].quantity},
     *     {@code lines[n].uom}, {@code lines[n].materialCode}, {@code lines[n].material}
     */
    @DeclaredNullability
    public record Issue(String field, Severity severity, String code, @Nullable String detail) {

        public enum Severity {
            ERROR,
            WARNING
        }
    }
}
