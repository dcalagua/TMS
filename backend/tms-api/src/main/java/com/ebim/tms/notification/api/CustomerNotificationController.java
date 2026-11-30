package com.ebim.tms.notification.api;

import com.ebim.tms.notification.application.CustomerNotificationService;
import com.ebim.tms.notification.application.CustomerNotificationViews.ContactRequest;
import com.ebim.tms.notification.application.CustomerNotificationViews.ContactView;
import com.ebim.tms.notification.application.CustomerNotificationViews.NotificationFilter;
import com.ebim.tms.notification.application.CustomerNotificationViews.NotificationView;
import com.ebim.tms.notification.application.CustomerNotificationViews.PolicyRequest;
import com.ebim.tms.notification.application.CustomerNotificationViews.PolicyView;
import com.ebim.tms.notification.application.CustomerNotificationViews.SettingsView;
import com.ebim.tms.notification.application.CustomerNotificationViews.SummaryView;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.notification.CustomerNoticeType;
import com.ebim.tms.shared.security.CompanyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Customer notifications, the office side (V80, ADR-032): «Avisos al cliente» (policies), «Avisos
 * enviados» (history, retry) and an order's notice contact.
 */
@RestController
@RequestMapping("${tms.api.base-path}/customer-notifications")
@Tag(name = "Customer notifications", description = "What the company tells its final customers, and what was sent")
public class CustomerNotificationController {

    private static final String READ =
            "hasAuthority('notification.customer_message:read') or hasAuthority('notification.customer_policy:manage')";
    private static final String MANAGE = "hasAuthority('notification.customer_policy:manage')";
    private static final String CONTACT_WRITE =
            "hasAuthority('notification.customer_policy:manage') or hasAuthority('orders.order:manage')";

    private final CustomerNotificationService service;

    public CustomerNotificationController(CustomerNotificationService service) {
        this.service = service;
    }

    @GetMapping("/settings")
    @PreAuthorize(READ)
    @Operation(summary = "The provider, the placeholder catalogue and the policy of every event")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public SettingsView settings(CompanyScope scope) {
        return service.settings(scope);
    }

    @PutMapping("/policies/{eventType}")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Configure what the customer is told for one event",
            description = "Unknown {{placeholders}} are refused. Saving with enabled=true switches the notice on.")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public PolicyView savePolicy(CompanyScope scope, @PathVariable CustomerNoticeType eventType,
            @Valid @RequestBody PolicyRequest request) {
        return service.savePolicy(scope, eventType, request);
    }

    @GetMapping
    @PreAuthorize(READ)
    @Operation(summary = "Messages sent to customers, newest first",
            description = "Filters: status, eventType, orderId, from/to (days in the company's zone).")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public PageResponse<NotificationView> list(CompanyScope scope, @ModelAttribute NotificationFilter filter,
            @ModelAttribute PageQuery pageQuery) {
        return service.list(scope, filter, pageQuery);
    }

    @GetMapping("/summary")
    @PreAuthorize(READ)
    @Operation(summary = "Messages per status over the last days (default 7)")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public SummaryView summary(CompanyScope scope, @RequestParam(required = false) Integer days) {
        return service.summary(scope, days);
    }

    @PostMapping("/{id}/retry")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Put a failed message back in the queue")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public NotificationView retry(CompanyScope scope, @PathVariable UUID id) {
        return service.retry(scope, id);
    }

    @GetMapping("/orders/{orderId}/contact")
    @PreAuthorize(READ)
    @Operation(summary = "The order's notice contact and opt-out, with the destination's contact as fallback")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ContactView contact(CompanyScope scope, @PathVariable UUID orderId) {
        return service.contact(scope, orderId);
    }

    @PutMapping("/orders/{orderId}/contact")
    @PreAuthorize(CONTACT_WRITE)
    @Operation(summary = "Set the order's notice phone, or record that the customer opted out")
    @Parameter(name = "X-Company-Id", in = ParameterIn.HEADER, required = true,
            description = "Id of a company the caller is a member of")
    public ContactView saveContact(CompanyScope scope, @PathVariable UUID orderId,
            @Valid @RequestBody ContactRequest request) {
        return service.saveContact(scope, orderId, request);
    }
}
