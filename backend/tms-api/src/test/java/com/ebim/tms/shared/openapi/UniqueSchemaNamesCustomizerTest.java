package com.ebim.tms.shared.openapi;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class UniqueSchemaNamesCustomizerTest {

    @Test
    @DisplayName("a top-level class keeps the name it always had")
    void topLevelClass() {
        Map<String, String> renames = UniqueSchemaNamesCustomizer.renames(Set.of(
                "com.ebim.tms.fleet.application.CarrierView",
                "org.springframework.http.ProblemDetail"));

        assertThat(renames)
                .containsEntry("com.ebim.tms.fleet.application.CarrierView", "CarrierView")
                .containsEntry("org.springframework.http.ProblemDetail", "ProblemDetail");
    }

    @Test
    @DisplayName("a nested record carries its enclosing class: two OrderViews no longer clash")
    void nestedRecords() {
        Map<String, String> renames = UniqueSchemaNamesCustomizer.renames(Set.of(
                "com.ebim.tms.orders.application.OrderView",
                "com.ebim.tms.planning.application.CodViews.OrderView",
                "com.ebim.tms.integration.application.OrderBatchResult.Item",
                "com.ebim.tms.orders.application.BulkReleaseResult.Item"));

        assertThat(renames)
                .containsEntry("com.ebim.tms.orders.application.OrderView", "OrderView")
                .containsEntry("com.ebim.tms.planning.application.CodViews.OrderView", "CodViewsOrderView")
                .containsEntry("com.ebim.tms.integration.application.OrderBatchResult.Item", "OrderBatchResultItem")
                .containsEntry("com.ebim.tms.orders.application.BulkReleaseResult.Item", "BulkReleaseResultItem");
    }

    @Test
    @DisplayName("two classes of the same name in different modules are qualified with their module")
    void sameNameInTwoModules() {
        Map<String, String> renames = UniqueSchemaNamesCustomizer.renames(Set.of(
                "com.ebim.tms.settlement.application.LineView",
                "com.ebim.tms.costing.application.LineView"));

        assertThat(renames)
                .containsEntry("com.ebim.tms.settlement.application.LineView", "SettlementLineView")
                .containsEntry("com.ebim.tms.costing.application.LineView", "CostingLineView");
    }

    @Test
    @DisplayName("a generic is named as swagger names it unqualified")
    void generics() {
        assertThat(UniqueSchemaNamesCustomizer.simple(
                "com.ebim.tms.shared.api.PageResponseCom.ebim.tms.fleet.application.CarrierView"))
                .isEqualTo("PageResponseCarrierView");
        assertThat(UniqueSchemaNamesCustomizer.simple(
                "com.ebim.tms.shared.api.PageResponseCom.ebim.tms.planning.application.review.ExecutionReviewViews"
                        + ".FindingRow"))
                .isEqualTo("PageResponseExecutionReviewViewsFindingRow");
        assertThat(UniqueSchemaNamesCustomizer.simple("com.ebim.tms.x.MapJava.lang.String")).isEqualTo("MapString");
    }

    @Test
    @DisplayName("every $ref follows its schema to the new name")
    @SuppressWarnings("rawtypes")
    void referencesAreRewritten() {
        Schema order = new ObjectSchema().addProperty("cod",
                new Schema<>().$ref("#/components/schemas/com.ebim.tms.planning.application.CodViews.OrderView"));
        OpenAPI openApi = new OpenAPI().components(new Components()
                .addSchemas("com.ebim.tms.orders.application.OrderView", order)
                .addSchemas("com.ebim.tms.planning.application.CodViews.OrderView", new ObjectSchema()));

        new UniqueSchemaNamesCustomizer().customise(openApi);

        assertThat(openApi.getComponents().getSchemas()).containsOnlyKeys("CodViewsOrderView", "OrderView");
        Schema cod = (Schema) openApi.getComponents().getSchemas().get("OrderView").getProperties().get("cod");
        assertThat(cod.get$ref()).isEqualTo("#/components/schemas/CodViewsOrderView");
    }
}
