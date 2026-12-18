package com.ebim.tms.notification.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.notification.application.port.CustomerMessagingPort.OutboundMessage;
import com.ebim.tms.notification.domain.CustomerMessageTemplates;
import com.ebim.tms.notification.domain.MessageChannel;
import com.ebim.tms.notification.domain.WhatsAppTemplatePack;
import com.ebim.tms.shared.notification.CustomerNoticeType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * The WhatsApp template pack (V86, ADR-032 addendum): the definitions the deployment team submits to Meta
 * ({@code docs/integrations/whatsapp-templates/}) and what the {@code WHATSAPP_CLOUD} adapter sends must be
 * the same templates - same names, same number of body variables in the same order, the tracking button
 * where the code says there is one. A template approved by Meta with one variable more than TMS sends is a
 * message Meta refuses at 3 a.m.
 */
class WhatsAppTemplatePackTest {

    private static final Path PACK = Path.of("..", "..", "docs", "integrations", "whatsapp-templates");
    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final Pattern VARIABLE = Pattern.compile("\\{\\{(\\d+)}}");

    @Test
    @DisplayName("every event has a pack template, and every template file is one of them")
    void oneTemplatePerEvent() throws IOException {
        for (CustomerNoticeType type : CustomerNoticeType.values()) {
            assertThat(WhatsAppTemplatePack.forEvent(type)).as("template for %s", type).isNotNull();
        }
        List<String> files;
        try (Stream<Path> listing = Files.list(PACK)) {
            files = listing.map(path -> path.getFileName().toString()).filter(name -> name.endsWith(".json"))
                    .map(name -> name.substring(0, name.length() - ".json".length())).sorted().toList();
        }
        assertThat(files).containsExactlyInAnyOrderElementsOf(
                WhatsAppTemplatePack.all().stream().map(WhatsAppTemplatePack.Template::name).toList());
    }

    @Test
    @DisplayName("each file matches the code: name, UTILITY, es, {{1}}..{{n}} for the code's n parameters, the button")
    void filesMatchTheCode() throws IOException {
        for (WhatsAppTemplatePack.Template template : WhatsAppTemplatePack.all()) {
            JsonNode definition = JSON.readTree(Files.readString(PACK.resolve(template.name() + ".json")));
            assertThat(definition.path("name").asString()).isEqualTo(template.name());
            assertThat(template.name()).matches("^[a-z0-9_]{1,100}$");
            assertThat(definition.path("category").asString()).isEqualTo("UTILITY");
            assertThat(definition.path("language").asString()).isEqualTo("es");

            JsonNode body = component(definition, "BODY");
            assertThat(body).as("%s has a body", template.name()).isNotNull();
            String text = body.path("text").asString();
            assertThat(variablesIn(text)).as("%s body variables", template.name())
                    .containsExactlyElementsOf(sequence(template.bodyParameters().size()));
            assertThat(body.path("example").path("body_text").path(0).size())
                    .as("%s example values", template.name()).isEqualTo(template.bodyParameters().size());
            // Meta refuses a body that starts or ends with a variable.
            assertThat(text).doesNotStartWith("{{").doesNotEndWith("}}");
            assertThat(template.bodyParameters()).allSatisfy(name ->
                    assertThat(CustomerMessageTemplates.PLACEHOLDERS).containsKey(name));
            assertThat(template.bodyParameters()).doesNotContain(CustomerMessageTemplates.LINK);

            JsonNode buttons = component(definition, "BUTTONS");
            if (template.trackingButton()) {
                assertThat(buttons).as("%s has the tracking button", template.name()).isNotNull();
                JsonNode button = buttons.path("buttons").path(0);
                assertThat(button.path("type").asString()).isEqualTo("URL");
                assertThat(button.path("url").asString()).isEqualTo("__PUBLIC_BASE_URL__/t/{{1}}");
                assertThat(buttons.path("buttons").size()).isEqualTo(1);
            } else {
                assertThat(buttons).as("%s has no button", template.name()).isNull();
            }
        }
    }

    @Test
    @DisplayName("the adapter sends a pack template with its parameters in order and the token as the URL button")
    void adapterSendsThePackShape() {
        WhatsAppTemplatePack.Template dispatched = WhatsAppTemplatePack.forEvent(CustomerNoticeType.TRIP_DISPATCHED);
        assertThat(dispatched.name()).isEqualTo("tms_pedido_despachado");
        assertThat(dispatched.bodyParameters()).containsExactly("cliente", "pedido", "empresa", "eta");

        OutboundMessage message = new OutboundMessage(MessageChannel.WHATSAPP, "+51987654321", "irrelevant",
                dispatched.name(), List.of("María", "TO-000123", "Distribuidora Andina", "hoy entre las 14:00 y las 15:00"),
                "row-1", Map.of(), "TOKEN43");
        Map<String, Object> body = WhatsAppCloudMessagingAdapter.body(message, "es_PE");
        JsonNode json = JSON.valueToTree(body);

        assertThat(json.path("type").asString()).isEqualTo("template");
        assertThat(json.path("to").asString()).isEqualTo("51987654321");
        JsonNode template = json.path("template");
        assertThat(template.path("name").asString()).isEqualTo("tms_pedido_despachado");
        assertThat(template.path("language").path("code").asString()).isEqualTo("es_PE");
        JsonNode bodyComponent = template.path("components").path(0);
        assertThat(bodyComponent.path("type").asString()).isEqualTo("body");
        List<String> values = new ArrayList<>();
        bodyComponent.path("parameters").forEach(parameter -> values.add(parameter.path("text").asString()));
        assertThat(values).containsExactly("María", "TO-000123", "Distribuidora Andina",
                "hoy entre las 14:00 y las 15:00");
        JsonNode button = template.path("components").path(1);
        assertThat(button.path("type").asString()).isEqualTo("button");
        assertThat(button.path("sub_type").asString()).isEqualTo("url");
        assertThat(button.path("index").asString()).isEqualTo("0");
        assertThat(button.path("parameters").path(0).path("text").asString()).isEqualTo("TOKEN43");
    }

    @Test
    @DisplayName("the template without a button sends no button component")
    void noButtonWhereThereIsNone() {
        WhatsAppTemplatePack.Template arrived = WhatsAppTemplatePack.forEvent(CustomerNoticeType.DRIVER_ARRIVED);
        OutboundMessage message = new OutboundMessage(MessageChannel.WHATSAPP, "+51987654321", "irrelevant",
                arrived.name(), List.of("María", "Transportes Rápidos", "Tienda Miraflores", "TO-1"), "row-2");
        JsonNode json = JSON.valueToTree(WhatsAppCloudMessagingAdapter.body(message, "es"));
        assertThat(json.path("template").path("components").size()).isEqualTo(1);
        assertThat(WhatsAppTemplatePack.byName("tms_conductor_llego")).contains(arrived);
        assertThat(WhatsAppTemplatePack.byName("my_own_template")).isEmpty();
    }

    private static JsonNode component(JsonNode definition, String type) {
        for (JsonNode component : definition.path("components")) {
            if (type.equals(component.path("type").asString())) {
                return component;
            }
        }
        return null;
    }

    private static List<String> variablesIn(String text) {
        List<String> found = new ArrayList<>();
        Matcher matcher = VARIABLE.matcher(text);
        while (matcher.find()) {
            found.add(matcher.group(1));
        }
        return found;
    }

    private static List<String> sequence(int n) {
        List<String> numbers = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            numbers.add(String.valueOf(i));
        }
        return numbers;
    }
}
