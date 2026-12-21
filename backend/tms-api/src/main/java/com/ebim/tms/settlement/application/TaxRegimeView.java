package com.ebim.tms.settlement.application;

import com.ebim.tms.settlement.application.port.FiscalDocumentValidationPort;
import com.ebim.tms.settlement.domain.tax.DocumentKind;
import com.ebim.tms.settlement.domain.tax.TaxCalculator;
import com.ebim.tms.settlement.domain.tax.TaxRegime;
import com.ebim.tms.settlement.domain.tax.TaxRegimeCode;
import com.ebim.tms.settlement.domain.tax.TaxRules;
import com.ebim.tms.settlement.domain.tax.WithholdingBase;
import com.ebim.tms.settlement.domain.tax.WithholdingKind;
import com.ebim.tms.settlement.domain.tax.WithholdingRule;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.settings.FiscalSettings;
import com.ebim.tms.shared.tax.TaxIdRule;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A company's tax regime, resolved (V66, ADR-027): everything an invoice form needs to label, validate
 * and preview a carrier document with the same rules the server applies - so the frontend carries no
 * rate, code, label or format of its own. Plus what the company stored, for the settings screen.
 *
 * @param electronicValidation what the tax authority says of a document: always
 *                             {@code EXTERNAL_DEPENDENCY} (TMS receives documents; it does not consult
 *                             SUNAT or the SRI, and never presents a document as "valid")
 */
@DeclaredNullability
public record TaxRegimeView(
        TaxRegimeCode regime,
        String country,
        String defaultCountry,
        @Nullable String fiscalCurrency,
        String vatLabel,
        @Nullable BigDecimal vatRate,
        @Nullable BigDecimal freightVatRate,
        List<BigDecimal> allowedVatRates,
        boolean breakdownRequired,
        BigDecimal breakdownTolerance,
        List<DocumentKindView> documentKinds,
        DocumentNumberView documentNumber,
        TaxIdView taxId,
        FiscalDocumentValidationPort.FiscalDocumentValidationStatus electronicValidation,
        List<WithholdingRuleView> withholdings,
        StoredView stored) {

    @DeclaredNullability
    public record DocumentKindView(DocumentKind kind, @Nullable String code, String label) {
    }

    /** @param pattern a regular expression valid in Java and JavaScript; null = free text */
    @DeclaredNullability
    public record DocumentNumberView(@Nullable String pattern, @Nullable String placeholder, String hint) {
    }

    @DeclaredNullability
    public record TaxIdView(String label, TaxIdRule rule, @Nullable Integer length, @Nullable String pattern,
            String hint) {
    }

    /**
     * One withholding of the regime with its resolved numbers, and the rules of its kind.
     *
     * @param requiresNoOther kinds whose presence on the document excludes this one
     */
    @DeclaredNullability
    public record WithholdingRuleView(WithholdingKind kind, String label, boolean enabled, @Nullable String code,
            @Nullable BigDecimal rate, WithholdingBase base, @Nullable BigDecimal thresholdAmount,
            boolean strictlyAboveThreshold, int scale, boolean overridable, List<WithholdingKind> requiresNoOther) {

        static WithholdingRuleView of(WithholdingRule rule) {
            WithholdingKind kind = rule.kind();
            return new WithholdingRuleView(kind, kind.label(), rule.enabled(), rule.code(), rule.rate(),
                    kind.base(), rule.thresholdAmount(), kind.strictlyAboveThreshold(), kind.scale(),
                    kind.overridable(), kind.excludedBy().stream().sorted(Comparator.comparing(Enum::name)).toList());
        }
    }

    /** What the company stored; a null is "inherits the default". */
    @DeclaredNullability
    public record StoredView(@Nullable String fiscalCountry, @Nullable BigDecimal vatRate,
            @Nullable BigDecimal freightVatRate, List<StoredWithholdingView> withholdings) {
    }

    /** One withholding the company changed: {@code FiscalSettings.WithholdingSetting}, with its kind typed. */
    @DeclaredNullability
    public record StoredWithholdingView(WithholdingKind kind, @Nullable Boolean enabled, @Nullable String code,
            @Nullable BigDecimal rate, @Nullable BigDecimal thresholdAmount) {

        static StoredWithholdingView of(FiscalSettings.WithholdingSetting setting) {
            return new StoredWithholdingView(WithholdingKind.valueOf(setting.kind()), setting.enabled(),
                    setting.code(), setting.rate(), setting.thresholdAmount());
        }
    }

    public static TaxRegimeView of(TaxRules rules, FiscalSettings stored) {
        TaxRegime regime = rules.regime();
        List<DocumentKindView> kinds = Arrays.stream(DocumentKind.values())
                .map(kind -> new DocumentKindView(kind, regime.documentCode(kind).orElse(null), kind.label()))
                .toList();
        Integer length = regime.taxIdLength();
        String taxIdPattern = length == null ? null : "^[0-9]{" + length + "}$";
        return new TaxRegimeView(regime.code(), rules.country(), stored.defaultCountry(),
                regime.fiscalCurrency().orElse(null), regime.vatLabel(), rules.vatRate(), rules.freightVatRate(),
                rules.allowedVatRates().stream().sorted().toList(),
                regime.fiscalCurrency().isPresent(), TaxCalculator.BREAKDOWN_TOLERANCE, kinds,
                new DocumentNumberView(regime.documentNumberPattern(), regime.documentNumberPlaceholder(),
                        regime.documentNumberHint()),
                new TaxIdView(regime.taxIdLabel(), regime.taxIdRule(), length, taxIdPattern,
                        regime.taxIdHint()),
                FiscalDocumentValidationPort.FiscalDocumentValidationStatus.EXTERNAL_DEPENDENCY,
                rules.withholdings().stream().map(WithholdingRuleView::of).toList(),
                new StoredView(stored.fiscalCountry(), stored.vatRate(), stored.freightVatRate(),
                        stored.withholdings().stream().map(StoredWithholdingView::of).toList()));
    }
}
