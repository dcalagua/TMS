package com.ebim.tms.notification.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.notification.application.CustomerNotificationDispatchService;
import com.ebim.tms.notification.application.port.CustomerMessagingPort;
import com.ebim.tms.notification.domain.MessageChannel;
import com.ebim.tms.orders.domain.TrackingToken;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.TestJwts;
import com.jayway.jsonpath.JsonPath;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Customer notifications end to end on a real PostgreSQL (V80, ADR-032, ADR-029 addendum): the office
 * switches notices on, the trip's lifecycle queues them in its own transaction, the worker composes and
 * "sends" them through a capturing provider, the customer opens the link from the message and rates the
 * delivery once. And the database holds the line: the token is never stored, RLS separates tenants, a
 * carrier session can queue but not read.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest(properties = {
    "tms.tracking-links.rate-limit.requests-per-minute=10000",
    "tms.tracking-links.rate-limit.misses-per-ten-minutes=10000",
    "tms.tracking-links.rate-limit.views-per-link-per-minute=10000",
    "tms.customer-notifications.public-base-url=https://tms.example.test"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(CustomerNotificationIntegrationTest.Overrides.class)
class CustomerNotificationIntegrationTest {

    private static final String PLANNING = "/api/v1/planning";
    private static final String TRIPS = PLANNING + "/trips";
    private static final String NOTICES = "/api/v1/customer-notifications";
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final Pattern LINK = Pattern.compile("https://tms\\.example\\.test/t/([A-Za-z0-9_-]{43})");

    private static final UUID ORG_A = UUID.fromString("80808080-0000-4000-8000-0000000000a1");
    private static final UUID ORG_B = UUID.fromString("80808080-0000-4000-8000-0000000000b1");
    private static final UUID COMPANY_A = UUID.fromString("80808080-0000-4000-8000-0000000000a2");
    private static final UUID COMPANY_B = UUID.fromString("80808080-0000-4000-8000-0000000000b2");
    private static final UUID ADMIN_A = UUID.fromString("80808080-0000-4000-8000-0000000000a3");
    private static final UUID ADMIN_B = UUID.fromString("80808080-0000-4000-8000-0000000000b3");
    private static final UUID VIEWER_A = UUID.fromString("80808080-0000-4000-8000-0000000000a4");

    private static final AtomicInteger SEQUENCE = new AtomicInteger();
    private static final AtomicInteger DATES = new AtomicInteger();

    /** What the provider was handed - the only place the tracking token exists. */
    static final List<CustomerMessagingPort.OutboundMessage> SENT = new CopyOnWriteArrayList<>();
    static final AtomicReference<CustomerMessagingPort.SendResult> NEXT_RESULT = new AtomicReference<>();

    private static String jdbcUrl;
    private static String originA;
    private static String destinationA;
    private static String destinationNoPhone;
    private static String carrierA;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerNotificationDispatchService dispatcher;

    @TestConfiguration(proxyBeanMethods = false)
    static class Overrides {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            return TestJwts.decoder();
        }

        /** A provider stub: records the message, answers what the test asked for (default: sent). */
        @Bean
        @Primary
        CustomerMessagingPort capturingMessagingPort() {
            return new CustomerMessagingPort() {
                @Override
                public String provider() {
                    return "TEST";
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public boolean supports(MessageChannel channel) {
                    return true;
                }

                @Override
                public SendResult send(OutboundMessage message) {
                    SENT.add(message);
                    SendResult result = NEXT_RESULT.getAndSet(null);
                    return result != null ? result : SendResult.sent("wamid." + UUID.randomUUID());
                }
            };
        }
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_customer_notification");
        seedFixture();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    private static void seedFixture() {
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%1$s', 'CN-ORG-A', 'Notices Org A'),
                                                                     ('%2$s', 'CN-ORG-B', 'Notices Org B');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%3$s', '%1$s', 'CN-A', 'Distribuidora Andina', 'America/Lima'),
                    ('%4$s', '%2$s', 'CN-B', 'Notices Company B', 'America/Lima');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%5$s', 'cn.admin.a@example.invalid', 'CN Admin A'),
                    ('%6$s', 'cn.admin.b@example.invalid', 'CN Admin B'),
                    ('%7$s', 'cn.viewer.a@example.invalid', 'CN Viewer A');
                """.formatted(ORG_A, ORG_B, COMPANY_A, COMPANY_B, ADMIN_A, ADMIN_B, VIEWER_A));
        member("cn.admin.a@example.invalid", ORG_A, COMPANY_A, "COMPANY_ADMIN");
        member("cn.admin.b@example.invalid", ORG_B, COMPANY_B, "COMPANY_ADMIN");
        member("cn.viewer.a@example.invalid", ORG_A, COMPANY_A, "VIEWER");
        originA = insertLocation(COMPANY_A, "CN-A-ORIGIN", "Almacén Central", "ORIGIN");
        destinationA = insertLocation(COMPANY_A, "CN-A-DEST", "Tienda Miraflores", "DESTINATION");
        execute("UPDATE tms.location SET contact_name = 'María Fernanda Quispe', contact_phone = '987 654 321'"
                + " WHERE id = '" + destinationA + "'");
        destinationNoPhone = insertLocation(COMPANY_A, "CN-A-DEST-2", "Bodega Sin Teléfono", "DESTINATION");
        carrierA = insertReturningId("INSERT INTO tms.carrier (company_id, code, business_name, tax_id_type,"
                + " tax_id_value) VALUES ('" + COMPANY_A + "', 'CN-CARR', 'Transportes Rápidos', 'RUC', '20100000017')");
    }

    @BeforeEach
    void clearProvider() {
        // Whatever an earlier test left due goes out now, so each test counts only its own messages.
        NEXT_RESULT.set(null);
        dispatcher.dispatchDue();
        SENT.clear();
    }

    // --- the whole story -----------------------------------------------------------------------------

    @Test
    @DisplayName("dispatch, arrival and delivery each message the customer once; the link in the message opens "
            + "the page, which takes one rating; the token is never stored")
    void theWholeStory() throws Exception {
        enable("TRIP_DISPATCHED", "Hola {{cliente}}, tu pedido {{pedido}} salió. Llega {{eta}}. {{enlace}}");
        enable("DRIVER_ARRIVED", null);
        enable("DELIVERED", null);

        LocalDate date = nextDate();
        String order = order(destinationA, date);
        String trip = plannedTrip(date, order, "ABC-" + String.format(Locale.ROOT, "%03d", SEQUENCE.incrementAndGet()));

        transition(trip, "ready");
        transition(trip, "dispatch");
        assertThat(count("SELECT count(*) FROM tms.customer_notification WHERE order_id = '" + order
                + "' AND event_type = 'TRIP_DISPATCHED' AND status = 'QUEUED'"))
                .as("queued in the dispatch's own transaction").isEqualTo(1);
        // Pressing «Despachar» again is answered idempotently and queues nothing more.
        mockMvc.perform(asAdminA(post(TRIPS + "/" + trip + "/dispatch"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
                .andExpect(status().isOk());

        assertThat(dispatcher.dispatchDue()).isEqualTo(1);
        assertThat(SENT).hasSize(1);
        CustomerMessagingPort.OutboundMessage dispatched = SENT.getFirst();
        assertThat(dispatched.to()).isEqualTo("+51987654321");
        assertThat(dispatched.channel()).isEqualTo(MessageChannel.WHATSAPP);
        assertThat(dispatched.text()).startsWith("Hola María, tu pedido TO-CN-").contains("salió");
        String dispatchToken = tokenIn(dispatched.text());

        String row = "SELECT %s FROM tms.customer_notification WHERE order_id = '" + order
                + "' AND event_type = 'TRIP_DISPATCHED'";
        assertThat(queryString(row.formatted("status"))).isEqualTo("SENT");
        assertThat(queryString(row.formatted("provider"))).isEqualTo("TEST");
        assertThat(queryString(row.formatted("recipient_masked"))).isEqualTo("+51 ••••••321");
        assertThat(queryString(row.formatted("body"))).contains("[enlace de seguimiento]").doesNotContain("/t/");
        // ADR-029 T2: the token is in the message and nowhere in the database; the link the row names is
        // the one the message carried, issued by the worker with no person behind it.
        assertThat(count("SELECT count(*) FROM tms.customer_notification n WHERE position('" + dispatchToken
                + "' in n::text) > 0")).isZero();
        assertThat(queryString("SELECT l.issued_for || '/' || coalesce(l.created_by::text, 'none')"
                + " FROM tms.tracking_link l JOIN tms.customer_notification n ON n.tracking_link_id = l.id"
                + " WHERE n.order_id = '" + order + "' AND n.event_type = 'TRIP_DISPATCHED'"
                + " AND l.token_hash = '" + TrackingToken.hashOf(dispatchToken) + "'"))
                .isEqualTo("CUSTOMER_NOTIFICATION/none");

        // The page from the message works; nothing to rate yet.
        String inTransit = publicBody(dispatchToken);
        assertThat((String) JsonPath.read(inTransit, "$.status")).isEqualTo("IN_TRANSIT");
        assertThat((Boolean) JsonPath.read(inTransit, "$.survey.available")).isFalse();
        mockMvc.perform(post("/api/v1/public/tracking/" + dispatchToken + "/survey")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"rating\":5}"))
                .andExpect(status().isNotFound());

        // «El conductor llegó».
        String stop = stopIdsOf(trip).getFirst();
        mockMvc.perform(asAdminA(post(TRIPS + "/" + trip + "/stops/" + stop + "/arrive"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        assertThat(dispatcher.dispatchDue()).isEqualTo(1);
        assertThat(SENT.get(1).text()).contains("llegó a Tienda Miraflores").contains("•••-");

        // Delivered: the message carries the survey invitation.
        mockMvc.perform(asAdminA(put(TRIPS + "/" + trip + "/stops/" + stop + "/orders/" + order + "/delivery"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"result\":\"DELIVERED\",\"deliveredAt\":\"" + java.time.OffsetDateTime.now()
                                + "\",\"receiverName\":\"María Quispe\"}"))
                .andExpect(status().isOk());
        assertThat(dispatcher.dispatchDue()).isEqualTo(1);
        String deliveredText = SENT.get(2).text();
        assertThat(deliveredText).contains("fue entregado").contains("Califícanos");
        String surveyToken = tokenIn(deliveredText);

        String delivered = publicBody(surveyToken);
        assertThat((String) JsonPath.read(delivered, "$.status")).isEqualTo("DELIVERED");
        assertThat((Boolean) JsonPath.read(delivered, "$.survey.available")).isTrue();
        assertThat((Boolean) JsonPath.read(delivered, "$.survey.submitted")).isFalse();

        mockMvc.perform(post("/api/v1/public/tracking/" + surveyToken + "/survey")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":5,\"comment\":\"  Llegó a tiempo, gracias  \"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rating").value(5))
                .andExpect(jsonPath("$.comment").value("Llegó a tiempo, gracias"))
                .andExpect(jsonPath("$.alreadySubmitted").value(false));
        // Idempotent - through this link or the earlier one, the first answer stands.
        mockMvc.perform(post("/api/v1/public/tracking/" + dispatchToken + "/survey")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"rating\":1,\"comment\":\"otro\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rating").value(5))
                .andExpect(jsonPath("$.alreadySubmitted").value(true));
        assertThat(count("SELECT count(*) FROM tms.delivery_survey WHERE order_id = '" + order + "'")).isEqualTo(1);
        String rated = publicBody(surveyToken);
        assertThat((Boolean) JsonPath.read(rated, "$.survey.submitted")).isTrue();
        assertThat((Integer) JsonPath.read(rated, "$.survey.rating")).isEqualTo(5);
        assertThat(rated).doesNotContain("Llegó a tiempo");

        // The office: history of the order, and the satisfaction tile.
        String history = mockMvc.perform(asAdminA(get(NOTICES).param("orderId", order)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(history, "$.totalElements")).isEqualTo(3);
        assertThat(history).doesNotContain("987654321").doesNotContain(dispatchToken).doesNotContain(surveyToken);
        mockMvc.perform(asAdminA(get("/api/v1/delivery-surveys/summary")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1))
                .andExpect(jsonPath("$.averageRating").value(5.0))
                .andExpect(jsonPath("$.score").value(100))
                .andExpect(jsonPath("$.recent[0].comment").value("Llegó a tiempo, gracias"));
    }

    // --- policies -------------------------------------------------------------------------------------

    @Test
    @DisplayName("a company with no policy queues nothing; an unknown placeholder is refused; a VIEWER cannot configure")
    void policies() throws Exception {
        mockMvc.perform(as(ADMIN_B, COMPANY_B, get(NOTICES + "/settings")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.policies.length()").value(7))
                .andExpect(jsonPath("$.policies[0].configured").value(false))
                .andExpect(jsonPath("$.policies[0].enabled").value(false));
        mockMvc.perform(asAdminA(put(NOTICES + "/policies/DELIVERED"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(policyBody("Hola {{clienet}}, entregado.")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as(VIEWER_A, COMPANY_A, put(NOTICES + "/policies/DELIVERED"))
                        .contentType(MediaType.APPLICATION_JSON).content(policyBody("Hola {{cliente}}")))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(VIEWER_A, COMPANY_A, get(NOTICES))).andExpect(status().isOk());
    }

    // --- recipients ----------------------------------------------------------------------------------

    @Test
    @DisplayName("no phone anywhere is SKIPPED; an order's own phone wins; an opt-out is SKIPPED")
    void recipients() throws Exception {
        enable("TRIP_DISPATCHED", null);
        LocalDate date = nextDate();
        String noPhone = order(destinationNoPhone, date);
        String ownPhone = order(destinationNoPhone, date);
        String optedOut = order(destinationA, date);

        mockMvc.perform(asAdminA(put(NOTICES + "/orders/" + ownPhone + "/contact"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"+593 99 123 4567\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("+593 99 123 4567"));
        mockMvc.perform(asAdminA(put(NOTICES + "/orders/" + optedOut + "/contact"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"optedOut\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.destinationContactPhone").value("987 654 321"));
        mockMvc.perform(asAdminA(put(NOTICES + "/orders/" + noPhone + "/contact"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"12\"}"))
                .andExpect(status().isBadRequest());

        String trip = plannedTrip(date, List.of(noPhone, ownPhone, optedOut),
                "REC-" + String.format(Locale.ROOT, "%03d", SEQUENCE.incrementAndGet()));
        transition(trip, "ready");
        transition(trip, "dispatch");
        dispatcher.dispatchDue();

        assertThat(statusOf(noPhone, "TRIP_DISPATCHED")).isEqualTo("SKIPPED/NO_RECIPIENT");
        assertThat(statusOf(ownPhone, "TRIP_DISPATCHED")).isEqualTo("SENT/-");
        assertThat(statusOf(optedOut, "TRIP_DISPATCHED")).isEqualTo("SKIPPED/OPTED_OUT");
        assertThat(SENT).extracting(CustomerMessagingPort.OutboundMessage::to).containsExactly("+593991234567");
    }

    // --- V86: email, several channels, the WhatsApp template pack ------------------------------------

    @Test
    @DisplayName("WhatsApp and email for one event: one message per channel; the pack template goes with its own "
            + "parameter order and the token as its button; the email names its MailHub template and variables")
    void emailAndTemplatePack() throws Exception {
        execute("UPDATE tms.location SET contact_email = 'Recepcion@Miraflores.PE' WHERE id = '" + destinationA + "'");
        try {
            String twoChannels = "{\"enabled\":true,\"channels\":[\"WHATSAPP\",\"EMAIL\"],"
                    + "\"recipientRule\":\"ORDER_THEN_DESTINATION\",\"templateBody\":"
                    + quote("Hola {{cliente}}, tu pedido {{pedido}} salió. Llega {{eta}}. {{enlace}}")
                    + ",\"templateKey\":\"tms_pedido_despachado\",\"includeTrackingLink\":%s}";
            // The pack template carries the tracking button: it cannot go without the link.
            mockMvc.perform(asAdminA(put(NOTICES + "/policies/TRIP_DISPATCHED"))
                            .contentType(MediaType.APPLICATION_JSON).content(twoChannels.formatted("false")))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(asAdminA(put(NOTICES + "/policies/TRIP_DISPATCHED"))
                            .contentType(MediaType.APPLICATION_JSON).content(twoChannels.formatted("true")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.channel").value("WHATSAPP"))
                    .andExpect(jsonPath("$.channels.length()").value(2))
                    .andExpect(jsonPath("$.channels[1]").value("EMAIL"))
                    .andExpect(jsonPath("$.suggestedTemplateKey").value("tms_pedido_despachado"))
                    .andExpect(jsonPath("$.emailTemplateKey").value("tms-aviso-despachado"));

            LocalDate date = nextDate();
            String toDestination = order(destinationA, date);
            String emailOnly = order(destinationNoPhone, date);
            mockMvc.perform(asAdminA(put(NOTICES + "/orders/" + emailOnly + "/contact"))
                            .contentType(MediaType.APPLICATION_JSON).content("{\"contactEmail\":\"no es correo\"}"))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(asAdminA(put(NOTICES + "/orders/" + emailOnly + "/contact"))
                            .contentType(MediaType.APPLICATION_JSON).content("{\"contactEmail\":\"Cliente@Correo.PE\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.contactEmail").value("Cliente@correo.pe"));

            String trip = plannedTrip(date, List.of(toDestination, emailOnly),
                    "EML-" + String.format(Locale.ROOT, "%03d", SEQUENCE.incrementAndGet()));
            transition(trip, "ready");
            transition(trip, "dispatch");
            assertThat(count("SELECT count(*) FROM tms.customer_notification WHERE order_id IN ('" + toDestination
                    + "', '" + emailOnly + "') AND event_type = 'TRIP_DISPATCHED'")).isEqualTo(4);
            dispatcher.dispatchDue();

            CustomerMessagingPort.OutboundMessage whatsapp = SENT.stream()
                    .filter(message -> message.channel() == MessageChannel.WHATSAPP).findFirst().orElseThrow();
            assertThat(whatsapp.to()).isEqualTo("+51987654321");
            assertThat(whatsapp.templateKey()).isEqualTo("tms_pedido_despachado");
            assertThat(whatsapp.templateParameters()).hasSize(4);
            assertThat(whatsapp.templateParameters().get(0)).isEqualTo("María");
            assertThat(whatsapp.templateParameters().get(1)).startsWith("TO-CN-");
            assertThat(whatsapp.templateParameters().get(2)).isEqualTo("Distribuidora Andina");
            assertThat(whatsapp.buttonUrlParameter()).isEqualTo(tokenIn(whatsapp.text()));

            List<CustomerMessagingPort.OutboundMessage> emails = SENT.stream()
                    .filter(message -> message.channel() == MessageChannel.EMAIL).toList();
            assertThat(emails).extracting(CustomerMessagingPort.OutboundMessage::to)
                    .containsExactlyInAnyOrder("Recepcion@miraflores.pe", "Cliente@correo.pe");
            CustomerMessagingPort.OutboundMessage email = emails.stream()
                    .filter(message -> message.to().equals("Recepcion@miraflores.pe")).findFirst().orElseThrow();
            assertThat(email.templateKey()).isEqualTo("tms-aviso-despachado");
            assertThat(email.variables()).containsEntry("cliente", "María").containsEntry("evento", "TRIP_DISPATCHED")
                    .containsKeys("pedido", "ventana", "eta", "enlace", "mensaje", "empresa");
            assertThat(email.variables().get("enlace")).startsWith("https://tms.example.test/t/");
            assertThat(email.variables().get("mensaje")).contains("salió").contains("/t/");

            String byChannel = "SELECT status || '/' || coalesce(skip_reason, '-') FROM tms.customer_notification"
                    + " WHERE order_id = '%s' AND event_type = 'TRIP_DISPATCHED' AND channel = '%s'";
            assertThat(queryString(byChannel.formatted(emailOnly, "WHATSAPP"))).isEqualTo("SKIPPED/NO_RECIPIENT");
            assertThat(queryString(byChannel.formatted(emailOnly, "EMAIL"))).isEqualTo("SENT/-");
            assertThat(queryString(byChannel.formatted(toDestination, "EMAIL"))).isEqualTo("SENT/-");
            assertThat(queryString("SELECT recipient_masked || '|' || template_key FROM tms.customer_notification"
                    + " WHERE order_id = '" + toDestination + "' AND channel = 'EMAIL'"))
                    .isEqualTo("R•••@miraflores.pe|tms-aviso-despachado");
            assertThat(queryString("SELECT dedupe_key FROM tms.customer_notification WHERE order_id = '"
                    + toDestination + "' AND channel = 'EMAIL'")).endsWith(":EMAIL");
        } finally {
            execute("UPDATE tms.location SET contact_email = NULL WHERE id = '" + destinationA + "'");
            enable("TRIP_DISPATCHED", null);
        }
    }

    // --- failure, retry ------------------------------------------------------------------------------

    @Test
    @DisplayName("a permanent refusal is FAILED with the provider's words; «Reintentar» queues it again; a sent one cannot be retried")
    void failureAndRetry() throws Exception {
        enable("TRIP_DISPATCHED", null);
        LocalDate date = nextDate();
        String order = order(destinationA, date);
        String trip = plannedTrip(date, order, "FAI-" + String.format(Locale.ROOT, "%03d", SEQUENCE.incrementAndGet()));
        transition(trip, "ready");
        transition(trip, "dispatch");

        NEXT_RESULT.set(CustomerMessagingPort.SendResult.permanent("HTTP 400: template not approved"));
        dispatcher.dispatchDue();
        assertThat(statusOf(order, "TRIP_DISPATCHED")).isEqualTo("FAILED/-");
        String id = queryString("SELECT id FROM tms.customer_notification WHERE order_id = '" + order + "'");

        mockMvc.perform(as(VIEWER_A, COMPANY_A, post(NOTICES + "/" + id + "/retry"))).andExpect(status().isForbidden());
        mockMvc.perform(as(ADMIN_B, COMPANY_B, post(NOTICES + "/" + id + "/retry"))).andExpect(status().isNotFound());
        mockMvc.perform(asAdminA(post(NOTICES + "/" + id + "/retry")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.lastError").value("HTTP 400: template not approved"));
        dispatcher.dispatchDue();
        assertThat(statusOf(order, "TRIP_DISPATCHED")).isEqualTo("SENT/-");
        mockMvc.perform(asAdminA(post(NOTICES + "/" + id + "/retry"))).andExpect(status().isConflict());

        // A retryable answer stays QUEUED with a later attempt.
        String second = order(destinationA, date);
        String trip2 = plannedTrip(date, second, "RTY-" + String.format(Locale.ROOT, "%03d", SEQUENCE.incrementAndGet()));
        transition(trip2, "ready");
        transition(trip2, "dispatch");
        NEXT_RESULT.set(CustomerMessagingPort.SendResult.retryable("HTTP 503"));
        dispatcher.dispatchDue();
        assertThat(statusOf(second, "TRIP_DISPATCHED")).isEqualTo("QUEUED/-");
        assertThat(count("SELECT attempts FROM tms.customer_notification WHERE order_id = '" + second + "'"))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM tms.customer_notification WHERE order_id = '" + second
                + "' AND next_attempt_at > now()")).isEqualTo(1);
        // Out of the other tests' way: their counts must not include this retry.
        execute("UPDATE tms.customer_notification SET next_attempt_at = now() + interval '1 day' WHERE order_id = '"
                + second + "'");
    }

    // --- the database holds the line --------------------------------------------------------------------

    @Test
    @DisplayName("RLS: company B sees none of A's messages or surveys; a carrier session may queue but never read")
    void rowLevelSecurity() throws Exception {
        enable("TRIP_DISPATCHED", null);
        LocalDate date = nextDate();
        String order = order(destinationA, date);
        String trip = plannedTrip(date, order, "RLS-" + String.format(Locale.ROOT, "%03d", SEQUENCE.incrementAndGet()));
        transition(trip, "ready");
        transition(trip, "dispatch");

        String mine = "SELECT count(*) FROM tms.customer_notification WHERE order_id = '" + order + "'";
        assertThat(countAs(COMPANY_A, "", mine)).isEqualTo(1);
        assertThat(countAs(COMPANY_B, "", mine)).isZero();
        assertThat(countAs(COMPANY_A, carrierA, mine)).as("a carrier session reads no message").isZero();
        assertThat(countAs(COMPANY_A, carrierA,
                "SELECT count(*) FROM tms.customer_notification_policy WHERE company_id = '" + COMPANY_A + "'"))
                .as("but may read which notices are on, to queue them").isPositive();
        assertThat(countAs(COMPANY_A, carrierA, "SELECT count(*) FROM tms.order_notification_contact")).isZero();
        assertThat(countAs(COMPANY_A, carrierA, "SELECT count(*) FROM tms.delivery_survey")).isZero();
        mockMvc.perform(as(ADMIN_B, COMPANY_B, get(NOTICES).param("orderId", order)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(as(ADMIN_B, COMPANY_B, get(NOTICES + "/orders/" + order + "/contact")))
                .andExpect(status().isNotFound());
    }

    // --- helpers -------------------------------------------------------------------------------------------

    private void enable(String eventType, String template) throws Exception {
        String body = template == null
                ? mockMvc.perform(asAdminA(get(NOTICES + "/settings"))).andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString()
                : null;
        String text = template;
        if (text == null) {
            List<String> defaults = JsonPath.read(body,
                    "$.policies[?(@.eventType == '" + eventType + "')].defaultTemplateBody");
            text = defaults.getFirst();
        }
        mockMvc.perform(asAdminA(put(NOTICES + "/policies/" + eventType))
                        .contentType(MediaType.APPLICATION_JSON).content(policyBody(text)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true));
    }

    private static String policyBody(String template) {
        return "{\"enabled\":true,\"channel\":\"WHATSAPP\",\"recipientRule\":\"ORDER_THEN_DESTINATION\","
                + "\"templateBody\":" + quote(template) + ",\"includeTrackingLink\":true}";
    }

    private static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static String tokenIn(String text) {
        Matcher matcher = LINK.matcher(text);
        assertThat(matcher.find()).as("the message carries the tracking link: %s", text).isTrue();
        return matcher.group(1);
    }

    private String statusOf(String order, String eventType) {
        return queryString("SELECT status || '/' || coalesce(skip_reason, '-') FROM tms.customer_notification"
                + " WHERE order_id = '" + order + "' AND event_type = '" + eventType + "'");
    }

    private String publicBody(String token) throws Exception {
        return mockMvc.perform(get("/api/v1/public/tracking/" + token)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private String plannedTrip(LocalDate date, String order, String plate) throws Exception {
        return plannedTrip(date, List.of(order), plate);
    }

    private String plannedTrip(LocalDate date, List<String> orders, String plate) throws Exception {
        String run = newRun(date);
        String trip = newTrip(run, date, plate);
        for (String order : orders) {
            mockMvc.perform(asAdminA(post(TRIPS + "/" + trip + "/assignments"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"orderId\":\"" + order + "\"}"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(asAdminA(post(PLANNING + "/runs/" + run + "/confirm"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
                .andExpect(status().isOk());
        return trip;
    }

    private MockHttpServletRequestBuilder asAdminA(MockHttpServletRequestBuilder builder) {
        return as(ADMIN_A, COMPANY_A, builder);
    }

    private static MockHttpServletRequestBuilder as(UUID authUser, UUID company, MockHttpServletRequestBuilder builder) {
        return builder.header("Authorization", "Bearer " + TestJwts.validFor(authUser))
                .header(ApiHeaders.COMPANY_ID, company.toString());
    }

    private void transition(String tripId, String action) throws Exception {
        mockMvc.perform(asAdminA(post(TRIPS + "/" + tripId + "/" + action))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + versionOfTrip(tripId) + "}"))
                .andExpect(status().isOk());
    }

    private List<String> stopIdsOf(String tripId) throws Exception {
        String body = mockMvc.perform(asAdminA(get(TRIPS + "/" + tripId))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.stops[*].id");
    }

    private long versionOfTrip(String tripId) throws Exception {
        String body = mockMvc.perform(asAdminA(get(TRIPS + "/" + tripId))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Number version = JsonPath.read(body, "$.trip.version");
        return version.longValue();
    }

    private String newRun(LocalDate date) throws Exception {
        String response = mockMvc.perform(asAdminA(post(PLANNING + "/runs"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originId\":\"" + originA + "\",\"planningDate\":\"" + date + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.run.id");
    }

    private String newTrip(String runId, LocalDate date, String plate) throws Exception {
        String departure = date.atTime(8, 0).atZone(LIMA).toOffsetDateTime().toString();
        String response = mockMvc.perform(asAdminA(post(PLANNING + "/runs/" + runId + "/trips"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleId\":\"" + vehicle(plate) + "\",\"plannedDepartureAt\":\"" + departure
                                + "\",\"version\":0}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.trip.id");
    }

    private static String vehicle(String plate) {
        int number = SEQUENCE.incrementAndGet();
        String type = insertReturningId("INSERT INTO tms.vehicle_type (company_id, code, name, max_weight_kg,"
                + " max_volume_m3, max_pallets) VALUES ('" + COMPANY_A + "', 'CN-TYPE-" + number
                + "', 'Notices type', 100000, 400, 1000)");
        return insertReturningId("INSERT INTO tms.vehicle (company_id, code, license_plate, carrier_id,"
                + " vehicle_type_id) VALUES ('" + COMPANY_A + "', 'CN-VEH-" + number + "', '" + plate + "', '"
                + carrierA + "', '" + type + "')");
    }

    private static LocalDate nextDate() {
        // One planning date per trip, all in the past (the dispatch is "now", after the planned departure).
        return LocalDate.of(2026, 6, 1).plusDays(DATES.incrementAndGet());
    }

    private static String order(String destination, LocalDate serviceDate) {
        String id = UUID.randomUUID().toString();
        execute("INSERT INTO tms.transport_order (id, company_id, order_number, origin_id, destination_id,"
                + " service_date, status, external_source, external_reference, total_weight_kg, total_volume_m3,"
                + " total_pallets) VALUES ('" + id + "', '" + COMPANY_A + "', 'TO-CN-"
                + String.format(Locale.ROOT, "%06d", SEQUENCE.incrementAndGet()) + "', '" + originA + "', '"
                + destination + "', '" + serviceDate + "', 'READY_FOR_PLANNING', 'ERP', 'PED-" + id.substring(0, 8)
                + "', 100, 1, 1)");
        return id;
    }

    private static void member(String email, UUID organization, UUID company, String role) {
        execute("""
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%2$s', '%3$s' FROM tms.app_user WHERE email = '%1$s';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = '%1$s'
                JOIN tms.role r ON r.code = '%4$s'
                WHERE m.company_id = '%3$s';
                """.formatted(email, organization, company, role));
    }

    private static String insertLocation(UUID company, String code, String name, String role) {
        String id = insertReturningId("INSERT INTO tms.location (company_id, code, name) VALUES ('" + company
                + "', '" + code + "', '" + name + "')");
        execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + id + "', '" + role + "')");
        return id;
    }

    /** A statement as {@code tms_app} bound to one company (and optionally one carrier), like a request. */
    private static long countAs(UUID company, String carrier, String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl); var statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            statement.execute("SELECT set_config('tms.company_id', '" + company + "', true),"
                    + " set_config('tms.carrier_id', '" + carrier + "', true)");
            statement.execute("SET LOCAL ROLE tms_app");
            try (var rs = statement.executeQuery(sql)) {
                rs.next();
                long value = rs.getLong(1);
                connection.rollback();
                return value;
            }
        } catch (SQLException failed) {
            throw new IllegalStateException("could not query as tms_app", failed);
        }
    }

    private static long count(String sql) {
        return Long.parseLong(queryString(sql));
    }

    private static String insertReturningId(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement();
                var resultSet = statement.executeQuery(sql + " RETURNING id")) {
            resultSet.next();
            return resultSet.getString(1);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not seed a customer-notification fixture", failed);
        }
    }

    private static String queryString(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement();
                var resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getString(1);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not read the customer-notification fixture", failed);
        }
    }

    private static void execute(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl); var statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not seed the customer-notification fixture", failed);
        }
    }
}
