package com.ebim.tms.notification.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.notification.application.CustomerNotificationProperties;
import com.ebim.tms.notification.application.port.CustomerMessagingPort;
import com.ebim.tms.notification.application.port.CustomerMessagingPort.OutboundMessage;
import com.ebim.tms.notification.application.port.CustomerMessagingPort.SendResult;
import com.ebim.tms.notification.domain.MessageChannel;
import com.ebim.tms.shared.reference.TemplateEmailPort;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The EMAIL channel of V86 (ADR-032 addendum) against a fake {@link TemplateEmailPort}: what reaches MailHub,
 * how its refusals become outcomes, and how the routing port keeps email apart from the phone provider.
 */
class MailHubCustomerEmailAdapterTest {

    /** Records every email and refuses with a scripted message when told to. */
    static final class FakeTemplateEmail implements TemplateEmailPort {

        final List<TemplateEmail> sent = new ArrayList<>();
        boolean available = true;
        String refusal;

        @Override
        public boolean isAvailable() {
            return available;
        }

        @Override
        public void send(TemplateEmail email) {
            if (refusal != null) {
                throw new IllegalStateException(refusal);
            }
            sent.add(email);
        }
    }

    private static OutboundMessage email(String templateKey) {
        Map<String, String> variables = new LinkedHashMap<>();
        variables.put("cliente", "María");
        variables.put("pedido", "TO-000123");
        variables.put("ventana", "hoy de 14:00 a 15:00");
        variables.put("eta", "hoy entre las 14:00 y las 15:00");
        variables.put("enlace", "https://tms.example/t/TOKEN");
        return new OutboundMessage(MessageChannel.EMAIL, "maria@correo.pe", "Hola María...", templateKey, List.of(),
                "row-1", variables, null);
    }

    @Test
    @DisplayName("sends the event's MailHub template to the address, with every variable and the row id as key")
    void sendsTheTemplate() {
        FakeTemplateEmail mailHub = new FakeTemplateEmail();
        SendResult result = new MailHubCustomerEmailAdapter(mailHub).send(email("tms-aviso-despachado"));

        assertThat(result.outcome()).isEqualTo(SendResult.Outcome.SENT);
        assertThat(result.providerMessageId()).isEqualTo("mailhub-row-1");
        assertThat(mailHub.sent).singleElement().satisfies(sent -> {
            assertThat(sent.to()).containsExactly("maria@correo.pe");
            assertThat(sent.templateKey()).isEqualTo("tms-aviso-despachado");
            assertThat(sent.variables()).containsEntry("cliente", "María").containsEntry("pedido", "TO-000123")
                    .containsEntry("ventana", "hoy de 14:00 a 15:00").containsEntry("enlace",
                            "https://tms.example/t/TOKEN");
            assertThat(sent.idempotencyKey()).isEqualTo("row-1");
            assertThat(sent.referenceId()).isEqualTo("customer-notification:row-1");
        });
    }

    @Test
    @DisplayName("MailHub refusals: 5xx and 429 retry, other 4xx are final, no status at all retries")
    void refusalsBecomeOutcomes() {
        FakeTemplateEmail mailHub = new FakeTemplateEmail();
        MailHubCustomerEmailAdapter adapter = new MailHubCustomerEmailAdapter(mailHub);

        mailHub.refusal = "MailHub answered HTTP 503 for template 'tms-aviso-despachado': busy";
        assertThat(adapter.send(email("tms-aviso-despachado")).outcome()).isEqualTo(SendResult.Outcome.RETRYABLE);
        mailHub.refusal = "MailHub answered HTTP 429 for template 'tms-aviso-despachado': slow down";
        assertThat(adapter.send(email("tms-aviso-despachado")).outcome()).isEqualTo(SendResult.Outcome.RETRYABLE);
        mailHub.refusal = "MailHub answered HTTP 404 for template 'tms-aviso-despachado': unknown template";
        SendResult missing = adapter.send(email("tms-aviso-despachado"));
        assertThat(missing.outcome()).isEqualTo(SendResult.Outcome.PERMANENT);
        assertThat(missing.error()).contains("unknown template");
        mailHub.refusal = "MailHub could not be reached: ConnectException";
        assertThat(adapter.send(email("tms-aviso-despachado")).outcome()).isEqualTo(SendResult.Outcome.RETRYABLE);
    }

    @Test
    @DisplayName("not configured: not ready, and a send is a permanent failure that never calls MailHub")
    void notConfigured() {
        FakeTemplateEmail mailHub = new FakeTemplateEmail();
        mailHub.available = false;
        MailHubCustomerEmailAdapter adapter = new MailHubCustomerEmailAdapter(mailHub);

        assertThat(adapter.isReady()).isFalse();
        assertThat(adapter.send(email("tms-aviso-despachado")).outcome()).isEqualTo(SendResult.Outcome.PERMANENT);
        assertThat(mailHub.sent).isEmpty();
    }

    @Test
    @DisplayName("email only: the adapter carries no WhatsApp or SMS")
    void emailOnly() {
        MailHubCustomerEmailAdapter adapter = new MailHubCustomerEmailAdapter(new FakeTemplateEmail());
        assertThat(adapter.supports(MessageChannel.EMAIL)).isTrue();
        assertThat(adapter.supports(MessageChannel.WHATSAPP)).isFalse();
        assertThat(adapter.supports(MessageChannel.SMS)).isFalse();
    }

    @Test
    @DisplayName("the routing port sends email to the email provider and phones to the phone provider")
    void routing() {
        FakeTemplateEmail mailHub = new FakeTemplateEmail();
        CustomerNotificationProperties properties = new CustomerNotificationProperties("LOG", null, null, null, null,
                null, null, null, null, null, null, "MAILHUB");
        CustomerMessagingPort port = new ChannelRoutingMessagingPort(new LogMessagingAdapter(),
                CustomerMessagingConfig.emailPort(properties, mailHub));

        assertThat(port.provider()).isEqualTo("LOG");
        assertThat(port.providerFor(MessageChannel.WHATSAPP)).isEqualTo("LOG");
        assertThat(port.providerFor(MessageChannel.EMAIL)).isEqualTo("MAILHUB");
        assertThat(port.isReadyFor(MessageChannel.EMAIL)).isTrue();

        assertThat(port.send(email("tms-aviso-entregado")).outcome()).isEqualTo(SendResult.Outcome.SENT);
        assertThat(port.send(new OutboundMessage(MessageChannel.WHATSAPP, "+51987654321", "Hola", null, List.of(),
                "row-2")).providerMessageId()).isEqualTo("log-row-2");
        assertThat(mailHub.sent).singleElement().extracting(TemplateEmailPort.TemplateEmail::templateKey)
                .isEqualTo("tms-aviso-entregado");
    }

    @Test
    @DisplayName("email provider LOG (the default) records the email as sent and lets nothing reach MailHub")
    void logByDefault() {
        FakeTemplateEmail mailHub = new FakeTemplateEmail();
        CustomerNotificationProperties properties = new CustomerNotificationProperties(null, null, null, null, null,
                null, null, null, null, null, null, null);
        CustomerMessagingPort email = CustomerMessagingConfig.emailPort(properties, mailHub);

        assertThat(email.provider()).isEqualTo("LOG");
        assertThat(email.send(email("tms-aviso-despachado")).outcome()).isEqualTo(SendResult.Outcome.SENT);
        assertThat(mailHub.sent).isEmpty();
    }
}
