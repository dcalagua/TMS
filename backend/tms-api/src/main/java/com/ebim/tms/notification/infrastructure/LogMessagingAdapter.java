package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.application.port.CustomerMessagingPort;
import com.ebim.tms.notification.domain.EmailAddresses;
import com.ebim.tms.notification.domain.MessageChannel;
import com.ebim.tms.notification.domain.PhoneNumbers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The default provider (ADR-032 decision 2): nothing leaves the system. The message is recorded as sent,
 * with a provider id of its own, so the whole flow - policies, triggers, history, the public page and the
 * survey - can be shown and tested with no WhatsApp or SMS account.
 *
 * <p>Logs the masked recipient and the message key, never the text: it carries the tracking link.
 */
public class LogMessagingAdapter implements CustomerMessagingPort {

    private static final Logger log = LoggerFactory.getLogger(LogMessagingAdapter.class);

    @Override
    public String provider() {
        return "LOG";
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
        log.info("Customer notification recorded without sending (provider LOG): channel={}, to={}, key={}",
                message.channel(), message.channel() == MessageChannel.EMAIL ? EmailAddresses.mask(message.to())
                        : PhoneNumbers.mask(message.to()), message.idempotencyKey());
        return SendResult.sent("log-" + message.idempotencyKey());
    }
}
