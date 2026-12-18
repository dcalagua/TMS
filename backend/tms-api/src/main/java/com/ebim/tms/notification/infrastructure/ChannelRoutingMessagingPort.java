package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.application.port.CustomerMessagingPort;
import com.ebim.tms.notification.domain.MessageChannel;

/**
 * The one {@link CustomerMessagingPort} the application sees since V86 (ADR-032 addendum): WhatsApp and
 * SMS go to the phone provider ({@code tms.customer-notifications.provider}), email to the email provider
 * ({@code tms.customer-notifications.email-provider} - MailHub, or LOG). The two are configured apart
 * because they are bought apart: a deployment may send email long before it has a WhatsApp number.
 */
public class ChannelRoutingMessagingPort implements CustomerMessagingPort {

    private final CustomerMessagingPort phone;
    private final CustomerMessagingPort email;

    public ChannelRoutingMessagingPort(CustomerMessagingPort phone, CustomerMessagingPort email) {
        this.phone = phone;
        this.email = email;
    }

    /** The phone provider's name - what «Avisos al cliente» has always shown as "the provider". */
    @Override
    public String provider() {
        return phone.provider();
    }

    @Override
    public String providerFor(MessageChannel channel) {
        return route(channel).provider();
    }

    @Override
    public boolean isReady() {
        return phone.isReady();
    }

    @Override
    public boolean isReadyFor(MessageChannel channel) {
        return route(channel).isReady();
    }

    @Override
    public boolean supports(MessageChannel channel) {
        return route(channel).supports(channel);
    }

    @Override
    public SendResult send(OutboundMessage message) {
        return route(message.channel()).send(message);
    }

    private CustomerMessagingPort route(MessageChannel channel) {
        return channel == MessageChannel.EMAIL ? email : phone;
    }
}
