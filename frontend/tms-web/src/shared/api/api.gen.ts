/* eslint-disable */
// =============================================================================
// GENERATED - do not edit by hand.
//
// Comes from openapi/tms-api.json (the contract the backend publishes) through
// `npm run api:types`. To change a type, change the Java record, refresh the
// snapshot and generate this file again. See docs/frontend/API_TYPES.md.
// =============================================================================
export interface paths {
    "/api/v1/admin/companies": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Create a company inside the caller's organization; requires an organization-wide role */
        post: operations["create_25"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/admin/companies/current": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The selected company, the organization above it and its operational settings */
        get: operations["current"];
        /** Update the selected company's profile and operational settings */
        put: operations["update_23"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/admin/companies/current/cash-on-delivery-settings": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The cash-on-delivery switches: collect on a failed delivery, collection tasks */
        get: operations["current_3"];
        /** Set the cash-on-delivery switches (both required booleans, both default false) */
        put: operations["update_26"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/admin/companies/current/driver-app": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The driver-app settings of the selected company: the load check mode */
        get: operations["current_2"];
        /** Set the load check mode (OFF, OPTIONAL, REQUIRED), whether drivers may start trips and whether they may reorder their pending stops (FREE, APPROVAL, DISABLED) */
        put: operations["update_25"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/admin/companies/current/load-geometry": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The reference load height and floor fill factor in force for the selected company */
        get: operations["loadGeometry"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/admin/companies/current/order-redelivery": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The redelivery mode of the selected company: REOPEN or REDELIVERY_ORDER */
        get: operations["current_1"];
        /** Set the redelivery mode: REOPEN (default, the same order back to the pool) or REDELIVERY_ORDER (a new linked order <root>-R<n>; reopen is refused) */
        put: operations["update_24"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/admin/users": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List the people who can act in this company, with the roles they hold */
        get: operations["list_28"];
        put?: never;
        /** Give one person access to this company, creating their profile if the email is new */
        post: operations["invite"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/admin/users/roles": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The roles that can be granted, and what each of them carries */
        get: operations["roles"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/admin/users/{membershipId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** One person's access to this company */
        get: operations["get_21"];
        /** Correct the display name of somebody who works in this company */
        put: operations["updateProfile"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/admin/users/{membershipId}/resend-invitation": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Send the welcome email again, with a new link to create the password */
        post: operations["resendInvitation"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/admin/users/{membershipId}/restore": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Let this person back into this company with the roles they already held */
        post: operations["restore"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/admin/users/{membershipId}/revoke": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** End this person's access to this company; their history and account are untouched */
        post: operations["revoke_2"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/admin/users/{membershipId}/roles": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Replace the roles this person holds in this company */
        put: operations["changeRoles"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/appointments": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Every booking at a site between two instants, across every door
         * @description The dock board. Both bounds are absolute instants; the site's own time zone is how they are displayed, not how they are stored.
         */
        get: operations["forLocation"];
        put?: never;
        /**
         * Hold a door for a window
         * @description Refused with 409 when the door is already booked, closed then, or shut at that hour. Omitting windowEnd uses the door's own default slot length.
         */
        post: operations["book"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/appointments/by-trip/{tripId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** A shipment's dock bookings, in visiting order */
        get: operations["forTrip"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/appointments/resources": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The doors at one site, with their opening hours */
        get: operations["list_27"];
        put?: never;
        /**
         * Add a door
         * @description Each door takes one vehicle at a time. A site with six doors has six of these - that is what makes no-double-booking a database guarantee.
         */
        post: operations["create_24"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/appointments/resources/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Rename a door or change its default slot length */
        put: operations["update_22"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/appointments/resources/{id}/activate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Put a door back in service */
        post: operations["activate_11"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/appointments/resources/{id}/block": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Close a door for a specific interval
         * @description A holiday, a stocktake, a broken leveller. Absolute instants, unlike the weekly calendar. Existing bookings in the interval are not cancelled - a person deals with the trucks already promised.
         */
        post: operations["block"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/appointments/resources/{id}/blocks": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The closures on a door that have not ended yet, soonest first */
        get: operations["blocks"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/appointments/resources/{id}/blocks/{blockId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * Lift a closure
         * @description Reopens the door for that interval. The audit trail keeps who lifted it and what the closure had said.
         */
        delete: operations["liftBlock"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/appointments/resources/{id}/calendar": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Replace a door's whole week of opening hours
         * @description Local times at the site, never the server's. No overnight windows: a door open 22:00-06:00 is two entries, one on each day.
         */
        put: operations["replaceCalendar"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/appointments/resources/{id}/deactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Take a door out of service
         * @description New bookings are refused; existing ones are left alone, because a truck already on the road for a slot booked yesterday must not silently lose it.
         */
        post: operations["deactivate_13"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/appointments/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** One booking */
        get: operations["get_32"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/appointments/{id}/arrive": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** The vehicle is at the door */
        post: operations["arrive_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/appointments/{id}/cancel": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Release the slot; the record stays */
        post: operations["cancel_6"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/appointments/{id}/complete": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Loaded or unloaded and gone */
        post: operations["complete_2"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/appointments/{id}/confirm": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** The site agrees to the slot */
        post: operations["confirm_4"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/appointments/{id}/no-show": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Nobody came
         * @description Releases the slot and keeps the record: a no-show is what a demurrage or missed-slot conversation is argued from. A vehicle that arrived can never be marked no-show.
         */
        post: operations["markNoShow"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/appointments/{id}/reschedule": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Move the window, keeping the same booking
         * @description Not a cancel-and-rebook: this is the same commitment moved, and the window it originally stood at is kept on the row.
         */
        post: operations["reschedule_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/audit-events": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List audit entries, newest first, filtered and paginated within the selected company */
        get: operations["list_43"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/auth/password-reset": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Email a password reset link, if the address has an account (the answer never says) */
        post: operations["request"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/cash-on-delivery": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Expected vs collected per trip and currency over a range of operating days */
        get: operations["report_6"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/cash-on-delivery/export": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Download the cash collected per order as CSV, for the ERP */
        get: operations["export_6"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/cash-on-delivery/handovers/{handoverId}/confirm": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Confirm a hand-over somebody else counted (second pair of eyes) */
        post: operations["confirm_3"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/cash-on-delivery/handovers/{handoverId}/reject": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Reject a hand-over count, with a reason, so it can be counted again */
        post: operations["reject_5"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/cash-on-delivery/trips/{tripId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** One trip's orders, payments and cash hand-over */
        get: operations["trip_3"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/cash-on-delivery/trips/{tripId}/collection-tasks/{taskId}/adjustments": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Correct what was collected for a collection task, with a reason (signed amount, V98) */
        post: operations["adjustTask"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/cash-on-delivery/trips/{tripId}/collection-tasks/{taskId}/collections": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Record a payment of a collection task the driver could not enter (V98)
         * @description The same rules as the portal: the task is on this trip, its currency and methods, never above its amount; only while the company records collection tasks.
         */
        post: operations["collectTask_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/cash-on-delivery/trips/{tripId}/collections/{collectionId}/voucher": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Download the photo of a payment's voucher */
        get: operations["voucher"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/cash-on-delivery/trips/{tripId}/handovers": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Record the cash a driver handed in (first pair of eyes)
         * @description With a confirmed count already there, this is a supplementary count of the cash and cheques collected after it (V98, E11); refused when nothing more was collected.
         */
        post: operations["recordHandover"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/cash-on-delivery/trips/{tripId}/orders/{orderId}/adjustments": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Correct what was collected for an order, with a reason (signed amount) */
        post: operations["adjust"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/cash-on-delivery/trips/{tripId}/stops/{stopId}/orders/{orderId}/collections": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Record a payment the driver collected and could not enter
         * @description The same rules as the portal: terms, currency, accepted method, delivered order, never above the order's amount. The trip must be on the road or completed.
         */
        post: operations["collect_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/collection-tasks": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List collection tasks (at most 500, newest collect-from day first) */
        get: operations["list_26"];
        put?: never;
        /** Create a collection task; it goes on the first pending trip that stops at its customer */
        post: operations["create_23"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/collection-tasks/{taskId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** One collection task with its payments */
        get: operations["get_20"];
        /** Edit a collection task (version required; the currency is fixed once collected) */
        put: operations["update_21"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/collection-tasks/{taskId}/assignment": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Put the task on a trip that stops at its customer («Asignar al viaje») */
        put: operations["assign"];
        post?: never;
        /** Take the task off its trip */
        delete: operations["unassign"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/collection-tasks/{taskId}/cancel": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Cancel a collection task with a reason (refused once something was collected) */
        post: operations["cancel_5"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/collection-tasks/{taskId}/trip-candidates": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The unfinished trips with a stop at the task's customer location */
        get: operations["candidates"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/companies/current": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The selected company and the caller's effective access inside it */
        get: operations["current_4"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/costing/own-fleet/profiles": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get: operations["list_25"];
        put?: never;
        post: operations["create_22"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/costing/own-fleet/profiles/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get: operations["get_19"];
        put: operations["update_20"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/costing/own-fleet/profiles/{id}/active": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put: operations["setActive"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/costing/own-fleet/trips/{tripId}/quote": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get: operations["quote"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/customer-notifications": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Messages sent to customers, newest first
         * @description Filters: status, eventType, orderId, from/to (days in the company's zone).
         */
        get: operations["list_42"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/customer-notifications/orders/{orderId}/contact": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The order's notice contact and opt-out, with the destination's contact as fallback */
        get: operations["contact"];
        /** Set the order's notice phone, or record that the customer opted out */
        put: operations["saveContact"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/customer-notifications/policies/{eventType}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Configure what the customer is told for one event
         * @description Unknown {{placeholders}} are refused. Saving with enabled=true switches the notice on.
         */
        put: operations["savePolicy"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/customer-notifications/settings": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The provider, the placeholder catalogue and the policy of every event */
        get: operations["settings_2"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/customer-notifications/summary": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Messages per status over the last days (default 7) */
        get: operations["summary_8"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/customer-notifications/{id}/retry": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Put a failed message back in the queue */
        post: operations["retry_2"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/delivery-surveys/summary": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Average rating, distribution, NPS-like score and the latest comments of a period */
        get: operations["summary_7"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/document-deliveries": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Tracked documents, filtered by dispatch date, carrier and state */
        get: operations["list_41"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/document-deliveries/summary": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Totals by state and by carrier */
        get: operations["summary_6"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/document-deliveries/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** One tracked document with its history and evidence */
        get: operations["detail_2"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/document-deliveries/{id}/evidence/{evidenceId}/content": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Download a photo or signature */
        get: operations["evidence_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/document-deliveries/{id}/return": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Confirm the signed copy is back at the office */
        post: operations["confirmReturn"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/carriers": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List carriers, filtered and paginated within the selected company */
        get: operations["list_24"];
        put?: never;
        /** Create a carrier */
        post: operations["create_21"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/carriers/import": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Apply an import file in one transaction, or write nothing if any row has an issue */
        post: operations["apply_7"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/carriers/import/preview": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Validate an import file and report what applying it would do, writing nothing */
        post: operations["preview_6"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/carriers/import/template": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Download the carrier import template as .xlsx or .csv */
        get: operations["template_4"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/carriers/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get one carrier */
        get: operations["get_18"];
        /** Update a carrier */
        put: operations["update_19"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/carriers/{id}/activate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Reactivate a carrier */
        post: operations["activate_10"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/carriers/{id}/deactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Deactivate a carrier */
        post: operations["deactivate_12"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/document-policy": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Which document types are mandatory, which block when expired, and the alert window */
        get: operations["policy"];
        /** Save the alert window and the policy of the document types sent */
        put: operations["updatePolicy"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/documents": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List fleet documents with their status today, soonest expiry first */
        get: operations["list_23"];
        put?: never;
        /** Record a fleet document for a vehicle or a driver */
        post: operations["create_20"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/documents/missing": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Active vehicles and drivers without a document of a mandatory type */
        get: operations["missing"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/documents/subjects/{subjectType}/{subjectId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** One vehicle's or driver's documents, active or not, and what is wrong today */
        get: operations["subject"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/documents/summary": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The fleet's documents counted by status and by how far their expiry is */
        get: operations["summary_5"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/documents/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get one fleet document */
        get: operations["get_17"];
        /** Update a fleet document; its vehicle or driver never changes */
        put: operations["update_18"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/documents/{id}/activate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Reactivate a fleet document */
        post: operations["activate_9"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/documents/{id}/deactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Deactivate a fleet document (it stops counting, and stays on record) */
        post: operations["deactivate_11"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/drivers": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List drivers, filtered and paginated within the selected company */
        get: operations["list_22"];
        put?: never;
        /** Create a driver */
        post: operations["create_19"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/drivers/{driverId}/shifts": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** A driver's normal weekly hours, Monday first */
        get: operations["shifts"];
        /** Set a driver's hours on one day of the week */
        put: operations["setShift"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/drivers/{driverId}/shifts/{shiftId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /** Remove a driver's hours on one day */
        delete: operations["clearShift"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/drivers/{driverId}/unavailability": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The windows in which a driver cannot work, most recent first */
        get: operations["driverBlocks"];
        put?: never;
        /** Record that a driver cannot work over a window */
        post: operations["blockDriver"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/drivers/{driverId}/unavailability/{blockId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /** Remove a driver's unavailability window */
        delete: operations["releaseDriver"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/drivers/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get one driver */
        get: operations["get_16"];
        /** Update a driver */
        put: operations["update_17"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/drivers/{id}/activate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Reactivate a driver */
        post: operations["activate_8"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/drivers/{id}/deactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Deactivate a driver; the trips they already run keep them */
        post: operations["deactivate_10"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/vehicle-types": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List vehicle types, filtered and paginated within the selected company */
        get: operations["list_21"];
        put?: never;
        /** Create a vehicle type */
        post: operations["create_18"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/vehicle-types/import": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Apply an import file in one transaction, or write nothing if any row has an issue */
        post: operations["apply_6"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/vehicle-types/import/preview": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Validate an import file and report what applying it would do, writing nothing */
        post: operations["preview_5"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/vehicle-types/import/template": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Download the vehicle type import template as .xlsx or .csv */
        get: operations["template_3"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/vehicle-types/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get one vehicle type */
        get: operations["get_15"];
        /** Update a vehicle type */
        put: operations["update_16"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/vehicle-types/{id}/activate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Reactivate a vehicle type */
        post: operations["activate_7"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/vehicle-types/{id}/deactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Deactivate a vehicle type */
        post: operations["deactivate_9"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/vehicles": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List vehicles, filtered and paginated within the selected company */
        get: operations["list_20"];
        put?: never;
        /** Create a vehicle */
        post: operations["create_17"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/vehicles/import": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Apply an import file in one transaction, or write nothing if any row has an issue */
        post: operations["apply_5"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/vehicles/import/preview": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Validate an import file and report what applying it would do, writing nothing */
        post: operations["preview_4"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/vehicles/import/template": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Download the vehicle import template as .xlsx or .csv */
        get: operations["template_2"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/vehicles/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get one vehicle */
        get: operations["get_14"];
        /** Update a vehicle */
        put: operations["update_15"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/vehicles/{id}/activate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Reactivate a vehicle */
        post: operations["activate_6"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/vehicles/{id}/deactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Deactivate a vehicle */
        post: operations["deactivate_8"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/vehicles/{vehicleId}/unavailability": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The windows in which a vehicle cannot work, most recent first */
        get: operations["vehicleBlocks"];
        put?: never;
        /** Take a vehicle out of service for a window */
        post: operations["blockVehicle"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/vehicles/{vehicleId}/unavailability/{blockId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /** Put a vehicle back in service */
        delete: operations["releaseVehicle"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/work-assignments": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Every day's work planned for one operational date, with its conflicts */
        get: operations["listForDay"];
        put?: never;
        /** Open a day for one driver and vehicle, optionally with its shipments in order */
        post: operations["create_16"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/work-assignments/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** One day's work, revalidated on read so a stale sequence shows as stale */
        get: operations["get_13"];
        /** Add, remove or reorder shipments, or swap the driver or vehicle. Revalidates the whole day and un-confirms a confirmed one */
        put: operations["update_14"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/work-assignments/{id}/cancel": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Cancel the day, releasing its vehicle and driver for another */
        post: operations["cancel_4"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/fleet/work-assignments/{id}/confirm": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Confirm the day. Refused while any conflict remains, naming each one */
        post: operations["confirm_2"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/gps-connections": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List this company's GPS connections with their last poll status */
        get: operations["list_19"];
        put?: never;
        /**
         * Connect a GPS vendor account
         * @description Geotab takes credentials {database, userName, password}; Wialon {token}; a generic webhook takes none and answers its signing secret - the only time it is ever shown. 503 (feature-not-configured) when the deployment has no credential key.
         */
        post: operations["create_15"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/gps-connections/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** One GPS connection (never its credential) */
        get: operations["get_12"];
        /**
         * Edit a GPS connection
         * @description Credentials are write-only: absent or empty keys keep the stored ones.
         */
        put: operations["update_13"];
        post?: never;
        /**
         * Remove a GPS connection and its device mapping
         * @description Positions it already supplied stay; nothing new arrives from it.
         */
        delete: operations["delete"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/gps-connections/{id}/devices": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The stored device -> vehicle mapping and the vehicles to choose from */
        get: operations["devices"];
        /**
         * Replace the device -> vehicle mapping
         * @description One device per vehicle per connection. Positions of an unmapped device are dropped.
         */
        put: operations["replaceDevices"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/gps-connections/{id}/rotate-secret": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Issue a new signing secret for a generic webhook connection (shown once) */
        post: operations["rotateSecret_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/gps-connections/{id}/test": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Probar conexión: ask the vendor for the account's devices
         * @description Writes nothing. A vendor failure answers 200 with ok=false and the reason.
         */
        post: operations["test_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/incidents": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Trip exceptions and freight claims, oldest open first, with their age in days. Capped at limit per source; truncated says when there was more */
        get: operations["list_40"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integration-clients": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List the integration credentials of the selected company */
        get: operations["list_18"];
        put?: never;
        /**
         * Issue a new integration credential
         * @description The only response that ever contains the secret. It is not stored and cannot be retrieved afterwards; a lost secret is replaced by rotating.
         */
        post: operations["create_14"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integration-clients/requests": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The integration inbox: inbound deliveries received by this company
         * @description Newest first. Filter by clientId to see one partner's traffic. Carries no payload content, only what was delivered and what happened to it.
         */
        get: operations["requests"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integration-clients/scopes": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The scopes an integration credential may hold
         * @description Served from the backend so a scope added by a migration appears in the form without a frontend release. Each entry carries its group (ERP, WAREHOUSE, CARRIER, FINANCE) and whether a credential holding it must name a carrier.
         */
        get: operations["scopes"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integration-clients/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get one integration credential */
        get: operations["get_11"];
        /**
         * Rename an integration credential or change its scopes
         * @description Never changes the secret; use rotate for that.
         */
        put: operations["update_12"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integration-clients/{id}/revoke": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Revoke a credential immediately and permanently
         * @description No grace window: both the current and any superseded secret stop working at once. Revocation is terminal; issue a new credential instead of undoing it.
         */
        post: operations["revoke_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/integration-clients/{id}/rotate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Issue a new secret for an existing credential
         * @description The superseded secret keeps working for the grace window, so the partner can redeploy without a coordinated cutover. Pass graceHours=0 when the old secret may have leaked.
         */
        post: operations["rotate"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/addresses/geocode-preview": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Geocoding candidates, retrying with the AI-normalised address when the raw one is ambiguous */
        post: operations["geocodePreview_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/addresses/locations/{id}/geocode-preview": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** The same preview for a saved location (bulk geocoding's ambiguous rows); writes nothing */
        post: operations["locationGeocodePreview"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/addresses/normalize": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Split a free-text address into street, number, district, city, region and reference */
        post: operations["normalize"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/ask": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Ask a read-only question about the company's operation (AI with read-only tools) */
        post: operations["ask"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/control-tower/briefing": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Shift briefing: ranked deterministic findings, narrated by AI when enabled */
        get: operations["briefing"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/delay-risk/backtest": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Calibration: predicted against actual for a past period (at most 92 days)
         * @description Fits on the days before 'from' only and scores the stops served between 'from' and 'to'. Writes nothing.
         */
        get: operations["backtest"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/delay-risk/fit": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Refit the company's delay-risk model from its served stops, now
         * @description Bounded by tms.delay-risk.fit.lookback-days and max-observations. Replaces the company's model; audited.
         */
        post: operations["fit"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/delay-risk/trips": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Delay risk per trip and stop: probability, expected delay, band and why
         * @description The day's confirmed, ready and on-road trips (and every trip on the road when the date is today). Scored on read from the company's fitted model (HISTORY) or the deterministic rule (RULE) when history is thin. Informative only.
         */
        get: operations["trips_3"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/documents/extract": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Read a logistics document (photo or PDF) into fields for a person to confirm; saves nothing */
        post: operations["extract"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/hub": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Every AI capability for the company: where it lives, whether it is on and why, usage and budget */
        get: operations["hub"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/hub/insights": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Today's proactive insights, each family under its own read permission (no model call) */
        get: operations["insights"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/hub/proactive/scan": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Sweep for proactive AI alerts now (HIGH delay risk on the road, CRITICAL copilot findings) */
        post: operations["scan"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/hub/settings": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The hub's settings: proactive alerts and the assumptions behind «Valor generado» */
        get: operations["settings_1"];
        /** Change the proactive alerts switch and the value assumptions (audited) */
        put: operations["updateSettings_1"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/import/analyze": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Read a .xlsx/.csv export, propose a column mapping and preview every row (writes nothing)
         * @description The model sees only the column labels and at most five masked samples per column. Pass 'mapping' (JSON array of {field, column, transform, constant}) to preview an edited mapping without asking the model again. aiStatus says whether the model was used.
         */
        post: operations["analyze"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/import/commit": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Write one batch (at most 200) of confirmed rows through the owning module's services
         * @description Every row is re-checked as in the preview. Rows already present (same code, plate, document or order reference - including codes generated from the file hash and row) are skipped, so re-sending a batch creates nothing twice.
         */
        post: operations["commit"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/import/validate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Re-check rows corrected in the preview, exactly as the commit would (writes nothing) */
        post: operations["validate"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/orders/intake": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Read order drafts out of a pasted email, chat message or spreadsheet (creates nothing)
         * @description The model reads the text; masters are resolved by code then by name similarity against the company's own masters (RESOLVED / AMBIGUOUS with candidates / UNKNOWN). aiStatus other than GENERATED means no drafts. 429 when the company's daily AI budget is spent.
         */
        post: operations["intake"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/orders/intake/file": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Read order drafts out of an uploaded .txt, .eml, .csv or .xlsx (creates nothing) */
        post: operations["intakeFile"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/settings": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Whether AI assistance is on for the company, and today's usage against the budget */
        get: operations["settings"];
        /** Turn AI assistance on or off for the company */
        put: operations["updateSettings"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/settlement/discrepancies/{id}/explanation": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Explain a carrier invoice discrepancy and recommend an action (never applies it) */
        post: operations["explainDiscrepancy"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/intelligence/value": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** What TMS and its AI saved over a range, with every formula's inputs (no model call) */
        get: operations["value"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/frequencies": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List frequencies, filtered and paginated within the selected company */
        get: operations["list_17"];
        put?: never;
        /** Create a frequency with its weekly rules */
        post: operations["create_13"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/frequencies/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get one frequency, including its weekly rules */
        get: operations["get_10"];
        /** Update a frequency, transactionally replacing its weekly rules */
        put: operations["update_11"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/frequencies/{id}/activate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Reactivate a frequency */
        post: operations["activate_5"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/frequencies/{id}/deactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Deactivate a frequency */
        post: operations["deactivate_7"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/frequencies/{id}/exceptions": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List the date exceptions of a frequency */
        get: operations["listExceptions"];
        put?: never;
        /** Add a date exception (an extra service date or a blackout), optionally with its own cutoff time for that date */
        post: operations["createException"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/frequencies/{id}/exceptions/{exceptionId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /** Remove a date exception */
        delete: operations["deleteException"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/location-proposals": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Locations proposed by drivers from the field, newest first */
        get: operations["proposals_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/location-proposals/{proposalId}/approve": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Apply a driver's proposed position to the location */
        post: operations["approve_2"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/location-proposals/{proposalId}/reject": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Reject a driver's proposed position; the location stays as it is */
        post: operations["reject_4"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/locations": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List locations, filtered and paginated within the selected company */
        get: operations["list_16"];
        put?: never;
        /** Create a location, together with the origin/destination projections its roles imply */
        post: operations["create_12"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/locations/geocode-missing": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Geocode a bounded batch of locations without coordinates and report the outcome */
        post: operations["geocodeMissing"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/locations/geocode-preview": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Look up an address and return candidate coordinates; writes nothing */
        post: operations["geocodePreview"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/locations/import": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Apply an import file in one transaction, or write nothing if any row has an issue */
        post: operations["apply_4"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/locations/import/preview": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Validate an import file and report what applying it would do, writing nothing */
        post: operations["preview_3"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/locations/import/template": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Download the location import template as .xlsx or .csv */
        get: operations["template_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/locations/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get one location */
        get: operations["get_9"];
        /** Update a location and its projections */
        put: operations["update_10"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/locations/{id}/activate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Reactivate a location and its projections */
        post: operations["activate_4"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/locations/{id}/deactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Deactivate a location and its projections */
        post: operations["deactivate_6"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/locations/{id}/eligibility": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Evaluate whether a location can be serviced/dispatched on a given date */
        get: operations["eligibility"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/locations/{id}/frequencies": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List a location's service-frequency (calendar) associations */
        get: operations["listFrequencies"];
        put?: never;
        /** Associate a frequency (service calendar) with a location */
        post: operations["createFrequency"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/locations/{id}/frequencies/{associationId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Update the effective date range of a location's frequency association */
        put: operations["updateFrequency"];
        post?: never;
        /** Remove a location's frequency association */
        delete: operations["deleteFrequency"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/locations/{id}/frequencies/{associationId}/activate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Reactivate a location's frequency association */
        post: operations["activateFrequency"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/locations/{id}/frequencies/{associationId}/deactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Pause a location's frequency association without losing its date range */
        post: operations["deactivateFrequency"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/locations/{id}/geocode": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Apply a chosen geocoding candidate to a location */
        post: operations["geocode"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/locations/{id}/geofence": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Set or clear the circle around this location; null clears it */
        put: operations["setGeofence"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/material-profiles": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List material profiles, searched by code or description, within the selected company */
        get: operations["list_39"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/material-profiles/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get one material profile */
        get: operations["get_31"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/order-types": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List the company's order types */
        get: operations["list_15"];
        put?: never;
        /** Create an order type */
        post: operations["create_11"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/order-types/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Update an order type (code, name, prefix, active) */
        put: operations["update_9"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/routes": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List routes, filtered and paginated within the selected company */
        get: operations["list_14"];
        put?: never;
        /** Create a route with its ordered destination stops */
        post: operations["create_10"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/routes/optimize-stops": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Propose an AI-optimised stop order for a route being edited (nothing is saved) */
        post: operations["optimizeStops"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/routes/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get one route, including its ordered stops */
        get: operations["get_8"];
        /** Update a route, transactionally replacing its ordered stops */
        put: operations["update_8"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/routes/{id}/activate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Reactivate a route */
        post: operations["activate_3"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/routes/{id}/deactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Deactivate a route */
        post: operations["deactivate_5"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/zones": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List zones, filtered and paginated within the selected company */
        get: operations["list_13"];
        put?: never;
        /** Create a zone */
        post: operations["create_9"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/zones/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get one zone */
        get: operations["get_7"];
        /** Update a zone */
        put: operations["update_7"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/zones/{id}/activate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Reactivate a zone */
        post: operations["activate_2"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/masterdata/zones/{id}/deactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Deactivate a zone */
        post: operations["deactivate_4"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/me": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Profile, selectable companies and the permissions held in each */
        get: operations["me"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/monitoring/control-tower": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The operating day at a glance: counters, workload, open exceptions and late stops */
        get: operations["overview_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/monitoring/control-tower/trips": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The day's shipments with delay, stop progress and open exceptions per row */
        get: operations["trips_2"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/monitoring/live-fleet": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Every trip on the road with its last position, next stop, ETA and state
         * @description Bounded to IN_TRANSIT trips. A position informs and never moves a lifecycle (ADR-007).
         */
        get: operations["fleet"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/monitoring/live-fleet/{tripId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** One trip on the road: its stops, recent trail and the orders of its next stop */
        get: operations["trip_2"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/monitoring/shipment-tracking": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Dispatched shipments, newest dispatch first */
        get: operations["list_38"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/monitoring/shipment-tracking/summary": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Totals of the dispatched shipments for the filter */
        get: operations["summary_4"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/notifications": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Unread count and the latest alerts for the current company */
        get: operations["feed"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/notifications/read-all": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Mark every visible alert as read and return the refreshed feed */
        post: operations["markAllRead"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/notifications/{notificationId}/read": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Mark one alert as read and return the refreshed feed */
        post: operations["markRead_2"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/order-connectors": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List the order connectors of the selected company */
        get: operations["list_12"];
        put?: never;
        /**
         * Create an order connector
         * @description Also issues the integration credential the connector acts as. The secret in the request (shop signing secret or Odoo API key) is stored encrypted and never returned.
         */
        post: operations["create_8"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/order-connectors/order-sources/{orderId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Which connector an order came from
         * @description Empty when no connector wrote it. Names the shop and its order number, nothing else.
         */
        get: operations["sourceOfOrder"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/order-connectors/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get one order connector */
        get: operations["get_6"];
        /** Change an order connector's mapping, secret or switch */
        put: operations["update_6"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/order-connectors/{id}/disable": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Switch a connector off
         * @description A shop's webhooks are then answered 409 and retried by the shop; Odoo is not polled.
         */
        post: operations["disable"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/order-connectors/{id}/enable": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Switch a connector on */
        post: operations["enable"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/order-connectors/{id}/events": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The connector's event log, newest first */
        get: operations["events_2"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/order-connectors/{id}/events/{eventId}/retry": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Retry a FAILED event from its stored payload */
        post: operations["retry_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/order-connectors/{id}/sync": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Poll an Odoo or SAP Business One connector now
         * @description One poll, by the poller's rules.
         */
        post: operations["sync"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/order-connectors/{id}/test": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Test a connector
         * @description Odoo: logs in and counts the outgoing deliveries in the mapped states. A shop: reports whether a signed webhook has arrived.
         */
        post: operations["test"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List orders, filtered and paginated within the selected company */
        get: operations["list_9"];
        put?: never;
        /** Create an order with its lines */
        post: operations["create_7"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/import": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Apply an import file in one transaction, or write nothing if any row has an issue */
        post: operations["apply_3"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/import/preview": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Validate an import file and report what applying it would do, writing nothing */
        post: operations["preview_2"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/import/template": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Download the order import template as .xlsx or .csv */
        get: operations["template"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/redelivery-mode": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The company's redelivery mode: REOPEN or REDELIVERY_ORDER
         * @description Read by the order screens to offer «Reabrir» or «Reeditar». Set it under /admin/companies/current/order-redelivery.
         */
        get: operations["redeliveryMode"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/release": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Release several orders for planning, each judged by the single-order rule
         * @description Items are independent: 200 when every order was released, 207 when any was refused, each refusal with its eligibility and reasons. One overrideReason applies to every item that needs one.
         */
        post: operations["release_2"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/reschedule": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Reschedule several orders to one date with one reason, each by the single-order rule
         * @description Items are independent, each its own transaction: 200 when every order was rescheduled, 207 when any was refused, with one result per order.
         */
        post: operations["rescheduleAll"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/scheduling": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The Scheduling and Release board: orders with their derived eligibility
         * @description Defaults to NOT_READY and READY_FOR_PLANNING orders. routeCode (NONE for no route), eligibility and frequency are derived filters and evaluate at most 5000 matching orders.
         */
        get: operations["search_2"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/scheduling/summary": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Board totals by origin, derived route and dispatch date */
        get: operations["summary_3"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/status-counts": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Orders per status under the list's filters (status ignored), in one request */
        get: operations["statusCounts"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get one order, including its lines */
        get: operations["get_5"];
        /** Update an order while it is still editable, transactionally replacing its lines */
        put: operations["update_5"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/{id}/cancel": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Cancel an order that is not already planned or cancelled */
        post: operations["cancel_3"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/{id}/mark-ready": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Release a not-ready order for planning, judged against its eligibility (ADR-014)
         * @description BLOCKED is refused with 409 and the reasons in the problem detail. A WARNING that requires an override (CUTOFF_MISSED, FREQUENCY_OVERRIDE) needs overrideReason, else 409 with overrideRequired=true. The body is optional; ELIGIBLE orders release without one.
         */
        post: operations["markReadyForPlanning"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/{id}/redelivery": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Create a redelivery order for what a failed or partial delivery still owes («Reeditar»)
         * @description Only from DELIVERY_FAILED or PARTIALLY_DELIVERED, and not while the order has a live redelivery. The new order <root>-R<n> carries the pending quantity of each line, the unpaid cash-on-delivery balance, the same customer, destination, contact and windows, and is READY_FOR_PLANNING on the new date. Publishes ORDER_REDELIVERY_CREATED.
         */
        post: operations["createRedelivery"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/{id}/redelivery-preview": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * What «Reeditar» would create: the number, the pending lines and the cash balance
         * @description allowed=false carries the refusal, e.g. a partial delivery recorded without per-product quantities.
         */
        get: operations["redeliveryPreview"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/{id}/reopen": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Reopen an order that came back short, putting it back in the plannable pool
         * @description Only a PARTIALLY_DELIVERED or DELIVERY_FAILED order can be reopened. The order returns to READY_FOR_PLANNING for another delivery attempt and keeps the delivery records of the first.
         */
        post: operations["reopenForPlanning"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/{id}/reschedule": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Give an order a new service date with a reason («Reprogramar»)
         * @description For an order in the pool or on a trip that has not left (DRAFT, CONFIRMED or READY_FOR_DISPATCH with no warehouse dispatch): it comes off that trip in the same transaction (planning.trip:manage), and a confirmed plan announces SHIPMENT_CHANGED. The date is today or later in the company's zone and differs from the current one; OTHER needs a note. 409 when the order is on the road, closed out or cancelled, or is the only order of a confirmed trip.
         */
        post: operations["reschedule"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/{id}/reschedules": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The reschedule history of an order, newest first */
        get: operations["history"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/{id}/scheduling": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** One order's release eligibility and the reasons behind it */
        get: operations["get_30"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/{orderId}/cash-on-delivery": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The order's cash-on-delivery terms
         * @description 204 when the order has nothing to collect.
         */
        get: operations["get_4"];
        /**
         * Set or replace the amount to collect on delivery
         * @description currency (ISO 4217), amount > 0 with at most two decimals, acceptedMethods among CASH, TRANSFER, YAPE_PLIN, CHECK, CREDIT. Refused on a cancelled order.
         */
        put: operations["set_1"];
        post?: never;
        /** Remove the order's cash-on-delivery terms: nothing to collect */
        delete: operations["remove"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/{orderId}/documents": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The invoices, delivery notes and remission guides recorded for this order */
        get: operations["list_37"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/{orderId}/holds": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List an order's holds, newest first, active and lifted */
        get: operations["list_11"];
        put?: never;
        /**
         * Place a hold on an order
         * @description A blocking hold stops the order's release and planning. On an order already on a trip it unplans nothing: it blocks the trip's dispatch and raises ORDER_HOLD_ON_COMMITTED_TRIP.
         */
        post: operations["place"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/{orderId}/holds/{holdId}/release": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Lift a hold, with the reason it no longer applies */
        post: operations["release_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/{orderId}/tracking-links": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List an order's tracking links, newest first, with their state, expiry and views */
        get: operations["list_10"];
        put?: never;
        /**
         * Generate a tracking link for the order
         * @description The response is the only place the token ever appears: it is stored hashed. The link expires 30 days after creation or 7 days after the order closes, whichever is first.
         */
        post: operations["issue"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/orders/{orderId}/tracking-links/{linkId}/revoke": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Revoke a tracking link, with the reason; it stops working at once */
        post: operations["revoke"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/drivin-comparison": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Compare a Drivin route export with EBIM's plan for the same stops (writes nothing)
         * @description Reads the .xlsx/.csv export (one row per stop) with the DRIVIN_ROUTES preset or the given mapping ({"ROUTE":"Ruta",...}), measures Drivin's routes exactly as given and plans the same stops with the same vehicles through OPTIMIZED_VRP_V1, both on the same routing ruler. At most 2,000 stops; the search is capped at 60 s. useAi is accepted for symmetry with the smart importer; in v1 the DRIVIN_ROUTES preset is deterministic and the person corrects it with mapping.
         */
        post: operations["compare"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/eligible-orders": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List the orders that are ready for planning and not yet on a trip */
        get: operations["eligibleOrders"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/execution-review/findings": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The findings of the trips that left in a period (company zone, at most 92 days) */
        get: operations["findings"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/execution-review/findings/export": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The same findings as CSV (semicolon-separated, UTF-8 with BOM, at most 20 000 rows) */
        get: operations["export_5"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/execution-review/locations": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Places: where «Llegué» is really pressed, and how long the stop really takes */
        get: operations["locations"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/execution-review/summary": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Findings and minutes lost per carrier or driver over a period */
        get: operations["summary_2"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/orders/{orderId}/insertion-options": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Rank today's trips that could take an urgent order (writes nothing)
         * @description Cheapest feasible insertion into each of today's trips from the order's origin: added km and minutes, new ETA, windows at risk, capacity left and how far the truck is now. A trip on the road is offered only on condition that the goods are already on board.
         */
        post: operations["insertionOptions"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/orders/{orderId}/insertion-options/apply": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Insert an urgent order into the chosen trip
         * @description Through the trip assignment rules (origin, date, capacity, ledger, audit). 409 when the trip's version is stale, it is loaded, or it is on the road and `goodsOnBoard` is not true.
         */
        post: operations["applyInsertion"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/origin-shipment-numbering": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List the origins that number their shipments with their own prefix */
        get: operations["list_36"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/origin-shipment-numbering/{originId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Set an origin's shipment prefix; its counter carries on */
        put: operations["set"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/runs": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List planning runs, filtered and paginated within the selected company */
        get: operations["list_8"];
        put?: never;
        /** Open a manual planning run for an origin and a planning date */
        post: operations["create_6"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/runs/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get one planning run with its trips and their capacity summaries */
        get: operations["get_29"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/runs/{id}/auto-plan": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Build draft trips for a run automatically; never confirms them */
        post: operations["autoPlan"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/runs/{id}/auto-plan/comparison": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Compare planning engines on the same run, measured with one ruler (writes nothing)
         * @description `engines` is a comma-separated list; omitted, every engine. Kilometres, trips and utilisation of each proposal, and the kilometre saving against HEURISTIC_V1.
         */
        get: operations["compare_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/runs/{id}/auto-plan/preview": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Preview an automatic plan for a draft run, writing nothing
         * @description Optional `engine` selects the algorithm: HEURISTIC_V1 (default) or PLANNING_V2. Previewing both is how two proposals are compared on the same day's data.
         */
        get: operations["previewAutoPlan"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/runs/{id}/cancel": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Discard a draft plan, cancelling its trips and releasing every order back to the pool */
        post: operations["cancel_2"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/runs/{id}/confirm": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Confirm a draft plan: revalidates every trip and freezes its capacity */
        post: operations["confirm_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/runs/{id}/fleet-simulation": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Simulate the run's day with other fleets, windows or depots (writes nothing)
         * @description The current free fleet is always simulated first as the baseline. Each scenario is planned by OPTIMIZED_VRP_V1 and measured with one ruler: trips, km, hours, utilisation, late stops, estimated cost (rate cards / own-fleet profiles) and CO2 (V73 factors). Bounded by tms.planning.fleet-simulation.*; a scenario past the budget comes back TIMED_OUT.
         */
        post: operations["simulate"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/runs/{runId}/trips": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Create a trip inside a draft planning run */
        post: operations["createTrip"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trip-messages/unread": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Trips whose carrier wrote messages nobody in the office has read yet */
        get: operations["unread"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List this company's trips across planning runs - the execution board */
        get: operations["list_32"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get one trip with its assignments, stops and capacity summary */
        get: operations["get_28"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/assignments": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Assign one whole order to this trip, rejecting it if it does not fit */
        post: operations["assignOrder"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/assignments/{orderId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /** Take an order off this trip and return it to the eligible pool */
        delete: operations["removeOrder"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/assignments/{orderId}/move": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Move an order to another trip atomically; the source keeps it if the target has no room */
        post: operations["moveOrder"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/cancel": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Cancel a trip before it departs, releasing every order on it back to the eligible pool */
        post: operations["cancel_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/capacity": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get the weight/volume/pallet utilisation of one trip, computed server-side */
        get: operations["capacity"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/complete": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Close a trip that is in transit, recording when it finished */
        post: operations["complete_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/dispatch": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Send the vehicle out, recording the actual departure time */
        post: operations["dispatch_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/driver": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Name, swap or clear the trip's driver, checking licence and carrier compatibility */
        put: operations["updateDriver"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/en-route-optimization": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Propose a new order for the pending stops of a trip on the road (writes nothing)
         * @description Measured from where the vehicle is now (the stop it is at, its last fresh position, the last stop it resolved, else the origin). Stops already reached stay where they are. Never worse than the current order: `comparison.improved` is false when nothing better exists.
         */
        post: operations["proposeEnRoute"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/en-route-optimization/apply": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Apply a new order of the pending stops of a trip on the road
         * @description Re-stamps the ETAs from the vehicle's position, writes a message to the driver in the trip chat and tells the customers whose ETA moved. 409 when the trip is not in transit, its version is stale, or its pending stops changed since the proposal.
         */
        post: operations["applyEnRoute"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/eta": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Recompute the expected arrival at each stop from the routing estimates */
        post: operations["recomputeEta"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/events": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The trip's operational timeline, oldest first */
        get: operations["events_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/exceptions": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Report an operational problem on the trip or at one of its stops */
        post: operations["reportException"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/exceptions/{exceptionId}/resolve": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Close an open problem, recording what was done about it */
        post: operations["resolveException"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/ready": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Declare a confirmed trip loaded and ready for dispatch */
        post: operations["markReady"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/route": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Point the shipment at a master route as a suggestion, optionally adopting its stop order */
        put: operations["updateRoute"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/sequence-optimization": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Propose the best stop order for a trip (writes nothing)
         * @description Before/after kilometres, durations, window violations and ETAs, with the routing provenance (ROAD or ESTIMATE). Never worse than the current order: when nothing better is found, `improved` is false and the proposal is the current order.
         */
        post: operations["propose_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/sequence-optimization/apply": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Apply a reviewed stop order (optimised or manual) and recompute the ETAs
         * @description Refused with 409 once the trip has left, or when its version is not the one the proposal was computed on.
         */
        post: operations["apply_2"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/sequence-optimization/preview": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Measure a hand-drafted stop order against the current one (writes nothing) */
        post: operations["preview_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/stops": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Reorder the trip's stops; the list must be exactly the destinations it currently serves */
        put: operations["reorderStops"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/stops/{stopId}/arrive": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Record that the vehicle reached this stop */
        post: operations["arriveAtStop"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/stops/{stopId}/complete": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Record that this stop was served and the vehicle left */
        post: operations["completeStop"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/stops/{stopId}/fail": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Record that this stop was attempted and could not be served, with the reason why */
        post: operations["failStop"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/stops/{stopId}/service": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Record that loading or unloading has started at this stop */
        post: operations["startStopService"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/stops/{stopId}/skip": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Record that this stop was never attempted, with the reason why */
        post: operations["skipStop"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{id}/vehicle": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Set or swap the trip's vehicle, revalidating everything already assigned to it */
        put: operations["updateVehicle"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/deliveries/{deliveryId}/evidence": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Attach a signature, photo or document to a recorded delivery */
        post: operations["attachEvidence_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/deliveries/{deliveryId}/evidence/{evidenceId}/content": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Download one piece of delivery evidence */
        get: operations["downloadEvidence_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/documents": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The documents of every order this trip carries */
        get: operations["list_35"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/exceptions/{exceptionId}/evidence": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The videos attached to an incident of this trip */
        get: operations["list_34"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/exceptions/{exceptionId}/evidence/{evidenceId}/content": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Download one video of an incident */
        get: operations["content"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/execution-review": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * How one trip ran: GPS coverage and findings
         * @description The stored review when current, else one computed now (provisional: true).
         */
        get: operations["review"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/execution-review/recompute": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Recompute and store the review of one trip */
        post: operations["recompute"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/load-check": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The driver's load check of a trip, with its discrepancies */
        get: operations["loadCheck_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/load-check/photo": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Download the photo of the loaded vehicle */
        get: operations["loadCheckPhoto_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/messages": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The chat of a trip with its carrier, oldest first */
        get: operations["thread_1"];
        put?: never;
        /** Write to the carrier of a trip: text up to 1000 characters and/or one photo */
        post: operations["send_2"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/messages/read": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** The office read the carrier's messages on a trip; answers the chat alert */
        post: operations["markRead_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/messages/{messageId}/photo": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Download the photo of a chat message */
        get: operations["messagePhoto_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/stop-sequence-proposals": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Who chose the trip's stop order, and the driver's proposals, newest first */
        get: operations["list_33"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/stop-sequence-proposals/{proposalId}/approve": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Approve a driver's stop order: applied at once, source DRIVER, the approver recorded
         * @description 409 stop-reorder-proposal-closed, stop-reorder-not-on-road or stop-sequence-changed (the pending stops are no longer the proposed ones, or the optional version is stale).
         */
        post: operations["approve_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/stop-sequence-proposals/{proposalId}/reject": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Reject a driver's stop order with a reason the driver reads in the chat */
        post: operations["reject_3"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/stops/{stopId}/orders/{orderId}/delivery": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Record or correct what happened to one order at one stop */
        put: operations["recordDelivery"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/tenders": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Every attempt to place this shipment with a carrier, newest first
         * @description An empty list for a shipment nobody has tendered, never a 404 - that is a state, not a missing resource. A sent offer past its deadline reports EXPIRED even before TMS has written the lapse down.
         */
        get: operations["list_7"];
        put?: never;
        /**
         * Prepare an offer for this shipment's carrier
         * @description Creates it as a DRAFT: nothing is published and the carrier is told nothing until it is sent. Refused when the shipment is not confirmed, when it has already been accepted, or when an offer is already open on it.
         */
        post: operations["create_5"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/tenders/waterfall": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The tender waterfall for this shipment, if it has one
         * @description The ranked candidate list with what each carrier was quoted and what each answered - which is how a dispatcher sees who has already turned the shipment down and who is left. 404 when the shipment has never been on a waterfall.
         */
        get: operations["waterfall"];
        put?: never;
        /**
         * Rank the company's carriers for this shipment and offer it to the first
         * @description Ranks every active carrier by what it would charge - a carrier with no applicable tariff still ranks, but last, because "no price" is not "free" - stores the list, and sends the first offer. Never accepts and never dispatches.
         */
        post: operations["startWaterfall"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/tenders/waterfall/advance": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Move a lapsed offer on to the next carrier
         * @description Refused while the current offer is still live: advancing early would withdraw an offer a carrier may be about to accept. Withdraw it explicitly if that is what you mean.
         */
        post: operations["advanceWaterfall"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/tenders/waterfall/stop": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Stop the waterfall - the manual override
         * @description Withdraws the offer that is out, so a carrier cannot accept a shipment whose waterfall a planner has just stopped.
         */
        post: operations["stopWaterfall"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/tenders/{tenderId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Change the terms of an offer that has not been sent
         * @description Only while it is a DRAFT. Once a carrier has been shown an amount and a deadline, correcting them means withdrawing the offer and sending another - which is a second attempt, and is recorded as one.
         */
        put: operations["updateTerms"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/tenders/{tenderId}/accept": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Record that the carrier accepted
         * @description For the answer that arrived by phone or mail; the response is stamped OPERATOR so it is never mistaken for the carrier's own signature. At most one accepted tender exists per shipment, ever.
         */
        post: operations["accept"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/tenders/{tenderId}/reject": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Record that the carrier declined, and why
         * @description notes are required: the reason is what the planner needs in order to decide what to do next. The rejection is kept - a later attempt does not erase it.
         */
        post: operations["reject_2"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/tenders/{tenderId}/send": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Send the offer to the carrier
         * @description Freezes the terms and publishes TENDER_SENT to the outbox, which is how an integrated carrier learns there is something to answer. Sending an offer that is already sent returns it unchanged.
         */
        post: operations["send_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/tenders/{tenderId}/withdraw": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Pull the offer back, with a reason
         * @description Publishes TENDER_CANCELLED when the offer had actually gone out. Withdrawing an offer that was still a draft tells nobody anything, because nobody was told about it in the first place.
         */
        post: operations["withdraw"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/warehouse": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** How the trip departed and what the warehouse reported: dispatch documents, plan versus dispatched, and milestones */
        get: operations["get_27"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/planning/trips/{tripId}/warehouse/documents/{documentId}/raw": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** A dispatch document exactly as the warehouse sent it */
        get: operations["raw"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/cash-summary": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * «Mi caja»: what I collected on one day's trips, per currency and method, and what is still to collect and to hand in
         * @description A driver sees their own trips; a carrier operator every trip of the carrier. date defaults to today in the company's zone.
         */
        get: operations["summary_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/devices": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Register (or refresh) this phone for push notifications */
        post: operations["register"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/devices/{deviceId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /** Unregister this phone from push notifications (logout) */
        delete: operations["unregister"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/invoices": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** My carrier's invoices and notes, newest first */
        get: operations["list_31"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/invoices/{invoiceId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** One of my carrier's invoices: lines, payments, withholdings and, if refused, why */
        get: operations["detail_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** My carrier's dispatched trips, newest first */
        get: operations["list_30"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** One trip: its stops and the documents to report at each */
        get: operations["detail"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/assist/classify-problem": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Suggest the category, a clean description and the urgency of a problem the driver told
         * @description context INCIDENT | STOP_FAILURE | DELIVERY picks the catalogue. Writes nothing: the driver confirms and submits through the ordinary portal action. aiStatus other than GENERATED means no suggestion. 404 for a trip or stop that is not this carrier's; 429 when the daily AI budget is spent.
         */
        post: operations["classifyProblem"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/documents/{documentId}/evidence/{evidenceId}/content": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Download a photo or signature of a document on my trip */
        get: operations["evidence"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/documents/{documentId}/report": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Report the delivery of a document */
        post: operations["report"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/incidents": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Report an incident on my trip or one of its stops, with a video */
        post: operations["reportIncident"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/load-check": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Whether my company asks for a load check, and the check of this trip if done */
        get: operations["loadCheck"];
        put?: never;
        /** Confirm the load of my trip before the first stop, with any discrepancies */
        post: operations["submitLoadCheck"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/load-check/photo": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Download the photo of the loaded vehicle */
        get: operations["loadCheckPhoto"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/location-proposals": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The position proposals made on my trip and how the office decided them */
        get: operations["proposals"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/messages": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The chat of my trip with the office, oldest first */
        get: operations["thread"];
        put?: never;
        /** Write to the office about my trip: text up to 1000 characters and/or one photo */
        post: operations["send"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/messages/read": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** I read the office's messages on my trip */
        post: operations["markRead"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/messages/{messageId}/photo": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Download the photo of a chat message on my trip */
        get: operations["messagePhoto"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/positions": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Share my phone's position while my trip is on the road
         * @description Only while the trip is IN_TRANSIT (409 otherwise). Points inside the sampling interval, replays and imprecise fixes are skipped, never refused.
         */
        post: operations["reportPositions"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/route": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * My trip on a map: origin, stops, ETAs, legs, last position and (with a road provider) the street line
         * @description geometry is an encoded polyline6 only when a road provider (OSRM) drew it; null otherwise - draw straight lines and say so. reorder says whether the pending stops may be reordered now.
         */
        get: operations["route"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/start": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Start (dispatch) my trip
         * @description Only for a CONFIRMED or READY_FOR_DISPATCH trip with vehicle and driver. 409 dispatch-requires-external-confirmation in EXTERNAL_REQUIRED, 409 driver-start-disabled when the company does not allow it, 409 conflict when the REQUIRED load check is missing or an office dispatch check fails.
         */
        post: operations["start"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/stop-sequence": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Save the new order of my pending stops (FREE) or propose it to the office (APPROVAL)
         * @description Requires Idempotency-Key and tripVersion. Only while the trip is IN_TRANSIT. outcome APPLIED, PROPOSED or REPLAYED, with the route as it is now.
         */
        put: operations["reorder"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/stop-sequence/preview": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * What a new order of my pending stops would do: km, minutes, windows before and after
         * @description Writes nothing. 409 stop-reorder-disabled, stop-reorder-not-on-road or stop-sequence-changed; 400 when stopIds repeat a stop or name one that is not on the trip.
         */
        post: operations["preview"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/stops/{stopId}/arrive": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * I arrived at a stop of my trip
         * @description Optionally with the phone's latitude and longitude (both or neither), kept on the timeline entry for the office to read. A position never refuses or confirms an arrival.
         */
        post: operations["arrive"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/stops/{stopId}/collection-tasks/{taskId}/collections": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Record a payment of a collection task (a debt without a delivery) at a stop of my trip
         * @description method CASH|TRANSFER|YAPE_PLIN|CHECK, amount > 0 in the task's currency, optional reference and voucher photo; Idempotency-Key required. 409 cod-feature-disabled when the company does not collect without a delivery; 409 when the stop was not reached or the amount is above what the task still asks; 404 when the task is not on this stop of this trip.
         */
        post: operations["collectTask"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/stops/{stopId}/complete": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** I finished a stop of my trip and left */
        post: operations["complete"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/stops/{stopId}/fail": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** I could not serve a stop of my trip, with the reason and a video */
        post: operations["fail"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/stops/{stopId}/location-proposal": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Propose where this stop's customer really is, from the phone's position
         * @description Kept as a proposal: the office reviews it, and only an approval changes the location.
         */
        post: operations["propose"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/stops/{stopId}/orders/{orderId}/collections": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Record a payment collected on delivery for an order of my trip
         * @description method CASH|TRANSFER|YAPE_PLIN|CHECK|CREDIT, amount > 0 in the order's currency, optional reference and voucher photo. Refused when the order has nothing to collect, was not handed over, or would be collected above its amount.
         */
        post: operations["collect"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/stops/{stopId}/orders/{orderId}/delivery": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Record what happened to one order at a stop of my trip */
        post: operations["recordDelivery_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/portal/trips/{tripId}/stops/{stopId}/service": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** I started unloading at a stop of my trip */
        post: operations["startService"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/public/tracking/widget/{widgetKey}/lookup": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Look an order up from the tracking widget on the shipper's website
         * @description No authentication: the widget key is public, the order number and the last four digits of the consignee's phone are the proof. Every refusal is 404. Rate limited per client address and per widget key (429 with Retry-After); an order locks after repeated wrong digits.
         */
        post: operations["widgetLookup"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/public/tracking/{token}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * What a customer sees through a tracking link
         * @description No authentication: the token is the credential. Unknown, malformed, expired and revoked links all answer the same 404. Rate limited per client address (429 with Retry-After).
         */
        get: operations["view_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/public/tracking/{token}/proof-of-delivery": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Download the delivery receipt (PDF) of the order behind a tracking link
         * @description No authentication: the token is the credential. 404 for an unknown, expired or revoked link and for an order not delivered yet. Rate limited per client address (429).
         */
        get: operations["proofOfDelivery"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/public/tracking/{token}/survey": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Rate the delivery of the order behind a tracking link
         * @description No authentication: the token is the credential. One rating (1-5) and an optional comment (max 500) per order; a repeat answers 200 with what is on file. Every refusal is 404. Rate limited per client address (429 with Retry-After).
         */
        post: operations["survey"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/rates/rate-cards": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List rate cards, filtered and paginated within the selected company */
        get: operations["list_6"];
        put?: never;
        /** Create a rate card */
        post: operations["create_4"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/rates/rate-cards/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get one rate card */
        get: operations["get_3"];
        /** Update a rate card; its carrier cannot be changed */
        put: operations["update_4"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/rates/rate-cards/{id}/activate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Bring a rate card back into force, re-checking that nothing overlaps it */
        post: operations["activate_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/rates/rate-cards/{id}/deactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Take a rate card out of force */
        post: operations["deactivate_3"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/rates/trips/{tripId}/cost": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The estimated and actual cost of a shipment, with the lines behind the estimate */
        get: operations["get_26"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/rates/trips/{tripId}/cost/actual": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Record or correct what the carrier actually charged */
        put: operations["recordActual"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/rates/trips/{tripId}/cost/close": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Settle the cost; nothing may change it afterwards until it is reopened */
        post: operations["close_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/rates/trips/{tripId}/cost/estimate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Price the shipment against the rate card in force on its planning date */
        post: operations["estimate"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/rates/trips/{tripId}/cost/reopen": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Make a settled cost writable again, audited as its own action */
        post: operations["reopen"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reporting/carrier-scorecard": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Performance of each carrier over a range of operating days */
        get: operations["report_5"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reporting/carrier-scorecard/export": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Download the carrier scorecard as CSV */
        get: operations["export_4"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reporting/carrier-scorecard/trips": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The trips of one carrier (or of the own fleet) in the range */
        get: operations["trips_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reporting/driver-scorecard": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Ranking of drivers, and their carriers, over a range of operating days */
        get: operations["report_4"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reporting/driver-scorecard/trips": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The trips one driver's row was counted from */
        get: operations["trips"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reporting/kpis": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Operational and commercial indicators over a range of operating days */
        get: operations["report_3"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/reporting/kpis/export": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Download the daily indicator table as CSV */
        get: operations["export_3"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/accruals": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Accruals, filtered by service period (YYYY-MM), carrier, currency and status */
        get: operations["list_29"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/accruals/aging": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Open balance at a date by carrier and currency, in 0-30/31-60/61-90/>90 day buckets */
        get: operations["aging_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/accruals/journal": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The accrual journal of a period (YYYY-MM) with the mapped GL accounts, as JSON or CSV */
        get: operations["journal"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/accruals/sweep": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Accrue now: run the sweep for this company over a date range (at most one year) */
        post: operations["sweep"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/accruals/unaccrued": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Executed trips in a date range with no accrual, and why (own fleet is not listed) */
        get: operations["unaccrued"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/accruals/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** One accrual with its movements; the movements sum to its balance */
        get: operations["get_25"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/accruals/{id}/reverse": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Reverse an open accrual, or close the remainder of a partially settled one. Reason required */
        post: operations["reverse"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/claims": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The company's freight claims, newest first, filtered by status, carrier, type, trip and period */
        get: operations["list_5"];
        put?: never;
        /** Open a claim against the carrier of a trip. The carrier is the trip's, never sent */
        post: operations["open"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/claims/draft": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** What a new claim would say, from a trip, one of its deliveries or one of its exceptions. Writes nothing */
        get: operations["draft"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/claims/overview": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Active claims by status and currency, and how old they are */
        get: operations["overview"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/claims/penalty-suggestions": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Accepted claims an invoice of this carrier could deduct as PENALTY lines. A proposal: nothing is applied until the invoice is saved with the line */
        get: operations["penaltySuggestions"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/claims/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** One claim with its lines, evidence, the penalties that recover it and what can be done next */
        get: operations["get_2"];
        /** Correct an OPEN claim: its type, date, description, amount and lines */
        put: operations["update_3"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/claims/{id}/cancel": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Withdraw a claim before a decision, saying why */
        post: operations["cancel"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/claims/{id}/close": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** File a decided claim; an accepted one names the invoice or credit note that recovered it */
        post: operations["close"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/claims/{id}/decision": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Accept, partially accept or reject a claim in review. Whoever opened it cannot accept it */
        post: operations["decide"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/claims/{id}/evidence": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Attach a photo or document to a claim. Needs a configured evidence store (503 otherwise) */
        post: operations["attachEvidence"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/claims/{id}/evidence/{evidenceId}/content": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Download one piece of claim evidence */
        get: operations["downloadEvidence"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/claims/{id}/submit": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Send an OPEN claim for review. From here on it is frozen until decided */
        post: operations["submit"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/cost-allocation/trips/{tripId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** A trip's current allocation to its orders and every earlier version */
        get: operations["trip_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/cost-allocation/trips/{tripId}/recalculate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Recalculate: a new version that supersedes the current one, never overwriting it */
        post: operations["recalculate"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/cost-allocation/trips/{tripId}/versions/{version}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** One version of a trip's allocation, with its rows */
        get: operations["version"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/cost-to-serve": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Cost per customer, destination or route: cost, per kg, per m3, per order; no margin */
        get: operations["report_2"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/cost-to-serve/export": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The cost-to-serve report as CSV or JSON */
        get: operations["export_2"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/emissions": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** kg CO2e of a period by customer, destination or route, with the trips that have no figure counted */
        get: operations["report_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/emissions/export": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The carbon footprint report as CSV or JSON */
        get: operations["export_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/emissions/trips/{tripId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** One trip's kg CO2e and its split between its orders on the cost-allocation basis */
        get: operations["trip"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/fiscal-settings": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The company's tax regime: VAT, document kinds and numbering, tax id, withholdings */
        get: operations["get_1"];
        /** Replace the company's fiscal country, VAT rates and withholding overrides */
        put: operations["replace"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/gl-mappings": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The GL account mappings of the company */
        get: operations["list_4"];
        put?: never;
        /** Map a concept to an account for the company, an origin or a route. One active per scope */
        post: operations["create_3"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/gl-mappings/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Change the account or cost center of an active mapping */
        put: operations["update_2"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/gl-mappings/{id}/deactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Retire a mapping. Kept for past exports; the next most general scope applies */
        post: operations["deactivate_2"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/invoices": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The freight audit queue: what was billed, what was expected, and the difference */
        get: operations["list_3"];
        put?: never;
        /** Record an invoice a carrier has sent */
        post: operations["receive_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/invoices/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** One invoice with its lines, its match, every difference and the decisions taken */
        get: operations["get_24"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/invoices/{id}/approve": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Authorise the obligation. Refused while any difference is unresolved */
        post: operations["approve"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/invoices/{id}/discrepancies/{discrepancyId}/resolve": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Accept or reject one difference, with a note */
        post: operations["resolveDiscrepancy"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/invoices/{id}/export": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Export the approved obligation for accounting. Repeating it returns the same export */
        post: operations["export"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/invoices/{id}/match": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Compare the invoice with expected and actual cost, and record the verdict */
        post: operations["match"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/invoices/{id}/reject": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Refuse the invoice. A reason is required - the carrier has to be able to answer it */
        post: operations["reject_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/invoices/{id}/review": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Take a disputed invoice into review */
        post: operations["beginReview"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/payables/aging": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** What is owed to carriers, by days past due, per currency and per carrier */
        get: operations["aging"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/payables/due": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Open payables due within the next days, overdue ones included, by due date */
        get: operations["due"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/payables/payment-requests": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Payments keyed by a person and waiting for a second person */
        get: operations["pendingRequests"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/payables/summary": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The Control Tower card: overdue and soon-due payables per currency, pending confirmations */
        get: operations["summary"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/payables/{invoiceId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** One invoice as a payable: due date, balance, payments and pending confirmations */
        get: operations["get_23"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/payables/{invoiceId}/hold": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Stop the payment of an invoice, with a reason */
        post: operations["hold"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/payables/{invoiceId}/payment-requests": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Key a payment the ERP made; a different person must confirm it
         * @description 422 payment-exceeds-balance or payment-currency-mismatch; 409 before the export, on a note, or with a reference already used.
         */
        post: operations["requestPayment"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/payables/{invoiceId}/payment-requests/{requestId}/confirm": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Confirm a payment somebody else keyed. Refused to the person who keyed it */
        post: operations["confirm"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/payables/{invoiceId}/payment-requests/{requestId}/reject": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Refuse a keyed payment, with a reason */
        post: operations["reject"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/payables/{invoiceId}/release": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Lift a hold, with a reason */
        post: operations["release"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/payables/{invoiceId}/schedule": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Plan the payment of an exported invoice for a date */
        post: operations["schedule"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/tolerance-policies": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The tolerance policies: the company default and any per-carrier ones */
        get: operations["list_2"];
        put?: never;
        /** Create the company default (no carrierId) or a carrier's policy. One active per scope */
        post: operations["create_2"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/tolerance-policies/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Change the bounds of an active policy. Matches already computed keep their snapshot */
        put: operations["update_1"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/settlement/tolerance-policies/{id}/deactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Retire a policy. Matching falls back to the company default, or to no tolerance */
        post: operations["deactivate_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/system/info": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Service name, version, deployed commit, active profiles and server time */
        get: operations["info"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/tracking-widget": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The company's tracking widget: on/off, key, allowed origins, colour */
        get: operations["view"];
        /**
         * Configure the tracking widget
         * @description Origins are https://host[:port] (http only for localhost), at most 20, no wildcards. The first save creates the widget and its public key.
         */
        put: operations["save"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/tracking-widget/rotate-key": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Give the widget a new key; snippets with the old one stop working */
        post: operations["rotateKey"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/tracking/trips/{tripId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Where this shipment is, and where it has been recently
         * @description Answers for a trip in any status. When nothing has been reported, the document still says whether this deployment has a feed at all - which is a different situation from a feed that has said nothing.
         */
        get: operations["get_22"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List the webhook subscriptions of the selected company */
        get: operations["list_1"];
        put?: never;
        /**
         * Subscribe an endpoint to selected events
         * @description The only response that ever contains the signing secret. It is not recoverable afterwards; a lost secret is replaced by rotating. Answers 503 (feature-not-configured) when the deployment has no webhook signing key.
         */
        post: operations["create_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/deliveries": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The delivery log: what was pushed out of this company, and what came back
         * @description Newest first. Filter by subscriptionId or by status. Carries no payload; read one delivery for that.
         */
        get: operations["deliveries"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/deliveries/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One delivery, with the exact bytes sent and every attempt made
         * @description The screen a "you never sent us that" conversation is settled from.
         */
        get: operations["delivery"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/deliveries/{id}/retry": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Queue a failed delivery to be attempted again
         * @description For a delivery that was given up on and whose receiver has since been fixed. A delivery that is still queued is refused - it is already going to be retried - and so is one the endpoint already accepted, because re-sending it would deliver the same event twice to a receiver that may not deduplicate.
         */
        post: operations["retry"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/event-types": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The event types a subscription may select
         * @description Served from the backend so a type added by a migration appears in the form without a frontend release. The same vocabulary as the polling change feed.
         */
        get: operations["eventTypes"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/health": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Whether integrations are working: the outbound queue, and inbound requests over 24h */
        get: operations["health_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get one webhook subscription */
        get: operations["get"];
        /**
         * Rename a subscription, re-point it, or change which events it receives
         * @description Never changes the secret and never switches the endpoint on or off; those are their own operations, so a save from a stale screen cannot silently undo a suspension.
         */
        put: operations["update"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/{id}/activate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Switch a subscription back on
         * @description Clears the failure streak and any automatic suspension, and releases whatever queued deliveries built up while it was off.
         */
        post: operations["activate"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/{id}/deactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Pause a subscription
         * @description Stops deliveries being sent. Nothing is discarded: events keep queueing and are released when the subscription is switched back on.
         */
        post: operations["deactivate"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/webhooks/{id}/rotate-secret": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Issue a new signing secret
         * @description Effective immediately and without a grace window: TMS produces these signatures rather than verifying them, so sending two would mean the receiver had to accept either. Accept both secrets on your side while you redeploy.
         */
        post: operations["rotateSecret"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/collection-tasks": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Create, update or cancel one collection task (COLLECTION_TASK_UPSERT)
         * @description Upsert by externalSource + externalReference: 201 CREATED, 200 UPDATED or UNCHANGED. 409 cod-feature-disabled when the company does not collect without a delivery; 409 when the currency changes or the amount drops below what was collected; 400 unknown destination.
         */
        post: operations["upsert_4"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/connectors/{connectorId}/jumpseller": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Jumpseller order webhook
         * @description Events order_created, order_updated, order_paid, order_canceled. Verified with Jumpseller-Hmac-Sha256 (base64 HMAC-SHA256 of the body under the store's hooks token).
         */
        post: operations["jumpseller"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/connectors/{connectorId}/shopify": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Shopify order webhook
         * @description Topics orders/create, orders/updated, orders/cancelled. Verified with X-Shopify-Hmac-Sha256.
         */
        post: operations["shopify"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/connectors/{connectorId}/tiendanube": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Tiendanube / Nuvemshop order webhook
         * @description Events order/created, order/updated, order/paid, order/cancelled (in the body). Verified with x-linkedstore-hmac-sha256 (HMAC-SHA256 of the body under the app secret); the order is then read from the Tiendanube API.
         */
        post: operations["tiendanube"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/connectors/{connectorId}/woocommerce": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * WooCommerce order webhook
         * @description Topics order.created, order.updated, order.deleted. Verified with X-WC-Webhook-Signature.
         */
        post: operations["woocommerce"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/dispatch-confirmations": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Report a dispatch document (DISPATCH_CONFIRMED)
         * @description 201 on first receipt, 200 on a repeat (UNCHANGED) or an older revision (STALE). The outcome says what TMS did: APPLIED, RECONCILED, UNAPPLIED or RECORDED_UNMATCHED. Business idempotency is (sourceSystem, dispatchReference, revision); the same revision with other content is 409. Body limit 2 MB (413).
         */
        post: operations["dispatch"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/gps/{connectionId}/positions": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Push vehicle positions from a GPS vendor
         * @description Signed: X-TMS-Signature: t=<unix seconds>,v1=<hex HMAC-SHA-256 of "<t>.<body>" with the connection's secret>. Body: {"positions":[{deviceId, recordedAt, latitude, longitude, speedKph?, headingDegrees?}]} or the vendor's own document read through the connection's field mapping. Answers what became of each position; positions of unmapped devices and of vehicles not on a trip are dropped, never stored. A position never moves a stop or a trip.
         */
        post: operations["positions_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/locations": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Create or update one location
         * @description 201 when the location did not exist, 200 when it did. Identity is (externalSystem, externalReference) when present, otherwise code.
         */
        post: operations["upsert_3"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/locations/batch": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Create or update many locations
         * @description Items are independent: 200 when every item landed, 207 when any was refused, with a per-item reason at the index it was sent.
         */
        post: operations["batch_2"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/logistics-documents": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Create or replace a document by (sourceSystem, documentType, documentNumber)
         * @description 201 when created, 200 when updated or unchanged. Orders are matched exactly by (externalSource, externalReference); an order not yet known is reported and linked by a later re-send. Nothing here moves an order, a trip or a delivery. The optional fiscal fields (fiscalCountry, authorizationNumber, transport dates, carrier, plate, recipients) are stored as received: TMS never issues or validates a document with the SRI or SUNAT (ADR-028); with fiscalCountry EC only the shape of the number and the 49-digit clave de acceso is checked.
         */
        post: operations["upsert_2"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/material-profiles/batch": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Create or update up to 500 material profiles (MATERIAL_PROFILE_BATCH)
         * @description Not atomic: each item stands alone. 200 when no item was INVALID, 207 otherwise, with the outcome of every item at the index it was sent.
         */
        post: operations["batch_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/material-profiles/{materialCode}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Create or update one material profile (MATERIAL_PROFILE_UPSERT)
         * @description 201 CREATED, 200 UPDATED / UNCHANGED / STALE. An absent field keeps the stored value, an explicit null clears it. A sourceUpdatedAt older than the stored one is STALE and changes nothing.
         */
        put: operations["upsert"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/orders": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The order feed by status and updatedSince
         * @description Defaults to CANCELLED. Ordered oldest-touched first (updatedAt, then id) so a partner can page a reconciliation deterministically.
         */
        get: operations["search"];
        put?: never;
        /**
         * Create or update one transport order
         * @description Identity is (externalSource, externalReference), which is mandatory. 201 when the order did not exist, 200 when it did. An order that is already PLANNED or CANCELLED is refused with 409.
         */
        post: operations["upsert_1"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/orders/batch": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Create or update many transport orders
         * @description Items are independent: 200 when every item landed, 207 when any was refused, with a per-item reason at the index it was sent.
         */
        post: operations["batch"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/orders/{orderNumber}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One transport order: its key, status and cancellation (WAREHOUSE_EXECUTION_V1 7.4)
         * @description What a warehouse reads after an ORDER_CANCELLED webhook. 404 for another company's order exactly as for an unknown one.
         */
        get: operations["find_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/payable-payments": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Report one payment of a carrier invoice (PAYABLE_PAYMENT)
         * @description 201 RECORDED, 200 DUPLICATE (same paymentReference and figures). 404 unknown invoice; 409 not exported yet, a credit/debit note, or the reference already used with other figures; 422 payment-exceeds-balance or payment-currency-mismatch.
         */
        post: operations["record"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/ping": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Verify the credential and report what it may do
         * @description Writes nothing. Use it to confirm connectivity, the credential and the company binding before sending real data.
         */
        get: operations["ping"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/shipments": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * List confirmed/cancelled shipments
         * @description Defaults to CONFIRMED only. Ordered oldest-touched first so a partner can page through a full backfill deterministically; updatedSince is the usual incremental filter afterwards.
         */
        get: operations["search_1"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/shipments/events": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The shipment change feed
         * @description Cheap watermark polling: GET .../events?updatedSince=<lastSeen>, then fetch full detail only for the shipment numbers that changed.
         */
        get: operations["events"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/shipments/{shipmentNumber}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * One shipment with its ordered stops and assigned orders
         * @description 404 for a draft trip exactly as for one that does not exist at all - a plan that might still change is never exposed.
         */
        get: operations["find"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/tenders": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * The offers this carrier is holding
         * @description Only the ones still answerable, oldest first. An offer whose deadline has passed is absent rather than listed as expired: this is a work queue, and an offer that can no longer be accepted is not work. Not paginated - the result is bounded by what one carrier has outstanding right now.
         */
        get: operations["openOffers"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/tenders/{shipmentNumber}/response": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Accept or reject the offer on one shipment
         * @description reason is required to reject. Re-sending the same decision for the offer still outstanding returns the answer already recorded; sending the opposite decision is refused with 409, because reversing a commitment is not a retry. Answering after the deadline is 409 as well. Echo back the offer's attempt: a shipment can be offered to the same carrier twice, and without it a late redelivery of an older answer lands on the newer offer.
         */
        post: operations["respond"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/tracking/positions": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Report where vehicles are
         * @description Positions are attached to shipments by shipment number - never by a TMS uuid. Items are independent: 200 when every one was accepted, 207 when any was refused, with a reason at the index it was sent. An accepted position is not necessarily a stored one: TMS keeps at most one point per configured interval per (shipment, feed) and reports the rest as THINNED, which is a success. Re-sending a position this feed already reported for the same shipment and instant is a no-op.
         */
        post: operations["positions"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/warehouse-milestones": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Report warehouse milestones (WAREHOUSE_MILESTONE)
         * @description Up to 200 per request: LOADING_STARTED, LOAD_READY, LOAD_CANCELLED. Informative - a milestone never moves a trip. 200 when every item was accepted, 207 when any was INVALID. Idempotent per eventId (DUPLICATE).
         */
        post: operations["milestones"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/integration/v1/warehouse-order-events": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Report warehouse order cancellations and short closes (WAREHOUSE_ORDER_EVENT)
         * @description Up to 200 per request: ORDER_CANCELLED places a blocking hold WAREHOUSE_CANCELLED, ORDER_SHORT_CLOSED a non-blocking WAREHOUSE_SHORT_CLOSED. Never cancels an order. Results HOLD_PLACED, ALREADY_HELD, NOTED, ORDER_CLOSED, UNKNOWN_ORDER, DUPLICATE (per eventId) or INVALID; 200, or 207 when any item is INVALID.
         */
        post: operations["receive"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/internal/platform-provisioning/entitlements/manifest": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get: operations["manifest"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/internal/platform-provisioning/health": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get: operations["health"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/internal/platform-provisioning/tenants": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get: operations["list"];
        put?: never;
        post: operations["create"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/internal/platform-provisioning/tenants/{controlPlaneTenantId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get: operations["status"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/internal/platform-provisioning/tenants/{controlPlaneTenantId}/entitlements": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get: operations["applied_1"];
        put: operations["apply_1"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/internal/platform-provisioning/tenants/{controlPlaneTenantId}/lifecycle": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get: operations["applied"];
        put: operations["apply"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/internal/platform-provisioning/tenants/{controlPlaneTenantId}/link": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put: operations["link"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
}
export type webhooks = Record<string, never>;
export interface components {
    schemas: {
        AccrualAgingView: {
            /** Format: date */
            asOf: string;
            rows: components["schemas"]["AccrualAgingViewRow"][];
        };
        AccrualAgingViewRow: {
            /** Format: uuid */
            carrierId: string | null;
            carrierName: string | null;
            currency: string;
            /** Format: int64 */
            accruals: number;
            days0To30: number;
            days31To60: number;
            days61To90: number;
            over90: number;
            total: number;
        };
        AccrualEntryView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            entryType: "ACCRUE" | "ADJUST" | "CONSUME" | "REVERSE";
            amount: number;
            /** Format: date */
            period: string;
            /** @enum {string} */
            sourceType: "TRIP_DISPATCHED" | "TRIP_COMPLETED" | "TRIP_COST_ACTUAL" | "INVOICE_APPROVED" | "MANUAL";
            sourceKey: string;
            /** Format: uuid */
            carrierInvoiceId: string | null;
            reason: string | null;
            /** Format: uuid */
            createdBy: string | null;
            /** Format: date-time */
            createdAt: string;
        };
        AccrualJournalView: {
            period: string;
            rows: components["schemas"]["AccrualJournalViewRow"][];
            warnings: string[];
        };
        AccrualJournalViewRow: {
            /** Format: uuid */
            entryId: string;
            /** Format: date */
            entryDate: string;
            /** @enum {string} */
            entryType: "ACCRUE" | "ADJUST" | "CONSUME" | "REVERSE";
            /** @enum {string} */
            sourceType: "TRIP_DISPATCHED" | "TRIP_COMPLETED" | "TRIP_COST_ACTUAL" | "INVOICE_APPROVED" | "MANUAL";
            sourceKey: string;
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string | null;
            carrierCode: string | null;
            carrierName: string | null;
            invoiceNumber: string | null;
            currency: string;
            amount: number;
            /** @enum {string} */
            debitConcept: "FREIGHT_EXPENSE" | "FREIGHT_ACCRUAL" | "VAT_CREDIT" | "WITHHOLDING_PAYABLE" | "CARRIER_PAYABLE";
            debitAccount: string | null;
            debitCostCenter: string | null;
            /** @enum {string} */
            creditConcept: "FREIGHT_EXPENSE" | "FREIGHT_ACCRUAL" | "VAT_CREDIT" | "WITHHOLDING_PAYABLE" | "CARRIER_PAYABLE";
            creditAccount: string | null;
            creditCostCenter: string | null;
            reason: string | null;
        };
        AccrualReverseRequest: {
            reason: string;
        };
        AccrualSummaryView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string | null;
            /** Format: uuid */
            carrierId: string | null;
            carrierName: string | null;
            currency: string;
            /** @enum {string} */
            status: "OPEN" | "PARTIALLY_SETTLED" | "SETTLED" | "REVERSED";
            /** @enum {string} */
            basis: "ESTIMATED" | "ACTUAL";
            /** Format: date */
            serviceDate: string;
            accruedAmount: number;
            consumedAmount: number;
            reversedAmount: number;
            balance: number;
            /** Format: date-time */
            createdAt: string;
        };
        AccrualSweepResult: {
            /** Format: int32 */
            created: number;
            /** Format: int32 */
            adjusted: number;
            /** Format: int32 */
            consumed: number;
            /** Format: int32 */
            unaccrued: number;
            /** Format: int32 */
            failed: number;
        };
        AccrualView: {
            summary: components["schemas"]["AccrualSummaryView"];
            entries: components["schemas"]["AccrualEntryView"][];
        };
        ActualCostRequest: {
            amount: number;
            currency?: string;
            reference?: string;
            notes?: string;
        };
        AddressNormalizationView: {
            /** @enum {string} */
            aiStatus?: "GENERATED" | "INSTALLATION_DISABLED" | "NOT_CONFIGURED" | "FEATURE_DISABLED" | "COMPANY_DISABLED" | "BUDGET_EXHAUSTED" | "REFUSED" | "TRUNCATED" | "FAILED" | "NOTHING_TO_NARRATE";
            aiModel?: string;
            aiCached?: boolean;
            original?: string;
            street?: string;
            number?: string;
            district?: string;
            city?: string;
            region?: string;
            country?: string;
            reference?: string;
            normalizedLine?: string;
            /** Format: double */
            confidence?: number;
        };
        AdministeredUserFilter: {
            search?: string;
            active?: boolean;
        };
        AdministeredUserView: {
            /** Format: uuid */
            membershipId: string;
            /** Format: uuid */
            appUserId: string;
            email: string;
            fullName: string;
            userActive: boolean;
            membershipActive: boolean;
            organizationWide: boolean;
            roleCodes: string[];
            /** Format: date-time */
            createdAt: string;
            /** Format: uuid */
            carrierId: string | null;
            carrierName: string | null;
            accountLinked: boolean;
            /** Format: uuid */
            driverId: string | null;
            driverName: string | null;
        };
        AiGeocodePreviewView: {
            /** Format: uuid */
            locationId?: string;
            normalization?: components["schemas"]["AddressNormalizationView"];
            preview?: components["schemas"]["GeocodePreviewView"];
            usedNormalized?: boolean;
            /** @enum {string} */
            rawStatus?: "FOUND" | "NOT_FOUND" | "UNAVAILABLE";
            /** @enum {string} */
            rawOutcome?: "GEOCODED" | "AMBIGUOUS" | "FAILED";
            /** @enum {string} */
            outcome?: "GEOCODED" | "AMBIGUOUS" | "FAILED";
            /** @enum {string} */
            reason?: "MATCHED" | "PROVIDER_UNAVAILABLE" | "NOT_FOUND" | "NO_ADDRESS" | "LOW_PRECISION" | "MULTIPLE_MATCHES";
        };
        AiHubSettings: {
            proactiveAlerts?: boolean;
            assumptions?: components["schemas"]["AiValueAssumptions"];
        };
        AiHubSettingsRequest: {
            proactiveAlerts?: boolean;
            assumptions?: components["schemas"]["AiValueAssumptions"];
        };
        AiHubView: {
            /** Format: date-time */
            generatedAt?: string;
            /** @enum {string} */
            availability?: "INSTALLATION_DISABLED" | "NOT_CONFIGURED" | "FEATURE_DISABLED" | "COMPANY_DISABLED" | "ENABLED";
            installationEnabled?: boolean;
            companyEnabled?: boolean;
            model?: string;
            capabilities?: components["schemas"]["AiHubViewCapability"][];
            usage?: components["schemas"]["AiHubViewUsage"];
            proactive?: components["schemas"]["AiHubViewProactive"];
            featureSwitches?: components["schemas"]["AiHubViewFeatureSwitch"][];
        };
        AiHubViewCapability: {
            code?: string;
            kind?: string;
            feature?: string;
            on?: boolean;
            reason?: string;
            link?: string;
            accessible?: boolean;
            /** Format: date-time */
            lastUsedAt?: string;
            /** Format: int64 */
            callsThisMonth?: number;
            /** Format: int64 */
            okCallsThisMonth?: number;
            /** Format: int64 */
            tokensThisMonth?: number;
            detail?: {
                [key: string]: unknown;
            };
        };
        AiHubViewFeatureSwitch: {
            feature?: string;
            enabled?: boolean;
            property?: string;
        };
        AiHubViewFeatureUsage: {
            feature?: string;
            /** Format: int64 */
            calls?: number;
            /** Format: int64 */
            okCalls?: number;
            /** Format: int64 */
            tokens?: number;
        };
        AiHubViewProactive: {
            enabled?: boolean;
            scheduled?: boolean;
            /** Format: int64 */
            intervalMinutes?: number;
        };
        AiHubViewUsage: {
            /** Format: int64 */
            dailyTokenBudget?: number;
            /** Format: int64 */
            tokensUsedToday?: number;
            /** Format: int64 */
            tokensThisMonth?: number;
            /** Format: int64 */
            callsThisMonth?: number;
            byFeatureToday?: components["schemas"]["AiHubViewFeatureUsage"][];
            byFeatureThisMonth?: components["schemas"]["AiHubViewFeatureUsage"][];
            costPerMillionTokens?: number;
            costCurrency?: string;
            estimatedCostToday?: number;
            estimatedCostThisMonth?: number;
        };
        AiInsightsServiceInsight: {
            kind?: string;
            severity?: string;
            reference?: string;
            /** Format: int64 */
            metric?: number;
            amount?: number;
            currency?: string;
            link?: string;
            args?: {
                [key: string]: unknown;
            };
        };
        AiInsightsServiceInsightsView: {
            /** Format: date */
            date?: string;
            /** Format: date-time */
            generatedAt?: string;
            insights?: components["schemas"]["AiInsightsServiceInsight"][];
            totals?: {
                [key: string]: number;
            };
            recoverable?: {
                [key: string]: number;
            };
            unavailable?: string[];
        };
        AiSettingsRequest: {
            aiEnabled: boolean;
        };
        AiSettingsView: {
            /** @enum {string} */
            availability?: "INSTALLATION_DISABLED" | "NOT_CONFIGURED" | "FEATURE_DISABLED" | "COMPANY_DISABLED" | "ENABLED";
            installationEnabled?: boolean;
            companyEnabled?: boolean;
            model?: string;
            /** Format: int64 */
            dailyTokenBudget?: number;
            /** Format: int64 */
            tokensUsedToday?: number;
        };
        AiValueAssumptions: {
            costPerKm?: number;
            currency?: string;
            /** Format: int32 */
            planningMinutesPerOptimizedTrip?: number;
            /** Format: int32 */
            minutesPerDocumentRead?: number;
            /** Format: int32 */
            minutesPerOrderIntake?: number;
            hourlyLaborCost?: number;
            fallbackEmissionFactorKgPerKm?: number;
            aiCostPerMillionTokens?: number;
            aiCostCurrency?: string;
        };
        AiValueViewsCostPerKmView: {
            value?: number;
            currency?: string;
            /** @enum {string} */
            source?: "SETTING" | "OWN_FLEET_PROFILES" | "NONE";
            /** Format: int32 */
            profiles?: number;
        };
        AiValueViewsOmittedMetric: {
            code?: string;
            reason?: string;
        };
        AiValueViewsTrendPoint: {
            /** Format: date */
            start?: string;
            /** Format: date */
            end?: string;
            kmSaved?: number;
            optimizationMoney?: number;
            recoveredMoney?: number;
            laborMoney?: number;
            hoursSaved?: number;
            co2Kg?: number;
            satisfactionAverage?: number;
            /** Format: int64 */
            surveys?: number;
        };
        AiValueViewsValueMetric: {
            code?: string;
            available?: boolean;
            unavailableReason?: string;
            value?: number;
            unit?: string;
            money?: number;
            currency?: string;
            assumption?: boolean;
            inputs?: {
                [key: string]: unknown;
            };
        };
        AiValueViewsValueReportView: {
            /** Format: date */
            from?: string;
            /** Format: date */
            to?: string;
            currency?: string;
            /** @enum {string} */
            bucketing?: "WEEK" | "MONTH";
            /** Format: date-time */
            generatedAt?: string;
            assumptions?: components["schemas"]["AiValueAssumptions"];
            costPerKm?: components["schemas"]["AiValueViewsCostPerKmView"];
            metrics?: components["schemas"]["AiValueViewsValueMetric"][];
            totalMoney?: number;
            totalHours?: number;
            otherCurrencyRecovered?: {
                [key: string]: number;
            };
            trend?: components["schemas"]["AiValueViewsTrendPoint"][];
            omitted?: components["schemas"]["AiValueViewsOmittedMetric"][];
        };
        AppointmentRequest: {
            /** Format: uuid */
            resourceId: string;
            /** @enum {string} */
            purpose: "PICKUP" | "DELIVERY";
            /** Format: date-time */
            windowStart: string;
            /** Format: date-time */
            windowEnd?: string;
            /** Format: uuid */
            tripId?: string;
            /** Format: uuid */
            tripStopId?: string;
            reference?: string;
            notes?: string;
        };
        AppointmentView: {
            /** Format: uuid */
            id?: string;
            /** Format: uuid */
            resourceId?: string;
            resourceCode?: string;
            resourceName?: string;
            /** @enum {string} */
            resourceType?: "DOCK" | "DOOR" | "BAY" | "YARD";
            /** Format: uuid */
            locationId?: string;
            locationCode?: string;
            locationName?: string;
            /** Format: uuid */
            tripId?: string;
            /** Format: uuid */
            tripStopId?: string;
            /** @enum {string} */
            purpose?: "PICKUP" | "DELIVERY";
            /** @enum {string} */
            status?: "REQUESTED" | "CONFIRMED" | "RESCHEDULED" | "ARRIVED" | "COMPLETED" | "CANCELLED" | "NO_SHOW";
            allowedTransitions?: ("REQUESTED" | "CONFIRMED" | "RESCHEDULED" | "ARRIVED" | "COMPLETED" | "CANCELLED" | "NO_SHOW")[];
            /** Format: date-time */
            windowStart?: string;
            /** Format: date-time */
            windowEnd?: string;
            /** Format: int64 */
            durationMinutes?: number;
            reference?: string;
            notes?: string;
            /** Format: date-time */
            arrivedAt?: string;
            /** Format: date-time */
            completedAt?: string;
            /** Format: date-time */
            cancelledAt?: string;
            cancelReason?: string;
            /** Format: date-time */
            rescheduledFromStart?: string;
            /** Format: date-time */
            createdAt?: string;
            /** Format: date-time */
            updatedAt?: string;
        };
        AskRequest: {
            question: string;
            history?: components["schemas"]["AskRequestTurn"][];
        };
        AskRequestTurn: {
            role: string;
            content: string;
        };
        AskView: {
            answer?: string;
            toolsUsed?: components["schemas"]["AskViewToolUse"][];
            links?: components["schemas"]["AskViewLink"][];
            /** @enum {string} */
            aiStatus?: "GENERATED" | "INSTALLATION_DISABLED" | "NOT_CONFIGURED" | "FEATURE_DISABLED" | "COMPANY_DISABLED" | "BUDGET_EXHAUSTED" | "REFUSED" | "TRUNCATED" | "FAILED" | "NOTHING_TO_NARRATE";
            aiModel?: string;
            /** Format: date-time */
            generatedAt?: string;
        };
        AskViewLink: {
            label?: string;
            path?: string;
        };
        AskViewToolUse: {
            name?: string;
            params?: {
                [key: string]: unknown;
            };
            /** Format: int32 */
            rowCount?: number;
            error?: string;
        };
        AssignOrderRequest: {
            /** Format: uuid */
            orderId: string;
            weightKg?: number;
            volumeM3?: number;
            pallets?: number;
            floorAreaM2?: number;
            partial?: boolean;
        };
        AuditEventView: {
            /** Format: uuid */
            id: string;
            /** Format: date-time */
            occurredAt: string;
            /** Format: uuid */
            actorAppUserId: string | null;
            actorEmail: string | null;
            actorMachineLabel: string | null;
            /** @enum {string} */
            aggregateType: "LOCATION" | "CARRIER" | "VEHICLE" | "DRIVER" | "TRANSPORT_ORDER" | "TRIP" | "PLANNING_RUN" | "INTEGRATION_CLIENT" | "MASTER_DATA_IMPORT_BATCH" | "ORDER_IMPORT_BATCH" | "SHIPMENT" | "RATE_CARD" | "TRIP_COST" | "COMPANY" | "APP_USER" | "MEMBERSHIP" | "WEBHOOK_SUBSCRIPTION" | "LOCATION_RESOURCE" | "APPOINTMENT" | "CARRIER_INVOICE" | "OWN_FLEET_COST_PROFILE" | "MATERIAL_PROFILE" | "TOLERANCE_POLICY" | "FREIGHT_ACCRUAL" | "GL_ACCOUNT_MAPPING" | "FREIGHT_CLAIM" | "FLEET_DOCUMENT" | "FLEET_DOCUMENT_POLICY" | "GPS_PROVIDER_CONNECTION" | "COD_HANDOVER" | "COLLECTION_TASK";
            /** Format: uuid */
            aggregateId: string;
            /** @enum {string} */
            action: "CREATE" | "UPDATE" | "ACTIVATE" | "DEACTIVATE" | "ASSIGN_ORDER" | "REMOVE_ORDER" | "MOVE_ORDER" | "VEHICLE_CHANGE" | "DRIVER_CHANGE" | "CONFIRM" | "CANCEL" | "CREDENTIAL_CREATE" | "CREDENTIAL_ROTATE" | "CREDENTIAL_REVOKE" | "AUTO_PLAN" | "IMPORT_EXECUTED" | "SHIPMENT_CONFIRMED" | "SHIPMENT_READY" | "SHIPMENT_DISPATCHED" | "SHIPMENT_COMPLETED" | "SHIPMENT_CANCELLED" | "DELIVERY_RESULT_RECORDED" | "COST_ESTIMATED" | "COST_ACTUAL_RECORDED" | "COST_CLOSED" | "COST_REOPENED" | "TENDER_SENT" | "TENDER_ACCEPTED" | "TENDER_REJECTED" | "TENDER_EXPIRED" | "TENDER_CANCELLED" | "ROLES_CHANGED" | "ORDER_REOPENED" | "DISPATCH_OVERRIDDEN" | "ORDER_RELEASED" | "ORDER_HOLD_PLACED" | "ORDER_HOLD_RELEASED" | "WATERFALL_STARTED" | "WATERFALL_ENDED" | "APPOINTMENT_BOOKED" | "APPOINTMENT_RESCHEDULED" | "APPOINTMENT_CANCELLED" | "APPOINTMENT_NO_SHOW" | "RESOURCE_BLOCKED" | "RESOURCE_RELEASED" | "INVOICE_RECEIVED" | "INVOICE_MATCHED" | "INVOICE_APPROVED" | "INVOICE_REJECTED" | "INVOICE_EXPORTED" | "MATERIAL_PROFILE_CREATED" | "MATERIAL_PROFILE_UPDATED" | "TOLERANCE_POLICY_CHANGED" | "ACCRUAL_CREATED" | "ACCRUAL_ADJUSTED" | "ACCRUAL_CONSUMED" | "ACCRUAL_REVERSED" | "ACCRUAL_JOURNAL_EXPORTED" | "GL_MAPPING_CHANGED" | "CREDIT_NOTE_RECEIVED" | "DEBIT_NOTE_RECEIVED" | "PENALTY_ACCEPTED" | "RETENTION_OVERRIDDEN" | "PAYABLE_SCHEDULED" | "PAYABLE_HOLD_PLACED" | "PAYABLE_HOLD_RELEASED" | "PAYMENT_REQUESTED" | "PAYMENT_REQUEST_REJECTED" | "PAYMENT_RECORDED" | "COST_ALLOCATED" | "TRACKING_LINK_CREATED" | "TRACKING_LINK_REVOKED" | "CLAIM_OPENED" | "CLAIM_UPDATED" | "CLAIM_SUBMITTED" | "CLAIM_ACCEPTED" | "CLAIM_PARTIALLY_ACCEPTED" | "CLAIM_REJECTED" | "CLAIM_CLOSED" | "CLAIM_CANCELLED" | "CLAIM_EVIDENCE_ADDED" | "COD_EXPECTATION_SET" | "COD_EXPECTATION_REMOVED" | "COD_COLLECTED" | "COD_ADJUSTED" | "COD_HANDOVER_RECORDED" | "COD_HANDOVER_CONFIRMED" | "COD_HANDOVER_REJECTED" | "ORDER_RESCHEDULED" | "ORDER_REDELIVERY_CREATED" | "COLLECTION_TASK_ASSIGNED" | "COLLECTION_TASK_UNASSIGNED";
            correlationId: string | null;
            metadata: {
                [key: string]: string;
            };
        };
        AuditFilter: {
            /** Format: uuid */
            actorAppUserId?: string;
            /** @enum {string} */
            aggregateType?: "LOCATION" | "CARRIER" | "VEHICLE" | "DRIVER" | "TRANSPORT_ORDER" | "TRIP" | "PLANNING_RUN" | "INTEGRATION_CLIENT" | "MASTER_DATA_IMPORT_BATCH" | "ORDER_IMPORT_BATCH" | "SHIPMENT" | "RATE_CARD" | "TRIP_COST" | "COMPANY" | "APP_USER" | "MEMBERSHIP" | "WEBHOOK_SUBSCRIPTION" | "LOCATION_RESOURCE" | "APPOINTMENT" | "CARRIER_INVOICE" | "OWN_FLEET_COST_PROFILE" | "MATERIAL_PROFILE" | "TOLERANCE_POLICY" | "FREIGHT_ACCRUAL" | "GL_ACCOUNT_MAPPING" | "FREIGHT_CLAIM" | "FLEET_DOCUMENT" | "FLEET_DOCUMENT_POLICY" | "GPS_PROVIDER_CONNECTION" | "COD_HANDOVER" | "COLLECTION_TASK";
            /** Format: uuid */
            aggregateId?: string;
            /** @enum {string} */
            action?: "CREATE" | "UPDATE" | "ACTIVATE" | "DEACTIVATE" | "ASSIGN_ORDER" | "REMOVE_ORDER" | "MOVE_ORDER" | "VEHICLE_CHANGE" | "DRIVER_CHANGE" | "CONFIRM" | "CANCEL" | "CREDENTIAL_CREATE" | "CREDENTIAL_ROTATE" | "CREDENTIAL_REVOKE" | "AUTO_PLAN" | "IMPORT_EXECUTED" | "SHIPMENT_CONFIRMED" | "SHIPMENT_READY" | "SHIPMENT_DISPATCHED" | "SHIPMENT_COMPLETED" | "SHIPMENT_CANCELLED" | "DELIVERY_RESULT_RECORDED" | "COST_ESTIMATED" | "COST_ACTUAL_RECORDED" | "COST_CLOSED" | "COST_REOPENED" | "TENDER_SENT" | "TENDER_ACCEPTED" | "TENDER_REJECTED" | "TENDER_EXPIRED" | "TENDER_CANCELLED" | "ROLES_CHANGED" | "ORDER_REOPENED" | "DISPATCH_OVERRIDDEN" | "ORDER_RELEASED" | "ORDER_HOLD_PLACED" | "ORDER_HOLD_RELEASED" | "WATERFALL_STARTED" | "WATERFALL_ENDED" | "APPOINTMENT_BOOKED" | "APPOINTMENT_RESCHEDULED" | "APPOINTMENT_CANCELLED" | "APPOINTMENT_NO_SHOW" | "RESOURCE_BLOCKED" | "RESOURCE_RELEASED" | "INVOICE_RECEIVED" | "INVOICE_MATCHED" | "INVOICE_APPROVED" | "INVOICE_REJECTED" | "INVOICE_EXPORTED" | "MATERIAL_PROFILE_CREATED" | "MATERIAL_PROFILE_UPDATED" | "TOLERANCE_POLICY_CHANGED" | "ACCRUAL_CREATED" | "ACCRUAL_ADJUSTED" | "ACCRUAL_CONSUMED" | "ACCRUAL_REVERSED" | "ACCRUAL_JOURNAL_EXPORTED" | "GL_MAPPING_CHANGED" | "CREDIT_NOTE_RECEIVED" | "DEBIT_NOTE_RECEIVED" | "PENALTY_ACCEPTED" | "RETENTION_OVERRIDDEN" | "PAYABLE_SCHEDULED" | "PAYABLE_HOLD_PLACED" | "PAYABLE_HOLD_RELEASED" | "PAYMENT_REQUESTED" | "PAYMENT_REQUEST_REJECTED" | "PAYMENT_RECORDED" | "COST_ALLOCATED" | "TRACKING_LINK_CREATED" | "TRACKING_LINK_REVOKED" | "CLAIM_OPENED" | "CLAIM_UPDATED" | "CLAIM_SUBMITTED" | "CLAIM_ACCEPTED" | "CLAIM_PARTIALLY_ACCEPTED" | "CLAIM_REJECTED" | "CLAIM_CLOSED" | "CLAIM_CANCELLED" | "CLAIM_EVIDENCE_ADDED" | "COD_EXPECTATION_SET" | "COD_EXPECTATION_REMOVED" | "COD_COLLECTED" | "COD_ADJUSTED" | "COD_HANDOVER_RECORDED" | "COD_HANDOVER_CONFIRMED" | "COD_HANDOVER_REJECTED" | "ORDER_RESCHEDULED" | "ORDER_REDELIVERY_CREATED" | "COLLECTION_TASK_ASSIGNED" | "COLLECTION_TASK_UNASSIGNED";
            /** Format: date-time */
            from?: string;
            /** Format: date-time */
            to?: string;
            correlationId?: string;
        };
        AutoPlanComparisonView: {
            baselineEngine: string | null;
            engines: components["schemas"]["AutoPlanComparisonViewRow"][];
        };
        AutoPlanComparisonViewRow: {
            engine: string;
            /** Format: int32 */
            trips: number;
            /** Format: int32 */
            vehicles: number;
            /** Format: int32 */
            plannedOrders: number;
            /** Format: int32 */
            unplannedOrders: number;
            /** Format: int32 */
            lateOrders: number;
            totalDistanceKm: number;
            /** Format: int64 */
            totalDurationMinutes: number;
            weightUtilizationPercent: number | null;
            volumeUtilizationPercent: number | null;
            distanceEstimated: boolean;
            distanceSavingPercent: number | null;
        };
        AutoPlanView: {
            applied: boolean;
            engine: string;
            proposed: components["schemas"]["AutoPlanViewProposedTripView"][];
            created: components["schemas"]["TripDetailView"][];
            unplanned: components["schemas"]["AutoPlanViewUnplannedOrderView"][];
            /** Format: int32 */
            ordersConsidered: number;
            /** Format: int32 */
            vehiclesOffered: number;
            kpis: components["schemas"]["PlanningKpis"];
            origin: components["schemas"]["AutoPlanViewPlaceView"] | null;
        };
        AutoPlanViewPlaceView: {
            /** Format: uuid */
            locationId: string;
            name: string | null;
            latitude: number;
            longitude: number;
        };
        AutoPlanViewProposedStopView: {
            /** Format: uuid */
            locationId: string;
            name: string | null;
            latitude: number | null;
            longitude: number | null;
            orderNumbers: string[];
        };
        AutoPlanViewProposedTripView: {
            /** Format: uuid */
            vehicleId: string;
            vehicleCode: string | null;
            /** Format: uuid */
            routeId: string | null;
            orderNumbers: string[];
            /** Format: int32 */
            stopCount: number;
            stops: components["schemas"]["AutoPlanViewProposedStopView"][];
        };
        AutoPlanViewUnplannedOrderView: {
            /** Format: uuid */
            orderId: string;
            orderNumber: string | null;
            /** @enum {string} */
            reason: "EXCEEDS_LARGEST_VEHICLE" | "ITEM_TALLER_THAN_VEHICLE" | "NO_VEHICLE_AVAILABLE" | "NO_FLEET" | "TAKEN_WHILE_PLANNING" | "NOT_SERVICEABLE_ON_DATE" | "EXCEEDS_SHIFT" | "FULLY_ALLOCATED";
        };
        BriefingView: {
            /** Format: date */
            date?: string;
            /** Format: date-time */
            generatedAt?: string;
            findings?: components["schemas"]["BriefingViewFindingView"][];
            /** @enum {string} */
            aiStatus?: "GENERATED" | "INSTALLATION_DISABLED" | "NOT_CONFIGURED" | "FEATURE_DISABLED" | "COMPANY_DISABLED" | "BUDGET_EXHAUSTED" | "REFUSED" | "TRUNCATED" | "FAILED" | "NOTHING_TO_NARRATE";
            aiModel?: string;
            aiCached?: boolean;
            summary?: string;
        };
        BriefingViewFindingView: {
            /** @enum {string} */
            code?: "STOPS_PAST_WINDOW" | "DELAY_RISK" | "TRIPS_OVERDUE" | "TRIPS_DEPARTED_LATE" | "OPEN_EXCEPTIONS" | "DISPATCH_BLOCKED" | "AWAITING_DISPATCH_CONFIRMATION" | "ORDER_HOLD_ON_COMMITTED_TRIP" | "SETTLEMENT_DISCREPANCIES" | "FLEET_DOCUMENTS_EXPIRED" | "FLEET_DOCUMENTS_EXPIRING" | "UNPLANNED_ORDERS" | "DRAFT_TRIPS";
            /** @enum {string} */
            severity?: "CRITICAL" | "HIGH" | "MEDIUM" | "LOW";
            /** Format: int64 */
            count?: number;
            link?: string;
            items?: components["schemas"]["FindingItem"][];
            whyItMatters?: string;
            whatToDo?: string;
        };
        BulkReleaseRequest: {
            orderIds: string[];
            overrideReason?: string;
        };
        BulkReleaseResult: {
            /** Format: int32 */
            submitted: number;
            /** Format: int32 */
            released: number;
            /** Format: int32 */
            refused: number;
            results: components["schemas"]["BulkReleaseResultItem"][];
        };
        BulkReleaseResultItem: {
            /** Format: int32 */
            index: number;
            /** Format: uuid */
            orderId: string;
            orderNumber: string | null;
            released: boolean;
            /** @enum {string|null} */
            status: "NOT_READY" | "READY_FOR_PLANNING" | "PLANNED" | "IN_EXECUTION" | "DELIVERED" | "PARTIALLY_DELIVERED" | "DELIVERY_FAILED" | "CANCELLED" | null;
            /** @enum {string|null} */
            eligibility: "ELIGIBLE" | "WARNING" | "BLOCKED" | null;
            overrideRequired: boolean;
            reasons: components["schemas"]["SchedulingReason"][];
            message: string | null;
        };
        CapacityDimension: {
            used: number;
            limit: number | null;
            remaining: number | null;
            percentUsed: number | null;
            exceeded: boolean;
            unlimited: boolean;
        };
        CarrierDocumentTotalsView: {
            /** Format: uuid */
            carrierId: string | null;
            carrierName: string | null;
            /** Format: int64 */
            total: number;
            /** Format: int64 */
            pending: number;
            /** Format: int64 */
            delivered: number;
            /** Format: int64 */
            rejected: number;
            /** Format: int64 */
            notDelivered: number;
            /** Format: int64 */
            awaitingReturn: number;
        };
        CarrierFilter: {
            code?: string;
            businessName?: string;
            taxIdValue?: string;
            active?: boolean;
        };
        CarrierImportPreview: {
            code: string | null;
            /** @enum {string} */
            outcome: "CREATE" | "SKIPPED_DUPLICATE" | "REJECTED";
            /** Format: int32 */
            rowNumber: number;
            businessName: string | null;
            taxIdType: string | null;
            taxIdValue: string | null;
            contactName: string | null;
            phone: string | null;
            email: string | null;
            externalReference: string | null;
        };
        CarrierInvoiceRequest: {
            /** Format: uuid */
            carrierId: string;
            invoiceNumber?: string;
            /** Format: date */
            invoiceDate: string;
            currency: string;
            totalAmount: number;
            externalReference?: string;
            notes?: string;
            lines: components["schemas"]["CarrierInvoiceRequestLineRequest"][];
            /** @enum {string} */
            documentKind?: "INVOICE" | "CREDIT_NOTE" | "DEBIT_NOTE";
            documentNumber?: string;
            issuerTaxId?: string;
            subtotalAmount?: number;
            taxRate?: number;
            taxAmount?: number;
            /** Format: uuid */
            referencedInvoiceId?: string;
            withholdingCertificates?: components["schemas"]["CarrierInvoiceRequestWithholdingCertificate"][];
            withholdingOverrides?: components["schemas"]["CarrierInvoiceRequestWithholdingOverride"][];
        };
        CarrierInvoiceRequestLineRequest: {
            /** Format: uuid */
            tripId?: string;
            description: string;
            quantity?: number;
            unitAmount?: number;
            lineAmount: number;
            /** @enum {string} */
            chargeCode?: "FREIGHT" | "BASE" | "DISTANCE" | "WEIGHT" | "VOLUME" | "PALLETS" | "LOADING_METERS" | "STOP_OFF" | "FUEL_SURCHARGE" | "WAITING_TIME" | "TOLL" | "OTHER_ACCESSORIAL" | "PENALTY";
            penaltyReason?: string;
            /** @enum {string} */
            penaltyReferenceType?: "TRIP_EXCEPTION" | "DELIVERY_FAILED" | "LATE_ARRIVAL" | "OTHER" | "FREIGHT_CLAIM";
            /** Format: uuid */
            penaltyReferenceId?: string;
        };
        CarrierInvoiceRequestWithholdingCertificate: {
            /** @enum {string} */
            kind: "PE_DETRACTION" | "PE_RETENTION" | "EC_INCOME_TAX_WITHHOLDING" | "EC_VAT_WITHHOLDING";
            certificateNumber: string;
            /** Format: date */
            certificateDate?: string;
        };
        CarrierInvoiceRequestWithholdingOverride: {
            /** @enum {string} */
            kind: "PE_DETRACTION" | "PE_RETENTION" | "EC_INCOME_TAX_WITHHOLDING" | "EC_VAT_WITHHOLDING";
            amount: number;
            reason: string;
        };
        CarrierInvoiceSummaryView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            carrierId: string;
            carrierName: string | null;
            invoiceNumber: string;
            /** Format: date */
            invoiceDate: string;
            currency: string;
            totalAmount: number;
            /** @enum {string} */
            status: "RECEIVED" | "MATCHING" | "MATCHED" | "DISCREPANCY" | "UNDER_REVIEW" | "APPROVED" | "REJECTED" | "EXPORTED" | "SCHEDULED" | "PARTIALLY_PAID" | "PAID" | "ON_HOLD";
            /** @enum {string|null} */
            matchStatus: "MATCHED" | "DISCREPANCY" | "UNMATCHABLE" | null;
            expectedAmount: number | null;
            differenceAmount: number | null;
            /** Format: int32 */
            openDiscrepancyCount: number;
            /** @enum {string} */
            documentKind: "INVOICE" | "CREDIT_NOTE" | "DEBIT_NOTE";
            fiscalDocumentCode: string | null;
            /** Format: date */
            dueDate: string | null;
            paidAmount: number;
            invoicedAmount: number | null;
        };
        CarrierInvoiceView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            carrierId: string;
            carrierName: string | null;
            invoiceNumber: string;
            /** Format: date */
            invoiceDate: string;
            currency: string;
            totalAmount: number;
            /** @enum {string} */
            status: "RECEIVED" | "MATCHING" | "MATCHED" | "DISCREPANCY" | "UNDER_REVIEW" | "APPROVED" | "REJECTED" | "EXPORTED" | "SCHEDULED" | "PARTIALLY_PAID" | "PAID" | "ON_HOLD";
            allowedTransitions: ("RECEIVED" | "MATCHING" | "MATCHED" | "DISCREPANCY" | "UNDER_REVIEW" | "APPROVED" | "REJECTED" | "EXPORTED" | "SCHEDULED" | "PARTIALLY_PAID" | "PAID" | "ON_HOLD")[];
            externalReference: string | null;
            /** Format: date-time */
            receivedAt: string;
            notes: string | null;
            /** Format: int64 */
            version: number;
            lines: components["schemas"]["CarrierInvoiceViewLineView"][];
            match: components["schemas"]["CarrierInvoiceViewMatchView"] | null;
            discrepancies: components["schemas"]["FreightDiscrepancyView"][];
            approvals: components["schemas"]["CarrierInvoiceViewApprovalView"][];
            export: components["schemas"]["PayableExportView"] | null;
            fiscal: components["schemas"]["CarrierInvoiceViewFiscalView"];
            /** Format: date */
            dueDate: string | null;
            paidAmount: number;
            onHoldReason: string | null;
            /** Format: date */
            scheduledPaymentDate: string | null;
        };
        CarrierInvoiceViewApprovalView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            decision: "APPROVED" | "REJECTED";
            /** Format: uuid */
            decidedBy: string;
            /** Format: date-time */
            decidedAt: string;
            comment: string | null;
        };
        CarrierInvoiceViewFiscalView: {
            fiscalCountry: string | null;
            /** @enum {string|null} */
            regime: "PE" | "EC" | "GENERIC" | null;
            vatLabel: string | null;
            /** @enum {string} */
            documentKind: "INVOICE" | "CREDIT_NOTE" | "DEBIT_NOTE";
            fiscalDocumentCode: string | null;
            /** Format: int32 */
            effectiveSign: number;
            documentNumber: string | null;
            issuerTaxId: string | null;
            subtotalAmount: number | null;
            taxRate: number | null;
            taxAmount: number | null;
            /** Format: uuid */
            referencedInvoiceId: string | null;
            referencedInvoiceNumber: string | null;
            netAmount: number | null;
            notes: components["schemas"]["CarrierInvoiceViewNoteView"][];
            withholdings: components["schemas"]["CarrierInvoiceViewWithholdingView"][];
            withholdingTotalAmount: number;
            /** @enum {string|null} */
            electronicValidation: "EXTERNAL_DEPENDENCY" | "ACCEPTED" | "NOT_ACCEPTED" | null;
        };
        CarrierInvoiceViewLineView: {
            /** Format: uuid */
            id: string;
            /** Format: int32 */
            lineNumber: number;
            /** Format: uuid */
            tripId: string | null;
            shipmentNumber: string | null;
            /** @enum {string} */
            chargeCode: "FREIGHT" | "BASE" | "DISTANCE" | "WEIGHT" | "VOLUME" | "PALLETS" | "LOADING_METERS" | "STOP_OFF" | "FUEL_SURCHARGE" | "WAITING_TIME" | "TOLL" | "OTHER_ACCESSORIAL" | "PENALTY";
            description: string;
            quantity: number | null;
            unitAmount: number | null;
            lineAmount: number;
            expectedAmount: number | null;
            /** @enum {string|null} */
            expectedBasis: "ACTUAL" | "ESTIMATED" | "MIXED" | null;
            actualAmount: number | null;
            differenceAmount: number | null;
            penaltyReason: string | null;
            /** @enum {string|null} */
            penaltyReferenceType: "TRIP_EXCEPTION" | "DELIVERY_FAILED" | "LATE_ARRIVAL" | "OTHER" | "FREIGHT_CLAIM" | null;
            /** Format: uuid */
            penaltyReferenceId: string | null;
        };
        CarrierInvoiceViewMatchView: {
            /** @enum {string} */
            status: "MATCHED" | "DISCREPANCY" | "UNMATCHABLE";
            expectedAmount: number | null;
            actualAmount: number | null;
            invoicedAmount: number;
            differenceAmount: number | null;
            /** @enum {string|null} */
            expectedBasis: "ACTUAL" | "ESTIMATED" | "MIXED" | null;
            toleranceAbsolute: number | null;
            tolerancePercentage: number | null;
            /** Format: int32 */
            matchedTripCount: number;
            /** Format: int32 */
            unmatchedLineCount: number;
            /** Format: date-time */
            computedAt: string;
        };
        CarrierInvoiceViewNoteView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            documentKind: "INVOICE" | "CREDIT_NOTE" | "DEBIT_NOTE";
            fiscalDocumentCode: string | null;
            invoiceNumber: string;
            /** Format: date */
            invoiceDate: string;
            totalAmount: number;
            /** @enum {string} */
            status: "RECEIVED" | "MATCHING" | "MATCHED" | "DISCREPANCY" | "UNDER_REVIEW" | "APPROVED" | "REJECTED" | "EXPORTED" | "SCHEDULED" | "PARTIALLY_PAID" | "PAID" | "ON_HOLD";
        };
        CarrierInvoiceViewWithholdingView: {
            /** @enum {string} */
            kind: "PE_DETRACTION" | "PE_RETENTION" | "EC_INCOME_TAX_WITHHOLDING" | "EC_VAT_WITHHOLDING";
            label: string;
            code: string | null;
            /** @enum {string} */
            base: "TOTAL" | "SUBTOTAL" | "VAT";
            baseAmount: number;
            rate: number;
            computedAmount: number;
            amount: number;
            overrideReason: string | null;
            certificateNumber: string | null;
            /** Format: date */
            certificateDate: string | null;
        };
        CarrierRequest: {
            code: string;
            businessName: string;
            taxIdType: string;
            taxIdValue: string;
            contactName?: string;
            phone?: string;
            email?: string;
            externalReference?: string;
            /** Format: int32 */
            paymentTermsDays?: number;
        };
        CarrierScorecardQueriesPortTripRow: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** Format: date */
            planningDate: string;
            /** @enum {string} */
            status: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
            /** Format: date-time */
            plannedDepartureAt: string | null;
            /** Format: date-time */
            actualDepartureAt: string | null;
            departureLate: boolean | null;
            /** Format: int64 */
            stops: number;
            /** Format: int64 */
            windowsMeasured: number;
            /** Format: int64 */
            windowsMissed: number;
            /** Format: int64 */
            deliveriesRecorded: number;
            /** Format: int64 */
            deliveriesDelivered: number;
            /** Format: int64 */
            deliveriesShort: number;
            /** Format: int64 */
            exceptions: number;
        };
        CarrierScorecardTripsView: {
            carrierKey: string;
            /** Format: uuid */
            carrierId: string | null;
            ownFleet: boolean;
            carrierName: string | null;
            /** Format: date */
            from: string;
            /** Format: date */
            to: string;
            /** Format: int64 */
            total: number;
            truncated: boolean;
            trips: components["schemas"]["CarrierScorecardQueriesPortTripRow"][];
        };
        CarrierScorecardView: {
            /** Format: date */
            from: string;
            /** Format: date */
            to: string;
            /** Format: int32 */
            days: number;
            /** Format: date-time */
            generatedAt: string;
            tendersVisible: boolean;
            documentsVisible: boolean;
            invoicesVisible: boolean;
            costVisible: boolean;
            /** Format: int64 */
            unattributedTrips: number;
            carriers: components["schemas"]["CarrierScorecardViewCarrierRow"][];
        };
        CarrierScorecardViewCarrierRow: {
            carrierKey: string;
            /** Format: uuid */
            carrierId: string | null;
            ownFleet: boolean;
            carrierCode: string | null;
            carrierName: string | null;
            /** Format: int64 */
            trips: number;
            /** Format: int64 */
            tripsCancelled: number;
            /** Format: int64 */
            tripsExecuted: number;
            /** Format: int64 */
            tripsCompleted: number;
            /** Format: int64 */
            departuresMeasured: number;
            /** Format: int64 */
            departuresLate: number;
            onTimeDeparturePercent: number | null;
            /** Format: int64 */
            stops: number;
            /** Format: int64 */
            serviceWindowsMeasured: number;
            /** Format: int64 */
            serviceWindowsMissed: number;
            inWindowPercent: number | null;
            /** Format: int64 */
            deliveriesRecorded: number;
            /** Format: int64 */
            deliveriesDelivered: number;
            /** Format: int64 */
            deliveriesShort: number;
            /** Format: int64 */
            deliveriesNotAttempted: number;
            deliverySuccessPercent: number | null;
            /** Format: int64 */
            exceptions: number;
            /** Format: int64 */
            exceptionsOpen: number;
            exceptionsPer100Trips: number | null;
            tenders: components["schemas"]["CarrierScorecardViewTenderFigures"] | null;
            documents: components["schemas"]["CarrierScorecardViewDocumentFigures"] | null;
            invoices: components["schemas"]["CarrierScorecardViewInvoiceFigures"][] | null;
            cost: components["schemas"]["CarrierScorecardViewCostFigures"][] | null;
        };
        CarrierScorecardViewCostFigures: {
            currency: string;
            /** Format: int64 */
            tripsCosted: number;
            /** Format: int64 */
            tripsWithActual: number;
            amount: number;
            costPerTrip: number | null;
            weightKg: number;
            costPerKg: number | null;
        };
        CarrierScorecardViewDocumentFigures: {
            /** Format: int64 */
            documents: number;
            /** Format: int64 */
            delivered: number;
            /** Format: int64 */
            returned: number;
            deliveredPercent: number | null;
            cargoReturnPercent: number | null;
        };
        CarrierScorecardViewInvoiceFigures: {
            currency: string;
            /** Format: int64 */
            invoices: number;
            /** Format: int64 */
            withDiscrepancy: number;
            discrepancyRatePercent: number | null;
            amountObserved: number;
        };
        CarrierScorecardViewTenderFigures: {
            /** Format: int64 */
            offered: number;
            /** Format: int64 */
            accepted: number;
            /** Format: int64 */
            rejected: number;
            /** Format: int64 */
            expired: number;
            /** Format: int64 */
            awaiting: number;
            /** Format: int64 */
            timed: number;
            acceptancePercent: number | null;
            averageResponseMinutes: number | null;
        };
        CarrierView: {
            /** Format: uuid */
            id: string;
            code: string;
            businessName: string;
            taxIdType: string;
            taxIdValue: string;
            contactName: string | null;
            phone: string | null;
            email: string | null;
            externalReference: string | null;
            active: boolean;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
            /** Format: int32 */
            paymentTermsDays: number | null;
        };
        CashOnDeliveryControllerOfficeCollectionRequest: {
            /** @enum {string} */
            method?: "CASH" | "TRANSFER" | "YAPE_PLIN" | "CHECK" | "CREDIT";
            amount?: number;
            currency?: string;
            reference?: string;
            notes?: string;
            /** Format: date-time */
            collectedAt?: string;
        };
        CashOnDeliveryServiceCashOnDeliveryRequest: {
            currency?: string;
            amount?: number;
            acceptedMethods?: string[];
            notes?: string;
        };
        CashOnDeliveryServiceCashOnDeliveryView: {
            /** Format: uuid */
            orderId: string;
            currency: string;
            amount: number;
            acceptedMethods: ("CASH" | "TRANSFER" | "YAPE_PLIN" | "CHECK" | "CREDIT")[];
            /** @enum {string} */
            source: "OFFICE" | "INTEGRATION";
            notes: string | null;
            /** Format: int64 */
            version: number;
            /** Format: date-time */
            updatedAt: string;
        };
        CashOnDeliverySettingsServiceCashOnDeliverySettingsView: {
            collectOnFailedDelivery: boolean;
            collectWithoutDelivery: boolean;
        };
        CodCollectionServiceAdjustmentCommand: {
            /** @enum {string} */
            method?: "CASH" | "TRANSFER" | "YAPE_PLIN" | "CHECK" | "CREDIT";
            amount?: number;
            reason?: string;
            notes?: string;
        };
        CodCollectionServiceHandoverCommand: {
            currency?: string;
            handedAmount?: number;
            notes?: string;
        };
        CodCollectionServiceHandoverDecision: {
            /** Format: int64 */
            version?: number;
            reason?: string;
        };
        CodViewsCollectionView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            kind: "COLLECTION" | "ADJUSTMENT";
            /** @enum {string} */
            method: "CASH" | "TRANSFER" | "YAPE_PLIN" | "CHECK" | "CREDIT";
            currency: string;
            amount: number;
            reference: string | null;
            notes: string | null;
            reason: string | null;
            /** Format: date-time */
            collectedAt: string;
            /** @enum {string} */
            source: "CARRIER_PORTAL" | "OFFICE";
            hasVoucher: boolean;
            flagged: boolean;
            /** Format: uuid */
            collectionTaskId: string | null;
        };
        CodViewsHandInView: {
            currency: string;
            expectedNow: number;
            live: components["schemas"]["CodViewsHandoverView"] | null;
            history: components["schemas"]["CodViewsHandoverView"][];
            counted: number;
            uncounted: number;
            confirmed: components["schemas"]["CodViewsHandoverView"][];
        };
        CodViewsHandoverSummaryView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            status: "PENDING" | "CONFIRMED" | "REJECTED";
            handedAmount: number;
            difference: number;
        };
        CodViewsHandoverView: {
            /** Format: uuid */
            id: string;
            currency: string;
            expectedAmount: number;
            handedAmount: number;
            difference: number;
            /** @enum {string} */
            status: "PENDING" | "CONFIRMED" | "REJECTED";
            notes: string | null;
            /** Format: date-time */
            recordedAt: string;
            recordedByMe: boolean;
            /** Format: date-time */
            confirmedAt: string | null;
            /** Format: date-time */
            rejectedAt: string | null;
            rejectionReason: string | null;
            /** Format: int64 */
            version: number;
            /** Format: int32 */
            supplementNumber: number;
        };
        CodViewsMethodsView: {
            cash: number;
            transfer: number;
            yapePlin: number;
            check: number;
            credit: number;
        };
        CodViewsOrderView: {
            /** Format: uuid */
            orderId: string;
            orderNumber: string | null;
            customerName: string | null;
            destinationName: string | null;
            /** Format: uuid */
            stopId: string | null;
            /** Format: int32 */
            stopSequence: number | null;
            /** @enum {string|null} */
            deliveryResult: "DELIVERED" | "PARTIAL" | "REJECTED" | "FAILED" | "NOT_ATTEMPTED" | null;
            currency: string;
            expected: number | null;
            acceptedMethods: ("CASH" | "TRANSFER" | "YAPE_PLIN" | "CHECK" | "CREDIT")[];
            paid: number;
            credit: number;
            difference: number | null;
            collections: components["schemas"]["CodViewsCollectionView"][];
            dueOnTrip: number | null;
            /** Format: int64 */
            flaggedCollections: number;
        };
        CodViewsReportView: {
            /** Format: date */
            from: string;
            /** Format: date */
            to: string;
            trips: components["schemas"]["CodViewsTripRowView"][];
            totals: components["schemas"]["CodViewsTotalView"][];
        };
        CodViewsTaskLineView: {
            /** Format: uuid */
            taskId: string;
            customerName: string;
            /** @enum {string} */
            documentType: "INVOICE" | "RECEIPT" | "DEBIT_NOTE" | "OTHER";
            documentNumber: string;
            destinationName: string | null;
            /** Format: uuid */
            stopId: string | null;
            /** Format: int32 */
            stopSequence: number | null;
            currency: string;
            amount: number;
            collectedHere: number;
            collectedElsewhere: number;
            remaining: number;
            /** @enum {string} */
            status: "OPEN" | "PARTIAL" | "COLLECTED" | "CANCELLED";
            assignedHere: boolean;
            collections: components["schemas"]["CodViewsCollectionView"][];
        };
        CodViewsTotalView: {
            currency: string;
            /** Format: int64 */
            trips: number;
            due: number;
            pending: number;
            paid: number;
            credit: number;
            difference: number;
            toHandIn: number;
            handedConfirmed: number;
            /** Format: int64 */
            handoversPending: number;
            /** Format: int64 */
            tripsWithoutHandover: number;
            /** Format: int64 */
            tripsWithDifference: number;
            /** Format: int64 */
            flaggedCollections: number;
        };
        CodViewsTripDetailView: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** Format: date */
            planningDate: string;
            /** @enum {string} */
            tripStatus: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
            /** Format: uuid */
            driverId: string | null;
            driverName: string | null;
            /** Format: uuid */
            carrierId: string | null;
            carrierName: string | null;
            orders: components["schemas"]["CodViewsOrderView"][];
            handIn: components["schemas"]["CodViewsHandInView"][];
            tasks: components["schemas"]["CodViewsTaskLineView"][];
        };
        CodViewsTripRowView: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** Format: date */
            planningDate: string;
            /** @enum {string} */
            tripStatus: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
            /** Format: uuid */
            driverId: string | null;
            driverName: string | null;
            /** Format: uuid */
            carrierId: string | null;
            carrierName: string | null;
            currency: string;
            /** Format: int64 */
            ordersWithTerms: number;
            /** Format: int64 */
            ordersDue: number;
            due: number;
            pending: number;
            collected: components["schemas"]["CodViewsMethodsView"];
            paid: number;
            credit: number;
            covered: number;
            difference: number;
            toHandIn: number;
            handover: components["schemas"]["CodViewsHandoverSummaryView"] | null;
            /** Format: int64 */
            tasks: number;
            /** Format: int64 */
            flaggedCollections: number;
            uncounted: number;
        };
        CollectionTaskResultV1: {
            /** Format: uuid */
            id?: string;
            outcome?: string;
            status?: string;
            /** Format: uuid */
            tripId?: string;
        };
        CollectionTaskServiceAssignRequest: {
            /** Format: uuid */
            tripId?: string;
            /** Format: int64 */
            version?: number;
        };
        CollectionTaskServiceCancelRequest: {
            reason?: string;
            /** Format: int64 */
            version?: number;
        };
        CollectionTaskServiceTaskRequest: {
            /** Format: uuid */
            destinationId?: string;
            customerName?: string;
            documentType?: string;
            documentNumber?: string;
            currency?: string;
            amount?: number;
            acceptedMethods?: string[];
            /** Format: date */
            dueDate?: string;
            /** Format: date */
            collectFrom?: string;
            notes?: string;
            /** Format: int64 */
            version?: number;
        };
        CollectionTaskV1: {
            externalSource: string;
            externalReference: string;
            destinationCode?: string;
            customerName?: string;
            documentType?: string;
            documentNumber?: string;
            currency?: string;
            amount?: number;
            acceptedMethods?: string[];
            /** Format: date */
            dueDate?: string;
            /** Format: date */
            collectFrom?: string;
            notes?: string;
            cancelled?: boolean;
            cancelReason?: string;
        };
        CollectionTaskViewsTaskCollectionView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string | null;
            /** @enum {string} */
            kind: "COLLECTION" | "ADJUSTMENT";
            /** @enum {string} */
            method: "CASH" | "TRANSFER" | "YAPE_PLIN" | "CHECK" | "CREDIT";
            currency: string;
            amount: number;
            reference: string | null;
            notes: string | null;
            reason: string | null;
            /** Format: date-time */
            collectedAt: string;
            /** @enum {string} */
            source: "CARRIER_PORTAL" | "OFFICE";
            hasVoucher: boolean;
            flagged: boolean;
            /** Format: uuid */
            collectionTaskId: string;
        };
        CollectionTaskViewsTaskListView: {
            items: components["schemas"]["CollectionTaskViewsTaskView"][];
            truncated: boolean;
        };
        CollectionTaskViewsTaskView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            destinationId: string;
            destinationCode: string | null;
            destinationName: string | null;
            customerName: string;
            /** @enum {string} */
            documentType: "INVOICE" | "RECEIPT" | "DEBIT_NOTE" | "OTHER";
            documentNumber: string;
            currency: string;
            amount: number;
            acceptedMethods: ("CASH" | "TRANSFER" | "YAPE_PLIN" | "CHECK" | "CREDIT")[];
            /** Format: date */
            dueDate: string | null;
            /** Format: date */
            collectFrom: string;
            notes: string | null;
            /** @enum {string} */
            source: "OFFICE" | "INTEGRATION";
            externalSource: string | null;
            externalReference: string | null;
            /** @enum {string} */
            status: "OPEN" | "PARTIAL" | "COLLECTED" | "CANCELLED";
            collected: number;
            remaining: number;
            /** Format: uuid */
            tripId: string | null;
            /** Format: uuid */
            tripStopId: string | null;
            shipmentNumber: string | null;
            /** @enum {string|null} */
            tripStatus: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED" | null;
            /** Format: date */
            tripPlanningDate: string | null;
            /** @enum {string|null} */
            assignmentSource: "AUTO" | "OFFICE" | null;
            /** Format: date-time */
            assignedAt: string | null;
            cancelReason: string | null;
            /** Format: date-time */
            cancelledAt: string | null;
            /** Format: int64 */
            version: number;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
            collections: components["schemas"]["CollectionTaskViewsTaskCollectionView"][];
        };
        CollectionTaskViewsTripCandidateView: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            tripNumber: string;
            /** Format: date */
            planningDate: string;
            /** @enum {string} */
            status: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
            /** Format: uuid */
            stopId: string;
            /** Format: int32 */
            stopSequence: number;
            driverName: string | null;
            carrierName: string | null;
        };
        ColumnMapping: {
            field?: string;
            column?: string;
            /** @enum {string} */
            transform?: "NONE" | "UPPERCASE" | "TITLE_CASE" | "DISTRICT" | "RANGE_START" | "RANGE_END" | "SPLIT_FIRST_NAME" | "SPLIT_LAST_NAME" | "LATLNG_LAT" | "LATLNG_LNG" | "DIGITS" | "TONNES_TO_KG" | "GRAMS_TO_KG" | "LITRES_TO_M3" | "CM3_TO_M3" | "HOURS_TO_MINUTES" | "SECONDS_TO_MINUTES";
            constant?: string;
            /** @enum {string} */
            confidence?: "HIGH" | "MEDIUM" | "LOW";
            /** @enum {string} */
            source?: "AI" | "PRESET" | "MANUAL";
            reason?: string;
        };
        ColumnProfile: {
            column?: string;
            shape?: string;
            /** Format: int32 */
            filled?: number;
            /** Format: int32 */
            distinct?: number;
            samples?: string[];
        };
        CompanyAccessView: {
            /** Format: uuid */
            id: string;
            code: string;
            name: string;
            timeZone: string;
            defaultCountry: string;
            organization: components["schemas"]["OrganizationView"];
            permissions: string[];
            capabilities: string[];
            /** Format: uuid */
            carrierId: string | null;
            carrierName: string | null;
            /** Format: uuid */
            driverId: string | null;
            driverName: string | null;
            operationalStatus: components["schemas"]["OperationalStatusView"];
        };
        CompanyCreateRequest: {
            code: string;
            name: string;
            taxIdentifier?: string;
            timeZone: string;
        };
        CompanyLoadGeometryView: {
            referenceHeightM: number;
            /** @enum {string} */
            referenceHeightSource: "COMPANY" | "DEPLOYMENT";
            floorFillFactor: number;
            /** @enum {string} */
            floorFillFactorSource: "COMPANY" | "DEPLOYMENT";
        };
        CompanyProfileRequest: {
            name: string;
            taxIdentifier?: string;
            timeZone: string;
            defaultCountry: string;
            orderNumberPrefix: string;
            shipmentNumberPrefix: string;
            /** @enum {string} */
            dispatchConfirmationMode?: "MANUAL" | "EXTERNAL_REQUIRED" | "HYBRID";
            /** @enum {string} */
            accrualTrigger?: "DISPATCHED" | "DELIVERED";
            /** @enum {string} */
            costAllocationBasis?: "WEIGHT" | "EFFECTIVE_VOLUME" | "FLOOR_AREA" | "PALLETS" | "STOPS" | "EQUAL";
            /** @enum {string} */
            trackingPlateDisplay?: "MASKED" | "HIDDEN";
        };
        CompanyProfileView: {
            /** Format: uuid */
            id: string;
            code: string;
            name: string;
            taxIdentifier: string | null;
            timeZone: string;
            active: boolean;
            organization: components["schemas"]["OrganizationView"];
            organizationActive: boolean;
            canCreateCompany: boolean;
            settings: components["schemas"]["CompanySettingsView"];
        };
        CompanySettingsView: {
            defaultCountry: string;
            orderNumberPrefix: string;
            shipmentNumberPrefix: string;
            /** @enum {string} */
            dispatchConfirmationMode: "MANUAL" | "EXTERNAL_REQUIRED" | "HYBRID";
            /** @enum {string} */
            accrualTrigger: "DISPATCHED" | "DELIVERED";
            /** @enum {string|null} */
            costAllocationBasis: "WEIGHT" | "EFFECTIVE_VOLUME" | "FLOOR_AREA" | "PALLETS" | "STOPS" | "EQUAL" | null;
            /** @enum {string} */
            trackingPlateDisplay: "MASKED" | "HIDDEN";
        };
        ComplianceFinding: {
            /** @enum {string} */
            subject: "VEHICLE" | "DRIVER";
            /** Format: uuid */
            subjectId: string;
            subjectCode: string;
            /** @enum {string} */
            documentType: "REGISTRATION" | "TECHNICAL_INSPECTION" | "MANDATORY_INSURANCE" | "OPERATING_PERMIT" | "CARGO_INSURANCE" | "VEHICLE_OTHER" | "MEDICAL_CERTIFICATE" | "DEFENSIVE_DRIVING_COURSE" | "DRIVER_OTHER";
            /** @enum {string} */
            status: "UNRECORDED" | "VALID" | "EXPIRING_SOON" | "EXPIRED";
            /** Format: date */
            expiresOn: string | null;
            /** Format: uuid */
            documentId: string | null;
            documentNumber: string | null;
            onFile: boolean;
            blocking: boolean;
        };
        ConnectionTestView: {
            ok: boolean;
            message: string;
            /** Format: int32 */
            pendingDeliveries: number | null;
        };
        ConnectorPollResult: {
            /** Format: int32 */
            read: number;
            /** Format: int32 */
            created: number;
            /** Format: int32 */
            updated: number;
            /** Format: int32 */
            held: number;
            /** Format: int32 */
            skipped: number;
            /** Format: int32 */
            failed: number;
            /** Format: int32 */
            duplicates: number;
            /** Format: int32 */
            writtenBack: number;
            cursor: string | null;
            error: string | null;
        };
        ControlTowerAdvisoryView: {
            /** @enum {string} */
            type: "SETTLEMENT_DISCREPANCY_OPEN" | "STOP_ETA_MISSES_WINDOW" | "DISPATCH_MISMATCH" | "AWAITING_WAREHOUSE_DISPATCH" | "EXTERNAL_DISPATCH_UNMATCHED" | "ORDER_HOLD_ON_COMMITTED_TRIP";
            /** Format: uuid */
            tripId: string | null;
            shipmentNumber: string | null;
            /** Format: uuid */
            sourceId: string | null;
            amount: number | null;
            currency: string | null;
            detail: string;
        };
        ControlTowerBlockerView: {
            /** Format: uuid */
            tripId: string;
            /** Format: int32 */
            tripNumber: number;
            shipmentNumber: string;
            /** @enum {string} */
            reason: "AWAITING_CARRIER_VEHICLE" | "VEHICLE_UNAVAILABLE" | "DRIVER_UNAVAILABLE";
            detail: string;
        };
        ControlTowerExceptionView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string | null;
            /** @enum {string|null} */
            tripStatus: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED" | null;
            /** Format: uuid */
            tripStopId: string | null;
            /** @enum {string} */
            exceptionType: "TRAFFIC_DELAY" | "VEHICLE_BREAKDOWN" | "CUSTOMER_CLOSED" | "DELIVERY_REJECTED" | "ADDRESS_NOT_FOUND" | "DELIVERY_FAILED" | "OTHER" | "LOAD_DISCREPANCY";
            /** Format: date-time */
            reportedAt: string;
            notes: string | null;
        };
        ControlTowerFilter: {
            /** Format: date */
            date?: string;
            /** Format: uuid */
            originId?: string;
            /** Format: uuid */
            carrierId?: string;
            /** @enum {string} */
            status?: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
        };
        ControlTowerStopView: {
            /** Format: uuid */
            stopId: string;
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string | null;
            /** Format: int32 */
            sequence: number;
            /** Format: uuid */
            destinationId: string;
            destinationCode: string | null;
            destinationName: string | null;
            /** @enum {string} */
            executionStatus: "PENDING" | "ARRIVED" | "IN_SERVICE" | "COMPLETED" | "SKIPPED" | "FAILED";
            serviceWindowStart: string | null;
            serviceWindowEnd: string | null;
            /** Format: date-time */
            windowEndsAt: string | null;
            /** Format: int64 */
            minutesPastWindow: number | null;
            /** Format: date-time */
            actualArrivalAt: string | null;
            vehicleLicensePlate: string | null;
        };
        ControlTowerSummaryView: {
            /** Format: int64 */
            tripsDraft: number;
            /** Format: int64 */
            tripsScheduled: number;
            /** Format: int64 */
            tripsInTransit: number;
            /** Format: int64 */
            tripsCompleted: number;
            /** Format: int64 */
            tripsCancelled: number;
            /** Format: int64 */
            tripsDepartedLate: number;
            /** Format: int64 */
            tripsOverdue: number;
            /** Format: int64 */
            openExceptions: number;
            /** Format: int64 */
            outstandingStops: number;
            /** Format: int64 */
            stopsPastWindow: number;
            /** Format: int64 */
            ordersUnplanned: number | null;
            /** Format: int64 */
            blockedShipments: number;
            /** Format: int64 */
            openAdvisories: number;
        };
        ControlTowerTripView: {
            trip: components["schemas"]["TripView"];
            /** @enum {string} */
            departureTimeliness: "NOT_APPLICABLE" | "NOT_SCHEDULED" | "SCHEDULED" | "OVERDUE" | "ON_TIME" | "LATE";
            /** Format: int64 */
            departureDelayMinutes: number | null;
            /** Format: int32 */
            stopsTotal: number;
            /** Format: int32 */
            stopsResolved: number;
            /** Format: int32 */
            stopsPastWindow: number;
            /** Format: int32 */
            nextStopSequence: number | null;
            /** Format: date-time */
            nextStopDueAt: string | null;
            /** Format: int64 */
            openExceptions: number;
        };
        ControlTowerView: {
            /** Format: date */
            date: string;
            /** Format: date-time */
            generatedAt: string;
            summary: components["schemas"]["ControlTowerSummaryView"];
            workload: components["schemas"]["ControlTowerWorkloadView"][];
            openExceptions: components["schemas"]["ControlTowerExceptionView"][];
            outstandingStops: components["schemas"]["ControlTowerStopView"][];
            blockers: components["schemas"]["ControlTowerBlockerView"][];
            advisories: components["schemas"]["ControlTowerAdvisoryView"][];
        };
        ControlTowerWorkloadView: {
            trip: components["schemas"]["TripView"];
            percentUsed: number | null;
        };
        CostAllocationView: {
            /** Format: uuid */
            tripId: string;
            current: components["schemas"]["CostAllocationViewRunView"] | null;
            versions: components["schemas"]["CostAllocationViewRunView"][];
        };
        CostAllocationViewLineView: {
            /** Format: uuid */
            orderId: string;
            orderNumber: string;
            customerLabel: string | null;
            destinationLabel: string | null;
            weightKg: number;
            volumeM3: number;
            pallets: number;
            floorAreaM2: number;
            basisQuantity: number | null;
            share: number | null;
            allocatedAmount: number | null;
            /** @enum {string|null} */
            reason: "NO_BASIS" | "NO_MEASURABLE_ORDER" | "NO_ORDERS" | null;
        };
        CostAllocationViewRunView: {
            /** Format: uuid */
            id: string;
            /** Format: int32 */
            version: number;
            /** @enum {string} */
            basis: "WEIGHT" | "EFFECTIVE_VOLUME" | "FLOOR_AREA" | "PALLETS" | "STOPS" | "EQUAL";
            /** @enum {string} */
            costSource: "INVOICED" | "ACTUAL" | "ESTIMATED";
            currency: string;
            costAmount: number;
            allocatedAmount: number;
            /** Format: int32 */
            orderCount: number;
            /** Format: int32 */
            unallocatedOrderCount: number;
            /** @enum {string|null} */
            unallocatedReason: "NO_BASIS" | "NO_MEASURABLE_ORDER" | "NO_ORDERS" | null;
            /** Format: date */
            serviceDate: string;
            shipmentNumber: string | null;
            routeLabel: string | null;
            /** @enum {string} */
            trigger: "TRIP_EXECUTED" | "TRIP_COST_CLOSED" | "INVOICE_APPROVED" | "MANUAL";
            /** Format: date-time */
            computedAt: string;
            /** Format: uuid */
            computedBy: string | null;
            /** Format: date-time */
            supersededAt: string | null;
            lines: components["schemas"]["CostAllocationViewLineView"][];
        };
        CostToServeView: {
            /** Format: date */
            from: string;
            /** Format: date */
            to: string;
            /** @enum {string} */
            groupBy: "CUSTOMER" | "DESTINATION" | "ROUTE";
            /** @enum {string} */
            basis: "WEIGHT" | "EFFECTIVE_VOLUME" | "FLOOR_AREA" | "PALLETS" | "STOPS" | "EQUAL";
            marginAvailable: boolean;
            marginNote: string;
            totals: components["schemas"]["CostToServeViewTotals"][];
            groups: components["schemas"]["CostToServeViewGroup"][];
        };
        CostToServeViewGroup: {
            key: string | null;
            label: string | null;
            currency: string;
            /** Format: int64 */
            trips: number;
            /** Format: int64 */
            orders: number;
            /** Format: int64 */
            unallocatedOrders: number;
            cost: number;
            weightKg: number;
            volumeM3: number;
            costPerKg: number | null;
            costPerM3: number | null;
            costPerOrder: number | null;
        };
        CostToServeViewTotals: {
            currency: string;
            /** Format: int64 */
            trips: number;
            cost: number;
            allocated: number;
            /** Format: int64 */
            tripsNotAllocated: number;
            /** Format: int64 */
            unallocatedOrders: number;
            /** Format: int64 */
            invoicedTrips: number;
            /** Format: int64 */
            actualTrips: number;
            /** Format: int64 */
            estimatedTrips: number;
            costPerKg: number | null;
        };
        CrossCheck: {
            code?: string;
            /** @enum {string} */
            status?: "MATCH" | "MISMATCH" | "INVALID" | "NOT_FOUND" | "INFO";
            field?: string;
            documentValue?: string;
            tmsValue?: string;
            /** Format: uuid */
            referenceId?: string;
            problem?: boolean;
        };
        CustomerNotificationViewsContactRequest: {
            phone?: string;
            optedOut?: boolean;
            /** Format: int64 */
            version?: number;
            contactEmail?: string;
        };
        CustomerNotificationViewsContactView: {
            /** Format: uuid */
            orderId: string;
            phone: string | null;
            optedOut: boolean;
            /** Format: int64 */
            version: number | null;
            destinationContactName: string | null;
            destinationContactPhone: string | null;
            contactEmail: string | null;
            destinationContactEmail: string | null;
        };
        CustomerNotificationViewsNotificationFilter: {
            /** @enum {string} */
            status?: "QUEUED" | "SENT" | "FAILED" | "SKIPPED";
            /** @enum {string} */
            eventType?: "TRIP_DISPATCHED" | "ETA_UPDATED" | "DRIVER_NEARBY" | "DRIVER_ARRIVED" | "DELIVERED" | "PARTIALLY_DELIVERED" | "DELIVERY_FAILED";
            /** Format: uuid */
            orderId?: string;
            /** Format: date */
            from?: string;
            /** Format: date */
            to?: string;
        };
        CustomerNotificationViewsNotificationView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            orderId: string;
            orderNumber: string | null;
            /** Format: uuid */
            tripId: string | null;
            shipmentNumber: string | null;
            /** Format: uuid */
            stopId: string | null;
            /** @enum {string} */
            eventType: "TRIP_DISPATCHED" | "ETA_UPDATED" | "DRIVER_NEARBY" | "DRIVER_ARRIVED" | "DELIVERED" | "PARTIALLY_DELIVERED" | "DELIVERY_FAILED";
            /** @enum {string} */
            channel: "WHATSAPP" | "SMS" | "EMAIL";
            recipientMasked: string | null;
            /** @enum {string} */
            status: "QUEUED" | "SENT" | "FAILED" | "SKIPPED";
            /** @enum {string|null} */
            skipReason: "NO_RECIPIENT" | "INVALID_PHONE" | "INVALID_EMAIL" | "OPTED_OUT" | "CHANNEL_NOT_SUPPORTED" | "POLICY_DISABLED" | null;
            body: string | null;
            provider: string | null;
            providerMessageId: string | null;
            /** Format: int32 */
            attempts: number;
            lastError: string | null;
            /** Format: date-time */
            occurredAt: string;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            sentAt: string | null;
            /** Format: date-time */
            nextAttemptAt: string | null;
            hasTrackingLink: boolean;
        };
        CustomerNotificationViewsPlaceholder: {
            key: string;
            sample: string;
        };
        CustomerNotificationViewsPolicyRequest: {
            enabled: boolean;
            /** @enum {string} */
            channel?: "WHATSAPP" | "SMS" | "EMAIL";
            /** @enum {string} */
            recipientRule: "DESTINATION_CONTACT" | "ORDER_CONTACT" | "ORDER_THEN_DESTINATION";
            templateBody: string;
            templateKey?: string;
            includeTrackingLink?: boolean;
            /** Format: int32 */
            etaThresholdMinutes?: number;
            /** Format: int64 */
            version?: number;
            channels?: ("WHATSAPP" | "SMS" | "EMAIL")[];
        };
        CustomerNotificationViewsPolicyView: {
            /** @enum {string} */
            eventType: "TRIP_DISPATCHED" | "ETA_UPDATED" | "DRIVER_NEARBY" | "DRIVER_ARRIVED" | "DELIVERED" | "PARTIALLY_DELIVERED" | "DELIVERY_FAILED";
            configured: boolean;
            enabled: boolean;
            /** @enum {string} */
            channel: "WHATSAPP" | "SMS" | "EMAIL";
            /** @enum {string} */
            recipientRule: "DESTINATION_CONTACT" | "ORDER_CONTACT" | "ORDER_THEN_DESTINATION";
            templateBody: string;
            defaultTemplateBody: string;
            templateKey: string | null;
            includeTrackingLink: boolean;
            /** Format: int32 */
            etaThresholdMinutes: number | null;
            /** Format: int64 */
            version: number | null;
            /** Format: date-time */
            updatedAt: string | null;
            channels: ("WHATSAPP" | "SMS" | "EMAIL")[];
            suggestedTemplateKey: string;
            emailTemplateKey: string;
        };
        CustomerNotificationViewsSettingsView: {
            provider: string;
            providerReady: boolean;
            dispatchEnabled: boolean;
            placeholders: components["schemas"]["CustomerNotificationViewsPlaceholder"][];
            policies: components["schemas"]["CustomerNotificationViewsPolicyView"][];
            emailProvider: string;
            emailProviderReady: boolean;
        };
        CustomerNotificationViewsSummaryView: {
            /** Format: int64 */
            queued: number;
            /** Format: int64 */
            sent: number;
            /** Format: int64 */
            failed: number;
            /** Format: int64 */
            skipped: number;
        };
        DelayRiskCalibrationBucket: {
            label?: string;
            /** Format: double */
            from?: number;
            /** Format: double */
            to?: number;
            /** Format: int32 */
            stops?: number;
            /** Format: double */
            meanPredicted?: number;
            /** Format: double */
            actualRate?: number;
        };
        DelayRiskCalibrationSummary: {
            /** Format: int32 */
            stops?: number;
            /** Format: int32 */
            late?: number;
            /** Format: double */
            brierScore?: number;
            /** Format: double */
            baseRateBrier?: number;
            bands?: components["schemas"]["DelayRiskCalibrationBucket"][];
            bins?: components["schemas"]["DelayRiskCalibrationBucket"][];
        };
        DelayRiskPredictorFactor: {
            /** @enum {string} */
            code?: "CARRIER" | "CARRIER_ZONE" | "DESTINATION" | "ROUTE" | "VEHICLE_TYPE" | "WEEKDAY" | "HOUR_BUCKET" | "PLAN_SLACK" | "RUNNING_DELAY" | "OPEN_INCIDENTS" | "LEG_SLOWNESS";
            value?: string;
            label?: string;
            secondaryLabel?: string;
            /** Format: double */
            lateRate?: number;
            /** Format: int32 */
            sampleSize?: number;
            /** Format: double */
            weight?: number;
            /** Format: int64 */
            minutes?: number;
            /** Format: double */
            ratio?: number;
        };
        DelayRiskViewsBacktestView: {
            /** Format: date */
            from?: string;
            /** Format: date */
            to?: string;
            /** Format: date */
            trainFrom?: string;
            /** Format: date */
            trainTo?: string;
            /** Format: int32 */
            trainSampleSize?: number;
            /** @enum {string} */
            provenance?: "HISTORY" | "RULE";
            calibration?: components["schemas"]["DelayRiskCalibrationSummary"];
        };
        DelayRiskViewsFitView: {
            /** Format: date-time */
            fittedAt?: string;
            /** Format: date */
            windowFrom?: string;
            /** Format: date */
            windowTo?: string;
            /** Format: int32 */
            sampleSize?: number;
            /** Format: int32 */
            lateCount?: number;
            /** Format: double */
            baseRate?: number;
            /** Format: double */
            lambda?: number;
            /** Format: double */
            offset?: number;
            /** Format: int32 */
            destinationsMeasured?: number;
            /** @enum {string} */
            provenance?: "HISTORY" | "RULE";
            /** Format: int32 */
            minSamples?: number;
        };
        DelayRiskViewsModelInfo: {
            /** @enum {string} */
            provenance?: "HISTORY" | "RULE";
            /** Format: int32 */
            sampleSize?: number;
            /** Format: int32 */
            lateCount?: number;
            /** Format: double */
            baseRate?: number;
            /** Format: date-time */
            fittedAt?: string;
            /** Format: date */
            windowFrom?: string;
            /** Format: date */
            windowTo?: string;
            /** Format: int32 */
            minSamples?: number;
        };
        DelayRiskViewsStopRisk: {
            /** Format: uuid */
            stopId?: string;
            /** Format: int32 */
            sequence?: number;
            /** Format: uuid */
            destinationId?: string;
            destinationCode?: string;
            destinationName?: string;
            executionStatus?: string;
            windowStart?: string;
            windowEnd?: string;
            /** Format: date-time */
            plannedEtaAt?: string;
            /** Format: date-time */
            projectedArrivalAt?: string;
            /** Format: double */
            probability?: number;
            /** @enum {string} */
            band?: "LOW" | "MEDIUM" | "HIGH";
            /** Format: int64 */
            expectedDelayMinutes?: number;
            /** @enum {string} */
            provenance?: "HISTORY" | "RULE";
            /** Format: int32 */
            sampleSize?: number;
            factors?: components["schemas"]["DelayRiskPredictorFactor"][];
        };
        DelayRiskViewsTripRisk: {
            /** Format: uuid */
            tripId?: string;
            shipmentNumber?: string;
            tripStatus?: string;
            carrierName?: string;
            /** Format: double */
            probability?: number;
            /** @enum {string} */
            band?: "LOW" | "MEDIUM" | "HIGH";
            /** Format: int64 */
            expectedDelayMinutes?: number;
            /** @enum {string} */
            provenance?: "HISTORY" | "RULE";
            /** Format: int32 */
            sampleSize?: number;
            /** Format: uuid */
            worstStopId?: string;
            /** Format: int32 */
            worstStopSequence?: number;
            worstStopName?: string;
            factors?: components["schemas"]["DelayRiskPredictorFactor"][];
            /** Format: int64 */
            runningDelayMinutes?: number;
            liveEstimate?: boolean;
            stops?: components["schemas"]["DelayRiskViewsStopRisk"][];
        };
        DelayRiskViewsTripsView: {
            /** Format: date */
            date?: string;
            /** Format: date-time */
            generatedAt?: string;
            model?: components["schemas"]["DelayRiskViewsModelInfo"];
            trips?: components["schemas"]["DelayRiskViewsTripRisk"][];
        };
        DeliveryEvidenceView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            evidenceType: "SIGNATURE" | "PHOTO" | "DOCUMENT" | "VIDEO";
            contentType: string;
            /** Format: int64 */
            sizeBytes: number;
            checksumSha256: string;
            originalFilename: string | null;
            /** Format: date-time */
            capturedAt: string | null;
            /** Format: date-time */
            uploadedAt: string;
        };
        DeliveryResultRequest: {
            /** @enum {string} */
            result: "DELIVERED" | "PARTIAL" | "REJECTED" | "FAILED" | "NOT_ATTEMPTED";
            /** Format: date-time */
            deliveredAt?: string;
            receiverName?: string;
            receiverDocument?: string;
            notes?: string;
            quantities?: components["schemas"]["DeliveryResultRequestDeliveryQuantitiesRequest"];
            refusedLines?: components["schemas"]["DeliveryResultRequestRefusedLineRequest"][];
        };
        DeliveryResultRequestDeliveryQuantitiesRequest: {
            attemptedWeightKg: number;
            attemptedVolumeM3: number;
            attemptedPallets: number;
            deliveredWeightKg: number;
            deliveredVolumeM3: number;
            deliveredPallets: number;
            refusedWeightKg: number;
            refusedVolumeM3: number;
            refusedPallets: number;
        };
        DeliveryResultRequestRefusedLineRequest: {
            /** Format: uuid */
            orderLineId: string;
            quantity: number;
            notes?: string;
        };
        DeliverySurveySummaryView: {
            /** Format: int64 */
            count: number;
            averageRating: number | null;
            distribution: {
                [key: string]: number;
            };
            /** Format: int64 */
            promoters: number;
            /** Format: int64 */
            passives: number;
            /** Format: int64 */
            detractors: number;
            /** Format: int32 */
            score: number | null;
            recent: components["schemas"]["DeliverySurveySummaryViewRecent"][];
        };
        DeliverySurveySummaryViewRecent: {
            /** Format: uuid */
            orderId: string;
            orderNumber: string;
            /** Format: int32 */
            rating: number;
            comment: string | null;
            /** Format: date-time */
            createdAt: string;
        };
        DiscrepancyExplanationView: {
            /** Format: uuid */
            discrepancyId?: string;
            /** Format: uuid */
            invoiceId?: string;
            /** @enum {string} */
            type?: "TOTAL_AMOUNT" | "LINE_AMOUNT" | "UNMATCHED_TRIP" | "DUPLICATE_INVOICE" | "CURRENCY_MISMATCH" | "MISSING_EXPECTED_COST" | "PENALTY";
            expectedAmount?: number;
            invoicedAmount?: number;
            differenceAmount?: number;
            currency?: string;
            /** @enum {string} */
            baselineRecommendation?: "APPROVE" | "REJECT" | "REQUEST_CREDIT_NOTE" | "INVESTIGATE";
            baselineReason?: string;
            /** @enum {string} */
            aiStatus?: "GENERATED" | "INSTALLATION_DISABLED" | "NOT_CONFIGURED" | "FEATURE_DISABLED" | "COMPANY_DISABLED" | "BUDGET_EXHAUSTED" | "REFUSED" | "TRUNCATED" | "FAILED" | "NOTHING_TO_NARRATE";
            aiModel?: string;
            aiCached?: boolean;
            summary?: string;
            likelyCauses?: string[];
            /** @enum {string} */
            recommendation?: "APPROVE" | "REJECT" | "REQUEST_CREDIT_NOTE" | "INVESTIGATE";
            confidence?: string;
            /** Format: date-time */
            generatedAt?: string;
        };
        DispatchConfirmationResponseV1: {
            /** Format: uuid */
            id?: string;
            dispatchReference?: string;
            /** Format: int32 */
            revision?: number;
            outcome?: string;
            transportReference?: string;
            verificationStatus?: string;
            discrepancies?: components["schemas"]["DispatchConfirmationResponseV1Discrepancy"][];
        };
        DispatchConfirmationResponseV1Discrepancy: {
            code?: string;
            severity?: string;
            orderReference?: string;
            /** Format: int32 */
            lineNumber?: number;
            planned?: number;
            dispatched?: number;
            uom?: string;
            detail?: string;
        };
        DispatchConfirmationResultDiscrepancy: {
            code: string;
            severity: string;
            orderReference: string | null;
            /** Format: int32 */
            lineNumber: number | null;
            planned: number | null;
            dispatched: number | null;
            uom: string | null;
            detail: string | null;
        };
        DocumentDeliveryDetailView: {
            delivery: components["schemas"]["DocumentDeliveryRowView"];
            events: components["schemas"]["DocumentDeliveryEventView"][];
            evidence: components["schemas"]["DocumentEvidenceView"][];
        };
        DocumentDeliveryEventView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            eventType: "REPORTED" | "RETURNED";
            /** @enum {string|null} */
            status: "PENDING" | "DELIVERED" | "REJECTED" | "NOT_DELIVERED" | null;
            /** @enum {string|null} */
            reasonCode: "CUSTOMER_ABSENT" | "CUSTOMER_REFUSED" | "CUSTOMER_CLOSED" | "ADDRESS_NOT_FOUND" | "DOCUMENT_ERROR" | "GOODS_REJECTED" | "OTHER" | null;
            remark: string | null;
            /** Format: date-time */
            reportedAt: string | null;
            actorName: string | null;
            /** Format: date-time */
            recordedAt: string;
        };
        DocumentDeliveryRowView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** @enum {string} */
            tripStatus: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
            /** Format: date-time */
            dispatchedAt: string | null;
            /** Format: uuid */
            carrierId: string | null;
            carrierName: string | null;
            vehicleLicensePlate: string | null;
            driverName: string | null;
            /** Format: uuid */
            documentId: string;
            /** @enum {string} */
            documentType: "INVOICE" | "DELIVERY_NOTE" | "REMISSION_GUIDE" | "GRE_REMITENTE" | "GRE_TRANSPORTISTA" | "OTHER";
            documentNumber: string;
            orderNumbers: string[];
            customerName: string | null;
            /** @enum {string} */
            status: "PENDING" | "DELIVERED" | "REJECTED" | "NOT_DELIVERED";
            /** @enum {string|null} */
            reasonCode: "CUSTOMER_ABSENT" | "CUSTOMER_REFUSED" | "CUSTOMER_CLOSED" | "ADDRESS_NOT_FOUND" | "DOCUMENT_ERROR" | "GOODS_REJECTED" | "OTHER" | null;
            remark: string | null;
            /** Format: date-time */
            reportedAt: string | null;
            /** Format: date-time */
            recordedAt: string | null;
            recordedByName: string | null;
            /** Format: date-time */
            returnedAt: string | null;
            returnedByName: string | null;
            /** Format: int32 */
            evidenceCount: number;
            /** @enum {string|null} */
            inconsistency: "DOCUMENT_DELIVERED_GOODS_FAILED" | "GOODS_DELIVERED_DOCUMENT_NOT" | null;
        };
        DocumentDeliverySummaryView: {
            /** Format: int64 */
            total: number;
            /** Format: int64 */
            pending: number;
            /** Format: int64 */
            delivered: number;
            /** Format: int64 */
            rejected: number;
            /** Format: int64 */
            notDelivered: number;
            /** Format: int64 */
            returned: number;
            /** Format: int64 */
            awaitingReturn: number;
            /** Format: int64 */
            inconsistent: number;
            byCarrier: components["schemas"]["CarrierDocumentTotalsView"][];
        };
        DocumentEvidenceRefView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            evidenceType: "PHOTO" | "SIGNATURE";
            contentType: string;
            /** Format: date-time */
            uploadedAt: string;
        };
        DocumentEvidenceView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            evidenceType: "PHOTO" | "SIGNATURE";
            contentType: string;
            /** Format: int64 */
            sizeBytes: number;
            originalFilename: string | null;
            /** Format: date-time */
            uploadedAt: string;
            uploadedByName: string | null;
        };
        DocumentExtractionView: {
            /** @enum {string} */
            documentType?: "INVOICE" | "REMISSION_GUIDE" | "SIGNED_CARGO";
            /** @enum {string} */
            aiStatus?: "GENERATED" | "INSTALLATION_DISABLED" | "NOT_CONFIGURED" | "FEATURE_DISABLED" | "COMPANY_DISABLED" | "BUDGET_EXHAUSTED" | "REFUSED" | "TRUNCATED" | "FAILED" | "NOTHING_TO_NARRATE";
            aiModel?: string;
            aiCached?: boolean;
            fields?: {
                [key: string]: components["schemas"]["DocumentExtractionViewFieldView"];
            };
            lines?: components["schemas"]["DocumentExtractionViewLineView"][];
            warnings?: components["schemas"]["DocumentExtractionViewWarning"][];
            crossChecks?: components["schemas"]["CrossCheck"][];
            notes?: string[];
            /** Format: uuid */
            suggestedCarrierId?: string;
            suggestedCarrierName?: string;
            /** Format: date-time */
            generatedAt?: string;
        };
        DocumentExtractionViewFieldView: {
            value?: string;
            /** Format: double */
            confidence?: number;
        };
        DocumentExtractionViewLineView: {
            description?: string;
            shipmentReference?: string;
            /** Format: uuid */
            tripId?: string;
            shipmentNumber?: string;
            quantity?: number;
            unitAmount?: number;
            lineAmount?: number;
        };
        DocumentExtractionViewWarning: {
            code?: string;
            field?: string;
        };
        DocumentReturnRequest: {
            remark?: string;
        };
        DriverAppSettingsServiceDriverAppSettingsRequest: {
            /** @enum {string} */
            loadCheckMode?: "OFF" | "OPTIONAL" | "REQUIRED";
            driverCanStartTrip?: boolean;
            /** @enum {string} */
            driverStopReorder?: "FREE" | "APPROVAL" | "DISABLED";
        };
        DriverAppSettingsServiceDriverAppSettingsView: {
            /** @enum {string} */
            loadCheckMode: "OFF" | "OPTIONAL" | "REQUIRED";
            driverCanStartTrip: boolean;
            /** @enum {string} */
            driverStopReorder: "FREE" | "APPROVAL" | "DISABLED";
        };
        DriverFilter: {
            code?: string;
            name?: string;
            /** Format: uuid */
            carrierId?: string;
            /** @enum {string} */
            licenseStatus?: "UNRECORDED" | "VALID" | "EXPIRING_SOON" | "EXPIRED";
            active?: boolean;
        };
        DriverLoginPortDriverLogin: {
            /** Format: uuid */
            membershipId: string;
            /** Format: uuid */
            appUserId: string;
            fullName: string;
            email: string;
            active: boolean;
        };
        DriverRequest: {
            code: string;
            firstName: string;
            lastName: string;
            documentType: string;
            documentNumber: string;
            phone?: string;
            licenseNumber: string;
            licenseCategory?: string;
            /** Format: date */
            licenseExpiresOn?: string;
            /** Format: uuid */
            carrierId?: string;
        };
        DriverScorecardView: {
            /** Format: date */
            from: string;
            /** Format: date */
            to: string;
            /** Format: int64 */
            days: number;
            /** Format: date-time */
            generatedAt: string;
            codVisible: boolean;
            drivers: components["schemas"]["DriverScorecardViewDriverRow"][];
            carriers: components["schemas"]["DriverScorecardViewCarrierRollup"][];
        };
        DriverScorecardViewCarrierRollup: {
            /** Format: uuid */
            carrierId: string | null;
            carrierName: string | null;
            /** Format: int64 */
            drivers: number;
            /** Format: int64 */
            trips: number;
            /** Format: int64 */
            stops: number;
            onTimePercent: number | null;
            inWindowPercent: number | null;
            deliverySuccessPercent: number | null;
            podCompletePercent: number | null;
            surveyAverage: number | null;
            score: number | null;
        };
        DriverScorecardViewCodFigure: {
            currency: string;
            /** Format: int64 */
            orders: number;
            due: number;
            covered: number;
            difference: number;
        };
        DriverScorecardViewDriverRow: {
            /** Format: uuid */
            driverId: string;
            driverCode: string | null;
            driverName: string | null;
            /** Format: uuid */
            carrierId: string | null;
            carrierName: string | null;
            /** Format: int64 */
            trips: number;
            /** Format: int64 */
            stops: number;
            /** Format: int64 */
            arrivalsMeasured: number;
            /** Format: int64 */
            arrivalsOnTime: number;
            onTimePercent: number | null;
            /** Format: int64 */
            windowsMeasured: number;
            /** Format: int64 */
            windowsHit: number;
            inWindowPercent: number | null;
            /** Format: int64 */
            deliveries: number;
            /** Format: int64 */
            delivered: number;
            /** Format: int64 */
            partial: number;
            /** Format: int64 */
            failed: number;
            /** Format: int64 */
            notAttempted: number;
            deliverySuccessPercent: number | null;
            failureReasons: components["schemas"]["DriverScorecardViewFailureReasonCount"][];
            /** Format: int64 */
            loadChecks: number;
            /** Format: int64 */
            loadChecksWithDiscrepancy: number;
            /** Format: int64 */
            loadDiscrepancyLines: number;
            /** Format: int64 */
            podHandovers: number;
            /** Format: int64 */
            podWithPhoto: number;
            /** Format: int64 */
            podWithSignature: number;
            /** Format: int64 */
            podComplete: number;
            podCompletePercent: number | null;
            /** Format: int64 */
            surveys: number;
            surveyAverage: number | null;
            /** Format: int64 */
            kmTripsMeasured: number;
            plannedKm: number | null;
            drivenKm: number | null;
            kmDeviationPercent: number | null;
            cod: components["schemas"]["DriverScorecardViewCodFigure"][] | null;
            score: number | null;
            /** Format: int32 */
            rank: number | null;
        };
        DriverScorecardViewFailureReasonCount: {
            /** @enum {string} */
            reason: "TRAFFIC_DELAY" | "VEHICLE_BREAKDOWN" | "CUSTOMER_CLOSED" | "DELIVERY_REJECTED" | "ADDRESS_NOT_FOUND" | "DELIVERY_FAILED" | "OTHER" | "LOAD_DISCREPANCY";
            /** Format: int64 */
            count: number;
        };
        DriverScorecardViewTripRow: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** Format: date */
            planningDate: string;
            /** @enum {string} */
            status: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
            /** Format: int64 */
            stops: number;
            /** Format: int64 */
            arrivalsMeasured: number;
            /** Format: int64 */
            arrivalsOnTime: number;
            /** Format: int64 */
            delivered: number;
            /** Format: int64 */
            partial: number;
            /** Format: int64 */
            failed: number;
            /** Format: int64 */
            podHandovers: number;
            /** Format: int64 */
            podComplete: number;
            plannedKm: number | null;
            drivenKm: number | null;
            surveyAverage: number | null;
            loadDiscrepancy: boolean;
        };
        DriverScorecardViewTripsView: {
            /** Format: uuid */
            driverId: string;
            driverName: string | null;
            /** Format: date */
            from: string;
            /** Format: date */
            to: string;
            truncated: boolean;
            trips: components["schemas"]["DriverScorecardViewTripRow"][];
        };
        DriverShiftRequest: {
            /** @enum {string} */
            dayOfWeek: "MONDAY" | "TUESDAY" | "WEDNESDAY" | "THURSDAY" | "FRIDAY" | "SATURDAY" | "SUNDAY";
            startsAt: string;
            endsAt: string;
        };
        DriverShiftView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            driverId: string;
            /** @enum {string} */
            dayOfWeek: "MONDAY" | "TUESDAY" | "WEDNESDAY" | "THURSDAY" | "FRIDAY" | "SATURDAY" | "SUNDAY";
            startsAt: string;
            endsAt: string;
        };
        DriverView: {
            /** Format: uuid */
            id: string;
            code: string;
            firstName: string;
            lastName: string;
            fullName: string;
            documentType: string;
            documentNumber: string;
            phone: string | null;
            licenseNumber: string;
            licenseCategory: string | null;
            /** Format: date */
            licenseExpiresOn: string | null;
            /** @enum {string} */
            licenseStatus: "UNRECORDED" | "VALID" | "EXPIRING_SOON" | "EXPIRED";
            /** Format: uuid */
            carrierId: string | null;
            carrierCode: string | null;
            carrierBusinessName: string | null;
            active: boolean;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
            linkedUser: components["schemas"]["DriverLoginPortDriverLogin"] | null;
        };
        DrivinComparisonView: {
            fileName: string;
            /** Format: int32 */
            rowsRead: number;
            mapping: components["schemas"]["DrivinComparisonViewMappingLine"][];
            headers: string[];
            warnings: string[];
            excludedStops: components["schemas"]["DrivinComparisonViewExcludedStop"][];
            /** Format: int32 */
            geocodedStops: number;
            depotLatitude: number;
            depotLongitude: number;
            /** @enum {string} */
            depotSource: "REQUEST" | "FILE" | "CENTROID";
            /** @enum {string} */
            distanceMode: "ROAD" | "ESTIMATED";
            /** @enum {string} */
            capacitySource: "FILE" | "LARGEST_ROUTE_LOAD" | "NONE";
            engine: string;
            /** Format: int64 */
            optimisationMillis: number;
            costPerKm: number | null;
            co2KgPerKm: number;
            drivin: components["schemas"]["DrivinComparisonViewSideView"];
            ebim: components["schemas"]["DrivinComparisonViewSideView"];
            savings: components["schemas"]["DrivinComparisonViewSavings"];
        };
        DrivinComparisonViewExcludedStop: {
            /** Format: int32 */
            rowNumber: number;
            routeId: string;
            customer: string;
            address: string | null;
        };
        DrivinComparisonViewMappingLine: {
            /** @enum {string} */
            field: "ROUTE" | "VEHICLE" | "SEQUENCE" | "CUSTOMER_CODE" | "CUSTOMER_NAME" | "ADDRESS" | "DISTRICT" | "LATITUDE" | "LONGITUDE" | "COORDINATES" | "WINDOW_START" | "WINDOW_END" | "WINDOW" | "SERVICE_MINUTES" | "WEIGHT_KG" | "VOLUME_M3" | "ROUTE_KM" | "CAPACITY_KG" | "CAPACITY_M3" | "DEPOT_LATITUDE" | "DEPOT_LONGITUDE";
            column: string;
        };
        DrivinComparisonViewRouteView: {
            routeId: string;
            vehicle: string | null;
            /** Format: int32 */
            stops: number;
            km: number;
            /** Format: int64 */
            minutes: number;
            /** Format: int32 */
            lateStops: number;
            loadKg: number | null;
            utilisationPercent: number | null;
            reportedKm: number | null;
            cost: number | null;
            stopNames: string[];
            path: number[][];
        };
        DrivinComparisonViewSavings: {
            kmPercent: number;
            km: number;
            hoursPercent: number;
            hours: number;
            /** Format: int32 */
            vehicles: number;
            /** Format: int32 */
            lateStops: number;
            cost: number | null;
            costPercent: number | null;
            co2Kg: number;
        };
        DrivinComparisonViewSideView: {
            /** Format: int32 */
            vehiclesUsed: number;
            /** Format: int32 */
            stops: number;
            /** Format: int32 */
            unplannedStops: number;
            km: number;
            hours: number;
            /** Format: int64 */
            minutes: number;
            /** Format: int32 */
            lateStops: number;
            utilisationPercent: number | null;
            cost: number | null;
            co2Kg: number;
            reportedKm: number | null;
            routes: components["schemas"]["DrivinComparisonViewRouteView"][];
        };
        EligibilityView: {
            /** Format: date */
            date: string;
            eligible: boolean;
            reason: string;
            /** Format: uuid */
            frequencyId: string | null;
            cutoffTime: string | null;
            /** Format: int32 */
            leadTimeDays: number | null;
        };
        EligibleOrderFilter: {
            /** Format: uuid */
            originId?: string;
            /** Format: uuid */
            destinationId?: string;
            /** Format: date */
            serviceDate?: string;
            orderNumber?: string;
        };
        EligibleOrderView: {
            /** Format: uuid */
            id: string;
            orderNumber: string;
            /** Format: uuid */
            originId: string;
            /** Format: uuid */
            destinationId: string;
            destinationCode: string | null;
            destinationName: string | null;
            customerName: string | null;
            customerReference: string | null;
            /** Format: date */
            serviceDate: string;
            priority: string;
            requestedWindowStart: string | null;
            requestedWindowEnd: string | null;
            totalWeightKg: number;
            totalVolumeM3: number;
            totalPallets: number;
            pendingWeightKg: number;
            pendingVolumeM3: number;
            pendingPallets: number;
            partiallyAllocated: boolean;
            planningVolumeM3: number;
            floorAreaM2: number;
            pendingFloorAreaM2: number;
            maxStackHeightM: number | null;
            maxUnitHeightM: number | null;
        };
        EmissionReportView: {
            /** Format: date */
            from: string;
            /** Format: date */
            to: string;
            /** @enum {string} */
            groupBy: "CUSTOMER" | "DESTINATION" | "ROUTE";
            /** @enum {string} */
            basis: "WEIGHT" | "EFFECTIVE_VOLUME" | "FLOOR_AREA" | "PALLETS" | "STOPS" | "EQUAL";
            totals: components["schemas"]["EmissionReportViewTotals"];
            groups: components["schemas"]["EmissionReportViewGroup"][];
            truncated: boolean;
        };
        EmissionReportViewGroup: {
            key: string | null;
            label: string | null;
            /** Format: int64 */
            trips: number;
            /** Format: int64 */
            orders: number;
            kgCo2e: number;
            weightKg: number;
            kgCo2ePerTonne: number | null;
        };
        EmissionReportViewTotals: {
            /** Format: int64 */
            trips: number;
            /** Format: int64 */
            tripsCalculated: number;
            /** Format: int64 */
            tripsEstimated: number;
            /** Format: int64 */
            tripsWithoutFactor: number;
            /** Format: int64 */
            tripsWithoutDistance: number;
            /** Format: int64 */
            tripsWithoutVehicle: number;
            kgCo2e: number;
            distanceKm: number;
            unallocatedKgCo2e: number;
        };
        EnRouteApplyRequest: {
            pendingDestinationIds: string[];
            /** Format: int64 */
            version: number;
            source?: string;
        };
        EnRouteOptimizationView: {
            comparison: components["schemas"]["SequenceOptimizationView"];
            start: components["schemas"]["EnRouteOptimizationViewStart"];
            fixedStops: components["schemas"]["EnRouteOptimizationViewFixedStop"][];
            pendingDestinationIds: string[];
            /** Format: int32 */
            windowsAtRiskBefore: number;
            /** Format: int32 */
            windowsAtRiskAfter: number;
        };
        EnRouteOptimizationViewFixedStop: {
            /** Format: int32 */
            sequence: number;
            /** Format: uuid */
            destinationId: string;
            code: string | null;
            name: string | null;
            /** @enum {string} */
            executionStatus: "PENDING" | "ARRIVED" | "IN_SERVICE" | "COMPLETED" | "SKIPPED" | "FAILED";
        };
        EnRouteOptimizationViewStart: {
            /** @enum {string} */
            source: "AT_STOP" | "LIVE_POSITION" | "LAST_STOP" | "ORIGIN" | "PLANNED_DEPARTURE";
            latitude: number | null;
            longitude: number | null;
            label: string | null;
            /** Format: date-time */
            at: string;
            /** Format: date-time */
            positionRecordedAt: string | null;
        };
        ExecutionReviewViewsFinding: {
            /** Format: uuid */
            id: string | null;
            /** @enum {string} */
            type: "LONG_STOP" | "SLOW_MOVEMENT" | "CUSTOMER_WAIT" | "DEPOT_DELAY" | "OUT_OF_SEQUENCE" | "ARRIVAL_NOT_MARKED" | "LOCATION_MISMATCH";
            /** @enum {string} */
            severity: "INFO" | "WARNING";
            /** Format: uuid */
            stopId: string | null;
            /** Format: int32 */
            stopSequence: number | null;
            /** Format: uuid */
            locationId: string | null;
            locationName: string | null;
            /** Format: date-time */
            startedAt: string;
            /** Format: date-time */
            endedAt: string | null;
            durationMinutes: number | null;
            latitude: number | null;
            longitude: number | null;
            /** Format: int32 */
            distanceM: number | null;
            expectedMinutes: number | null;
            actualMinutes: number | null;
            detail: {
                [key: string]: unknown;
            };
        };
        ExecutionReviewViewsFindingRow: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            type: "LONG_STOP" | "SLOW_MOVEMENT" | "CUSTOMER_WAIT" | "DEPOT_DELAY" | "OUT_OF_SEQUENCE" | "ARRIVAL_NOT_MARKED" | "LOCATION_MISMATCH";
            /** @enum {string} */
            severity: "INFO" | "WARNING";
            /** Format: uuid */
            stopId: string | null;
            /** Format: int32 */
            stopSequence: number | null;
            /** Format: uuid */
            locationId: string | null;
            locationName: string | null;
            /** Format: date-time */
            startedAt: string;
            /** Format: date-time */
            endedAt: string | null;
            durationMinutes: number | null;
            latitude: number | null;
            longitude: number | null;
            /** Format: int32 */
            distanceM: number | null;
            expectedMinutes: number | null;
            actualMinutes: number | null;
            detail: {
                [key: string]: unknown;
            };
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** Format: uuid */
            carrierId: string | null;
            carrierName: string | null;
            /** Format: uuid */
            driverId: string | null;
            driverName: string | null;
        };
        ExecutionReviewViewsGps: {
            /** @enum {string} */
            quality: "COMPLETE" | "PARTIAL" | "NONE";
            /** Format: int32 */
            positionCount: number;
            coveragePct: number | null;
            /** Format: int32 */
            largestGapMinutes: number | null;
        };
        ExecutionReviewViewsLocationRow: {
            /** Format: uuid */
            locationId: string;
            code: string | null;
            name: string | null;
            latitude: number | null;
            longitude: number | null;
            /** Format: int32 */
            visits: number;
            /** Format: int32 */
            measuredVisits: number;
            /** Format: int32 */
            medianDistanceM: number | null;
            /** Format: int32 */
            mismatchVisits: number;
            suggestedLatitude: number | null;
            suggestedLongitude: number | null;
            /** Format: int32 */
            plannedServiceMinutes: number | null;
            averageServiceMinutes: number | null;
        };
        ExecutionReviewViewsSummary: {
            rows: components["schemas"]["ExecutionReviewViewsSummaryRow"][];
            totals: components["schemas"]["ExecutionReviewViewsSummaryRow"];
        };
        ExecutionReviewViewsSummaryRow: {
            /** Format: uuid */
            id: string | null;
            name: string | null;
            /** Format: int64 */
            trips: number;
            /** Format: int64 */
            reviewedTrips: number;
            /** Format: int64 */
            tripsWithFindings: number;
            countsByType: {
                [key: string]: number;
            };
            minutesLost: number;
        };
        ExecutionReviewViewsTripReview: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** @enum {string} */
            tripStatus: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
            provisional: boolean;
            /** Format: date-time */
            analyzedAt: string;
            gps: components["schemas"]["ExecutionReviewViewsGps"];
            plannedKm: number | null;
            drivenKm: number | null;
            findings: components["schemas"]["ExecutionReviewViewsFinding"][];
        };
        FindingItem: {
            reference?: string;
            kind?: string;
            /** Format: int64 */
            metric?: number;
            amount?: number;
            currency?: string;
            link?: string;
            factors?: string[];
        };
        FiscalSettingsRequest: {
            fiscalCountry?: string;
            vatRate?: number;
            freightVatRate?: number;
            withholdings?: components["schemas"]["FiscalSettingsRequestWithholding"][];
        };
        FiscalSettingsRequestWithholding: {
            /** @enum {string} */
            kind: "PE_DETRACTION" | "PE_RETENTION" | "EC_INCOME_TAX_WITHHOLDING" | "EC_VAT_WITHHOLDING";
            enabled?: boolean;
            code?: string;
            rate?: number;
            thresholdAmount?: number;
        };
        FleetComplianceViewsAgeingBucket: {
            /** @enum {string} */
            bucket: "EXPIRED_OVER_90" | "EXPIRED_31_90" | "EXPIRED_1_30" | "DUE_0_7" | "DUE_8_30" | "DUE_31_90" | "DUE_OVER_90" | "NO_DATE";
            /** Format: int64 */
            count: number;
        };
        FleetComplianceViewsMissingDocument: {
            /** @enum {string} */
            subjectType: "VEHICLE" | "DRIVER";
            /** Format: uuid */
            subjectId: string;
            subjectCode: string;
            subjectName: string;
            /** @enum {string} */
            documentType: "REGISTRATION" | "TECHNICAL_INSPECTION" | "MANDATORY_INSURANCE" | "OPERATING_PERMIT" | "CARGO_INSURANCE" | "VEHICLE_OTHER" | "MEDICAL_CERTIFICATE" | "DEFENSIVE_DRIVING_COURSE" | "DRIVER_OTHER";
            /** @enum {string} */
            enforcement: "BLOCK" | "WARN";
        };
        FleetComplianceViewsPolicy: {
            /** Format: int32 */
            alertDays: number;
            types: components["schemas"]["FleetComplianceViewsTypePolicy"][];
        };
        FleetComplianceViewsPolicyRequest: {
            /** Format: int32 */
            alertDays: number;
            types: components["schemas"]["FleetComplianceViewsTypePolicyRequest"][];
        };
        FleetComplianceViewsSubjectCompliance: {
            /** @enum {string} */
            subjectType: "VEHICLE" | "DRIVER";
            /** Format: uuid */
            subjectId: string;
            /** Format: date */
            today: string;
            /** Format: int32 */
            alertDays: number;
            documents: components["schemas"]["FleetDocumentView"][];
            findings: components["schemas"]["ComplianceFinding"][];
        };
        FleetComplianceViewsSummary: {
            /** Format: date */
            today: string;
            /** Format: int32 */
            alertDays: number;
            /** Format: int64 */
            total: number;
            /** Format: int64 */
            valid: number;
            /** Format: int64 */
            expiringSoon: number;
            /** Format: int64 */
            expired: number;
            /** Format: int64 */
            unrecorded: number;
            /** Format: int64 */
            missingMandatory: number;
            ageing: components["schemas"]["FleetComplianceViewsAgeingBucket"][];
        };
        FleetComplianceViewsTypePolicy: {
            /** @enum {string} */
            documentType: "REGISTRATION" | "TECHNICAL_INSPECTION" | "MANDATORY_INSURANCE" | "OPERATING_PERMIT" | "CARGO_INSURANCE" | "VEHICLE_OTHER" | "MEDICAL_CERTIFICATE" | "DEFENSIVE_DRIVING_COURSE" | "DRIVER_OTHER";
            /** @enum {string} */
            subjectType: "VEHICLE" | "DRIVER";
            mandatory: boolean;
            /** @enum {string} */
            enforcement: "BLOCK" | "WARN";
            defaultMandatory: boolean;
            /** @enum {string} */
            defaultEnforcement: "BLOCK" | "WARN";
            configured: boolean;
        };
        FleetComplianceViewsTypePolicyRequest: {
            /** @enum {string} */
            documentType: "REGISTRATION" | "TECHNICAL_INSPECTION" | "MANDATORY_INSURANCE" | "OPERATING_PERMIT" | "CARGO_INSURANCE" | "VEHICLE_OTHER" | "MEDICAL_CERTIFICATE" | "DEFENSIVE_DRIVING_COURSE" | "DRIVER_OTHER";
            mandatory?: boolean;
            /** @enum {string} */
            enforcement: "BLOCK" | "WARN";
        };
        FleetDocumentFilter: {
            /** @enum {string} */
            subjectType?: "VEHICLE" | "DRIVER";
            /** Format: uuid */
            vehicleId?: string;
            /** Format: uuid */
            driverId?: string;
            /** @enum {string} */
            documentType?: "REGISTRATION" | "TECHNICAL_INSPECTION" | "MANDATORY_INSURANCE" | "OPERATING_PERMIT" | "CARGO_INSURANCE" | "VEHICLE_OTHER" | "MEDICAL_CERTIFICATE" | "DEFENSIVE_DRIVING_COURSE" | "DRIVER_OTHER";
            /** @enum {string} */
            status?: "UNRECORDED" | "VALID" | "EXPIRING_SOON" | "EXPIRED";
            active?: boolean;
        };
        FleetDocumentRequest: {
            /** @enum {string} */
            subjectType: "VEHICLE" | "DRIVER";
            /** Format: uuid */
            subjectId: string;
            /** @enum {string} */
            documentType: "REGISTRATION" | "TECHNICAL_INSPECTION" | "MANDATORY_INSURANCE" | "OPERATING_PERMIT" | "CARGO_INSURANCE" | "VEHICLE_OTHER" | "MEDICAL_CERTIFICATE" | "DEFENSIVE_DRIVING_COURSE" | "DRIVER_OTHER";
            documentNumber?: string;
            issuer?: string;
            /** Format: date */
            issuedOn?: string;
            /** Format: date */
            expiresOn?: string;
            notes?: string;
        };
        FleetDocumentView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            subjectType: "VEHICLE" | "DRIVER";
            /** Format: uuid */
            subjectId: string;
            subjectCode: string | null;
            subjectName: string | null;
            /** @enum {string} */
            documentType: "REGISTRATION" | "TECHNICAL_INSPECTION" | "MANDATORY_INSURANCE" | "OPERATING_PERMIT" | "CARGO_INSURANCE" | "VEHICLE_OTHER" | "MEDICAL_CERTIFICATE" | "DEFENSIVE_DRIVING_COURSE" | "DRIVER_OTHER";
            documentNumber: string | null;
            issuer: string | null;
            /** Format: date */
            issuedOn: string | null;
            /** Format: date */
            expiresOn: string | null;
            notes: string | null;
            active: boolean;
            /** @enum {string} */
            status: "UNRECORDED" | "VALID" | "EXPIRING_SOON" | "EXPIRED";
            /** Format: int64 */
            daysToExpiry: number | null;
            mandatory: boolean;
            /** @enum {string} */
            enforcement: "BLOCK" | "WARN";
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
            /** Format: int64 */
            version: number;
        };
        FleetSimulationRequest: {
            scenarios: components["schemas"]["FleetSimulationRequestScenario"][];
        };
        FleetSimulationRequestMixEntry: {
            /** Format: uuid */
            vehicleTypeId: string;
            /** Format: int32 */
            count?: number;
        };
        FleetSimulationRequestScenario: {
            /** @enum {string} */
            kind: "CURRENT_FLEET" | "FLEET_SIZE" | "VEHICLE_MIX" | "WIDER_WINDOWS" | "SECOND_DEPOT";
            /** Format: int32 */
            vehicles?: number;
            /** Format: uuid */
            vehicleTypeId?: string;
            mix?: components["schemas"]["FleetSimulationRequestMixEntry"][];
            /** Format: int32 */
            windowMinutes?: number;
            /** Format: uuid */
            depotId?: string;
            /** Format: int32 */
            vehiclesAtDepot?: number;
        };
        FleetSimulationView: {
            /** Format: uuid */
            runId: string;
            /** Format: date */
            planningDate: string;
            /** Format: int32 */
            orders: number;
            /** Format: int32 */
            excludedByCalendar: number;
            /** Format: int32 */
            availableVehicles: number;
            distanceEstimated: boolean;
            baselineId: string;
            recommendedId: string | null;
            /** @enum {string} */
            recommendation: "ALL_ON_TIME_FEWEST_VEHICLES" | "FEWEST_LATE_OR_UNPLANNED" | "NONE";
            /** Format: int64 */
            elapsedMillis: number;
            /** Format: int64 */
            scenarioTimeLimitSeconds: number;
            budgetExhausted: boolean;
            scenarios: components["schemas"]["FleetSimulationViewScenarioResult"][];
        };
        FleetSimulationViewMixView: {
            /** Format: uuid */
            vehicleTypeId: string;
            vehicleTypeCode: string | null;
            /** Format: int32 */
            count: number;
        };
        FleetSimulationViewScenarioResult: {
            id: string;
            /** @enum {string} */
            kind: "CURRENT_FLEET" | "FLEET_SIZE" | "VEHICLE_MIX" | "WIDER_WINDOWS" | "SECOND_DEPOT";
            /** @enum {string} */
            status: "SOLVED" | "TIMED_OUT" | "INVALID";
            /** @enum {string|null} */
            invalidReason: "NO_FLEET" | "NO_FREE_FLEET" | "EMPTY_FLEET" | "FLEET_TOO_LARGE" | "VEHICLES_REQUIRED" | "UNKNOWN_VEHICLE_TYPE" | "MIX_REQUIRED" | "WINDOW_MINUTES_REQUIRED" | "DEPOT_REQUIRED" | "DEPOT_NOT_FOUND" | "DEPOT_WITHOUT_COORDINATES" | "DEPOT_IS_THE_RUN_ORIGIN" | "FLEET_TOO_SMALL_TO_SPLIT" | "SOLVER_FAILED" | null;
            /** Format: int32 */
            requestedVehicles: number | null;
            /** Format: uuid */
            vehicleTypeId: string | null;
            vehicleTypeCode: string | null;
            mix: components["schemas"]["FleetSimulationViewMixView"][];
            /** Format: int32 */
            windowMinutes: number | null;
            /** Format: uuid */
            depotId: string | null;
            depotCode: string | null;
            /** Format: int32 */
            vehiclesAtDepot: number | null;
            /** Format: int32 */
            fleetSize: number;
            /** Format: int32 */
            virtualVehicles: number;
            /** Format: int32 */
            vehiclesUsed: number;
            /** Format: int32 */
            trips: number;
            /** Format: int32 */
            plannedOrders: number;
            /** Format: int32 */
            unplannedOrders: number;
            /** Format: int32 */
            lateOrders: number;
            totalDistanceKm: number | null;
            /** Format: int64 */
            totalDurationMinutes: number;
            weightUtilizationPercent: number | null;
            volumeUtilizationPercent: number | null;
            estimatedCost: number | null;
            currency: string | null;
            /** @enum {string|null} */
            costUnavailable: "NO_TRIPS" | "NO_AGREEMENT_FOR_SOME_TRIP" | "MIXED_CURRENCIES" | "OWN_FLEET_NOT_COSTABLE" | "NOT_SOLVED" | null;
            mixesPriceAndCost: boolean;
            /** Format: int32 */
            costIncompleteTrips: number;
            co2Kg: number | null;
            /** Format: int32 */
            co2CoveredTrips: number;
            costDeltaVsBaseline: number | null;
            distanceDeltaKmVsBaseline: number | null;
            /** Format: int32 */
            vehiclesUsedDeltaVsBaseline: number;
            recommended: boolean;
            /** Format: int64 */
            solveMillis: number;
        };
        FreightClaimRequestsCancel: {
            reason?: string;
        };
        FreightClaimRequestsClaimLine: {
            /** Format: uuid */
            orderLineId?: string;
            description?: string;
            quantity?: number;
            uom?: string;
            amount: number;
        };
        FreightClaimRequestsClose: {
            /** Format: uuid */
            settlementInvoiceId?: string;
            notes?: string;
        };
        FreightClaimRequestsDecide: {
            /** @enum {string} */
            decision: "ACCEPTED" | "PARTIALLY_ACCEPTED" | "REJECTED";
            acceptedAmount?: number;
            /** @enum {string} */
            recoveryMethod?: "PENALTY" | "CREDIT_NOTE";
            reason?: string;
        };
        FreightClaimRequestsOpenClaim: {
            /** Format: uuid */
            tripId: string;
            /** Format: uuid */
            orderId?: string;
            /** Format: uuid */
            orderDeliveryId?: string;
            /** Format: uuid */
            tripExceptionId?: string;
            /** @enum {string} */
            claimType: "DAMAGE" | "SHORTAGE" | "LOSS" | "DELAY" | "WRONG_DELIVERY" | "OTHER";
            /** Format: date */
            incidentDate: string;
            description?: string;
            claimedAmount?: number;
            currency?: string;
            lines?: components["schemas"]["FreightClaimRequestsClaimLine"][];
        };
        FreightClaimRequestsUpdateClaim: {
            /** @enum {string} */
            claimType: "DAMAGE" | "SHORTAGE" | "LOSS" | "DELAY" | "WRONG_DELIVERY" | "OTHER";
            /** Format: date */
            incidentDate: string;
            description?: string;
            claimedAmount?: number;
            currency?: string;
            lines?: components["schemas"]["FreightClaimRequestsClaimLine"][];
        };
        FreightClaimViewsAgeingBuckets: {
            /** Format: int64 */
            upTo7: number;
            /** Format: int64 */
            from8To30: number;
            /** Format: int64 */
            from31To60: number;
            /** Format: int64 */
            over60: number;
        };
        FreightClaimViewsClaimDetail: {
            summary: components["schemas"]["FreightClaimViewsClaimSummary"];
            description: string;
            /** Format: uuid */
            orderDeliveryId: string | null;
            /** Format: uuid */
            tripExceptionId: string | null;
            /** Format: uuid */
            openedBy: string;
            openedByMe: boolean;
            /** Format: uuid */
            submittedBy: string | null;
            /** Format: date-time */
            submittedAt: string | null;
            decisionReason: string | null;
            /** Format: uuid */
            decidedBy: string | null;
            /** Format: date-time */
            decidedAt: string | null;
            /** Format: uuid */
            closedBy: string | null;
            /** Format: date-time */
            closedAt: string | null;
            closeNotes: string | null;
            /** Format: uuid */
            settlementInvoiceId: string | null;
            settlementInvoiceNumber: string | null;
            cancellationReason: string | null;
            lines: components["schemas"]["FreightClaimViewsClaimLineView"][];
            evidence: components["schemas"]["FreightClaimViewsClaimEvidenceView"][];
            penalties: components["schemas"]["FreightClaimViewsPenaltyLineView"][];
            allowedActions: ("UPDATE" | "SUBMIT" | "ACCEPT" | "PARTIALLY_ACCEPT" | "REJECT" | "CLOSE" | "CANCEL" | "ATTACH_EVIDENCE")[];
            /** Format: int64 */
            version: number;
        };
        FreightClaimViewsClaimDraft: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** Format: uuid */
            carrierId: string | null;
            carrierName: string | null;
            claimable: boolean;
            notClaimableReason: string | null;
            /** Format: uuid */
            orderId: string | null;
            orderNumber: string | null;
            /** Format: uuid */
            orderDeliveryId: string | null;
            deliveryResult: string | null;
            deliveryNotes: string | null;
            refusedWeightKg: number | null;
            refusedPallets: number | null;
            /** Format: uuid */
            tripExceptionId: string | null;
            exceptionType: string | null;
            exceptionNotes: string | null;
            /** @enum {string|null} */
            suggestedType: "DAMAGE" | "SHORTAGE" | "LOSS" | "DELAY" | "WRONG_DELIVERY" | "OTHER" | null;
            /** Format: date */
            incidentDate: string;
            refusedLines: components["schemas"]["FreightClaimViewsDraftLine"][];
            existingClaims: components["schemas"]["FreightClaimViewsExistingClaim"][];
        };
        FreightClaimViewsClaimEvidenceView: {
            /** Format: uuid */
            id: string;
            contentType: string;
            /** Format: int64 */
            sizeBytes: number;
            originalFilename: string | null;
            description: string | null;
            /** Format: uuid */
            uploadedBy: string;
            /** Format: date-time */
            createdAt: string;
        };
        FreightClaimViewsClaimLineView: {
            /** Format: uuid */
            id: string;
            /** Format: int32 */
            lineNumber: number;
            /** Format: uuid */
            orderLineId: string | null;
            /** Format: int32 */
            orderLineNumber: number | null;
            materialCode: string | null;
            description: string;
            quantity: number | null;
            uom: string | null;
            amount: number;
        };
        FreightClaimViewsClaimSummary: {
            /** Format: uuid */
            id: string;
            claimNumber: string;
            /** @enum {string} */
            claimType: "DAMAGE" | "SHORTAGE" | "LOSS" | "DELAY" | "WRONG_DELIVERY" | "OTHER";
            /** @enum {string} */
            status: "OPEN" | "UNDER_REVIEW" | "ACCEPTED" | "PARTIALLY_ACCEPTED" | "REJECTED" | "CLOSED" | "CANCELLED";
            /** @enum {string|null} */
            resolution: "ACCEPTED" | "PARTIALLY_ACCEPTED" | "REJECTED" | null;
            /** Format: uuid */
            carrierId: string;
            carrierName: string | null;
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string | null;
            /** Format: uuid */
            orderId: string | null;
            orderNumber: string | null;
            /** Format: date */
            incidentDate: string;
            /** Format: date-time */
            openedAt: string;
            /** Format: int64 */
            ageDays: number;
            claimedAmount: number;
            acceptedAmount: number | null;
            currency: string;
            /** @enum {string|null} */
            recoveryMethod: "PENALTY" | "CREDIT_NOTE" | null;
        };
        FreightClaimViewsClaimsOverview: {
            /** Format: int64 */
            activeCount: number;
            /** Format: int64 */
            openCount: number;
            /** Format: int64 */
            underReviewCount: number;
            /** Format: int64 */
            awaitingRecovery: number;
            currencies: components["schemas"]["FreightClaimViewsCurrencyTotal"][];
            ageing: components["schemas"]["FreightClaimViewsAgeingBuckets"];
        };
        FreightClaimViewsCurrencyTotal: {
            currency: string;
            /** Format: int64 */
            count: number;
            claimedAmount: number;
            acceptedPending: number;
        };
        FreightClaimViewsDraftLine: {
            /** Format: uuid */
            orderLineId: string;
            /** Format: int32 */
            orderLineNumber: number | null;
            materialCode: string | null;
            quantity: number;
            uom: string;
            notes: string | null;
        };
        FreightClaimViewsExistingClaim: {
            /** Format: uuid */
            id: string;
            claimNumber: string;
            /** @enum {string} */
            status: "OPEN" | "UNDER_REVIEW" | "ACCEPTED" | "PARTIALLY_ACCEPTED" | "REJECTED" | "CLOSED" | "CANCELLED";
            /** @enum {string} */
            claimType: "DAMAGE" | "SHORTAGE" | "LOSS" | "DELAY" | "WRONG_DELIVERY" | "OTHER";
        };
        FreightClaimViewsPenaltyLineView: {
            /** Format: uuid */
            invoiceId: string;
            invoiceNumber: string;
            /** @enum {string} */
            invoiceStatus: "RECEIVED" | "MATCHING" | "MATCHED" | "DISCREPANCY" | "UNDER_REVIEW" | "APPROVED" | "REJECTED" | "EXPORTED" | "SCHEDULED" | "PARTIALLY_PAID" | "PAID" | "ON_HOLD";
            /** Format: uuid */
            lineId: string;
            amount: number;
        };
        FreightClaimViewsPenaltySuggestion: {
            /** Format: uuid */
            claimId: string;
            claimNumber: string;
            /** @enum {string} */
            claimType: "DAMAGE" | "SHORTAGE" | "LOSS" | "DELAY" | "WRONG_DELIVERY" | "OTHER";
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string | null;
            acceptedAmount: number;
            currency: string;
            penaltyAmount: number;
            penaltyReason: string;
        };
        FreightDiscrepancyView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            invoiceLineId: string | null;
            /** @enum {string} */
            type: "TOTAL_AMOUNT" | "LINE_AMOUNT" | "UNMATCHED_TRIP" | "DUPLICATE_INVOICE" | "CURRENCY_MISMATCH" | "MISSING_EXPECTED_COST" | "PENALTY";
            expectedAmount: number | null;
            invoicedAmount: number | null;
            differenceAmount: number | null;
            detail: string;
            /** @enum {string} */
            status: "OPEN" | "ACCEPTED" | "REJECTED";
            resolutionNotes: string | null;
            /** Format: date-time */
            resolvedAt: string | null;
        };
        FrequencyExceptionRequest: {
            /** Format: date */
            exceptionDate: string;
            serviceOverride: boolean;
            cutoffTimeOverride?: string;
            note?: string;
        };
        FrequencyExceptionView: {
            /** Format: uuid */
            id: string;
            /** Format: date */
            exceptionDate: string;
            serviceOverride: boolean;
            cutoffTimeOverride: string | null;
            note: string | null;
            /** Format: date-time */
            createdAt: string;
        };
        FrequencyFilter: {
            code?: string;
            name?: string;
            active?: boolean;
        };
        FrequencyRequest: {
            code: string;
            name: string;
            description?: string;
            weeklyRules: components["schemas"]["FrequencyRequestWeeklyRuleRequest"][];
        };
        FrequencyRequestWeeklyRuleRequest: {
            /** Format: int32 */
            dayOfWeek: number;
            enabled?: boolean;
            cutoffTime?: string;
            /** Format: int32 */
            leadTimeDays?: number;
        };
        FrequencyView: {
            /** Format: uuid */
            id: string;
            code: string;
            name: string;
            description: string | null;
            active: boolean;
            weeklyRules: components["schemas"]["FrequencyViewWeeklyRuleView"][];
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
        };
        FrequencyViewWeeklyRuleView: {
            /** Format: int32 */
            dayOfWeek: number;
            enabled: boolean;
            cutoffTime: string | null;
            /** Format: int32 */
            leadTimeDays: number | null;
        };
        GenericProvisioningRequest: {
            tenantCode?: string;
            tenantName?: string;
            adminEmail?: string;
            tenantType?: string;
            environment?: string;
            deploymentMode?: string;
            organization?: components["schemas"]["GenericProvisioningRequestOrganization"];
            company?: components["schemas"]["GenericProvisioningRequestCompany"];
            plan?: components["schemas"]["GenericProvisioningRequestPlan"];
            masterAdmin?: components["schemas"]["GenericProvisioningRequestMasterAdmin"];
        };
        GenericProvisioningRequestCompany: {
            code?: string;
            name?: string;
            countryCode?: string;
            currency?: string;
            taxId?: string;
        };
        GenericProvisioningRequestMasterAdmin: {
            tenantId?: string;
            productCode?: string;
            requestId?: string;
            correlationId?: string;
            contractVersion?: string;
        };
        GenericProvisioningRequestOrganization: {
            code?: string;
            legalName?: string;
            displayName?: string;
            countryCode?: string;
            taxId?: string;
        };
        GenericProvisioningRequestPlan: {
            code?: string;
            name?: string;
        };
        GeocodeApplyRequest: {
            latitude: number;
            longitude: number;
            /** @enum {string} */
            precision: "ADDRESS" | "STREET" | "LOCALITY" | "REGION";
        };
        GeocodeCandidate: {
            latitude: number;
            longitude: number;
            label: string;
            /** @enum {string} */
            precision: "ADDRESS" | "STREET" | "LOCALITY" | "REGION";
            confidence: number;
            provider: string;
        };
        GeocodeMissingReport: {
            provider: string;
            available: boolean;
            /** Format: int32 */
            examined: number;
            /** Format: int32 */
            geocoded: number;
            /** Format: int32 */
            ambiguous: number;
            /** Format: int32 */
            failed: number;
            items: components["schemas"]["GeocodeMissingReportItem"][];
            nextAfterCode: string | null;
            /** Format: int64 */
            remaining: number;
        };
        GeocodeMissingReportItem: {
            /** Format: uuid */
            locationId: string;
            code: string;
            name: string;
            /** @enum {string} */
            outcome: "GEOCODED" | "AMBIGUOUS" | "FAILED";
            /** @enum {string} */
            reason: "MATCHED" | "PROVIDER_UNAVAILABLE" | "NOT_FOUND" | "NO_ADDRESS" | "LOW_PRECISION" | "MULTIPLE_MATCHES";
            candidate: components["schemas"]["GeocodeCandidate"] | null;
            /** Format: int32 */
            candidateCount: number;
        };
        GeocodeMissingRequest: {
            /** Format: int32 */
            limit?: number;
            afterCode?: string;
        };
        GeocodePreviewRequest: {
            address?: string;
            district?: string;
            province?: string;
            department?: string;
            country?: string;
        };
        GeocodePreviewView: {
            provider: string;
            available: boolean;
            /** @enum {string} */
            status: "FOUND" | "NOT_FOUND" | "UNAVAILABLE";
            query: string;
            candidates: components["schemas"]["GeocodeCandidate"][];
        };
        GeofenceRequest: {
            /** Format: int32 */
            radiusMetres?: number;
        };
        GlAccountMappingRequest: {
            /** @enum {string} */
            concept: "FREIGHT_EXPENSE" | "FREIGHT_ACCRUAL" | "VAT_CREDIT" | "WITHHOLDING_PAYABLE" | "CARRIER_PAYABLE";
            /** @enum {string} */
            withholdingKind?: "PE_DETRACTION" | "PE_RETENTION" | "EC_INCOME_TAX_WITHHOLDING" | "EC_VAT_WITHHOLDING";
            /** @enum {string} */
            scopeType?: "COMPANY" | "ORIGIN" | "ROUTE";
            /** Format: uuid */
            scopeId?: string;
            accountCode: string;
            costCenterCode?: string;
        };
        GlAccountMappingView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            concept: "FREIGHT_EXPENSE" | "FREIGHT_ACCRUAL" | "VAT_CREDIT" | "WITHHOLDING_PAYABLE" | "CARRIER_PAYABLE";
            /** @enum {string|null} */
            withholdingKind: "PE_DETRACTION" | "PE_RETENTION" | "EC_INCOME_TAX_WITHHOLDING" | "EC_VAT_WITHHOLDING" | null;
            /** @enum {string} */
            scopeType: "COMPANY" | "ORIGIN" | "ROUTE";
            /** Format: uuid */
            scopeId: string | null;
            scopeName: string | null;
            accountCode: string;
            costCenterCode: string | null;
            active: boolean;
            /** Format: date-time */
            updatedAt: string;
        };
        GpsConnectionRequest: {
            provider?: string;
            displayName: string;
            enabled?: boolean;
            sourceSlug?: string;
            endpointUrl?: string;
            accountLabel?: string;
            /** Format: int32 */
            pollIntervalSeconds?: number;
            fieldMapping?: {
                [key: string]: string;
            };
            credentials?: {
                [key: string]: string;
            };
        };
        GpsConnectionSecretView: {
            connection: components["schemas"]["GpsConnectionView"];
            webhookSecret: string | null;
            notice: string | null;
        };
        GpsConnectionView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            provider: "GEOTAB" | "WIALON" | "GENERIC_WEBHOOK";
            displayName: string;
            enabled: boolean;
            sourceSlug: string;
            endpointUrl: string | null;
            accountLabel: string | null;
            accessConfigured: boolean;
            credentialHint: string | null;
            /** Format: date-time */
            accessUpdatedAt: string | null;
            fieldMapping: {
                [key: string]: string;
            } | null;
            /** Format: int32 */
            pollIntervalSeconds: number;
            polled: boolean;
            pollingEnabled: boolean;
            webhookPath: string | null;
            /** Format: date-time */
            lastPollAt: string | null;
            /** @enum {string|null} */
            lastPollStatus: "OK" | "FAILED" | "AUTH_FAILED" | "RATE_LIMITED" | "SKIPPED_SUSPENDED" | "CIRCUIT_OPEN" | null;
            lastPollError: string | null;
            /** Format: int32 */
            lastPollPositions: number | null;
            /** Format: int32 */
            consecutiveFailures: number;
            /** Format: date-time */
            circuitOpenUntil: string | null;
            /** Format: date-time */
            nextPollAt: string | null;
            /** Format: date-time */
            lastReceivedAt: string | null;
            /** Format: int64 */
            mappedDevices: number;
            /** Format: int64 */
            version: number;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
        };
        GpsDeviceMappingRequest: {
            devices: components["schemas"]["GpsDeviceMappingRequestItem"][];
        };
        GpsDeviceMappingRequestItem: {
            externalDeviceId: string;
            externalDeviceName?: string;
            /** Format: uuid */
            vehicleId?: string;
        };
        GpsDevicesView: {
            ok: boolean;
            /** @enum {string|null} */
            errorKind: "AUTH" | "RATE_LIMITED" | "UNAVAILABLE" | null;
            error: string | null;
            devices: components["schemas"]["GpsDevicesViewDevice"][];
            vehicles: components["schemas"]["GpsDevicesViewVehicleOption"][];
        };
        GpsDevicesViewDevice: {
            externalDeviceId: string;
            name: string | null;
            licensePlate: string | null;
            /** Format: uuid */
            vehicleId: string | null;
            /** Format: uuid */
            suggestedVehicleId: string | null;
            seenByProvider: boolean;
        };
        GpsDevicesViewVehicleOption: {
            /** Format: uuid */
            id: string;
            code: string;
            licensePlate: string;
        };
        GpsRelayResult: {
            /** Format: int32 */
            received?: number;
            /** Format: int32 */
            recorded?: number;
            /** Format: int32 */
            duplicates?: number;
            /** Format: int32 */
            thinned?: number;
            /** Format: int32 */
            stale?: number;
            /** Format: int32 */
            invalid?: number;
            /** Format: int32 */
            unknownDevices?: number;
            /** Format: int32 */
            unmappedDevices?: number;
            /** Format: int32 */
            notOnRoad?: number;
            errors?: components["schemas"]["GpsRelayResultItemError"][];
        };
        GpsRelayResultItemError: {
            /** Format: int32 */
            index?: number;
            reason?: string;
        };
        ImportIssue: {
            /** Format: int32 */
            rowNumber: number;
            column: string | null;
            identifier: string | null;
            message: string;
        };
        ImportReportCarrierImportPreview: {
            dryRun: boolean;
            applied: boolean;
            /** Format: uuid */
            batchId: string | null;
            fileName: string | null;
            /** @enum {string} */
            format: "XLSX" | "CSV";
            /** Format: int32 */
            rowCount: number;
            /** Format: int32 */
            itemCount: number;
            /** Format: int32 */
            createdCount: number;
            /** Format: int32 */
            skippedCount: number;
            /** Format: int32 */
            rejectedCount: number;
            /** Format: int32 */
            issueCount: number;
            issuesTruncated: boolean;
            items: components["schemas"]["CarrierImportPreview"][];
            issues: components["schemas"]["ImportIssue"][];
        };
        ImportReportLocationImportPreview: {
            dryRun: boolean;
            applied: boolean;
            /** Format: uuid */
            batchId: string | null;
            fileName: string | null;
            /** @enum {string} */
            format: "XLSX" | "CSV";
            /** Format: int32 */
            rowCount: number;
            /** Format: int32 */
            itemCount: number;
            /** Format: int32 */
            createdCount: number;
            /** Format: int32 */
            skippedCount: number;
            /** Format: int32 */
            rejectedCount: number;
            /** Format: int32 */
            issueCount: number;
            issuesTruncated: boolean;
            items: components["schemas"]["LocationImportPreview"][];
            issues: components["schemas"]["ImportIssue"][];
        };
        ImportReportVehicleImportPreview: {
            dryRun: boolean;
            applied: boolean;
            /** Format: uuid */
            batchId: string | null;
            fileName: string | null;
            /** @enum {string} */
            format: "XLSX" | "CSV";
            /** Format: int32 */
            rowCount: number;
            /** Format: int32 */
            itemCount: number;
            /** Format: int32 */
            createdCount: number;
            /** Format: int32 */
            skippedCount: number;
            /** Format: int32 */
            rejectedCount: number;
            /** Format: int32 */
            issueCount: number;
            issuesTruncated: boolean;
            items: components["schemas"]["VehicleImportPreview"][];
            issues: components["schemas"]["ImportIssue"][];
        };
        ImportReportVehicleTypeImportPreview: {
            dryRun: boolean;
            applied: boolean;
            /** Format: uuid */
            batchId: string | null;
            fileName: string | null;
            /** @enum {string} */
            format: "XLSX" | "CSV";
            /** Format: int32 */
            rowCount: number;
            /** Format: int32 */
            itemCount: number;
            /** Format: int32 */
            createdCount: number;
            /** Format: int32 */
            skippedCount: number;
            /** Format: int32 */
            rejectedCount: number;
            /** Format: int32 */
            issueCount: number;
            issuesTruncated: boolean;
            items: components["schemas"]["VehicleTypeImportPreview"][];
            issues: components["schemas"]["ImportIssue"][];
        };
        IncidentCentreServiceIncidentCentreView: {
            rows: components["schemas"]["IncidentCentreServiceIncidentRow"][];
            totals: components["schemas"]["IncidentCentreServiceIncidentTotals"];
            truncated: boolean;
            /** Format: int32 */
            limit: number;
        };
        IncidentCentreServiceIncidentRow: {
            /** @enum {string} */
            kind: "EXCEPTION" | "CLAIM";
            /** Format: uuid */
            id: string;
            reference: string;
            type: string;
            status: string;
            open: boolean;
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string | null;
            /** Format: uuid */
            carrierId: string | null;
            carrierName: string | null;
            /** Format: date-time */
            occurredAt: string;
            /** Format: date-time */
            closedAt: string | null;
            /** Format: int64 */
            ageDays: number;
            amount: number | null;
            currency: string | null;
            summary: string | null;
            claims: string[];
        };
        IncidentCentreServiceIncidentTotals: {
            /** Format: int64 */
            openExceptions: number;
            /** Format: int64 */
            activeClaims: number;
            ageing: components["schemas"]["FreightClaimViewsAgeingBuckets"];
        };
        IncidentEvidenceServiceIncidentEvidenceView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            evidenceType: "PHOTO" | "VIDEO";
            contentType: string;
            /** Format: int64 */
            sizeBytes: number;
            checksumSha256: string;
            originalFilename: string | null;
            /** Format: date-time */
            uploadedAt: string;
        };
        InsertionApplyRequest: {
            /** Format: uuid */
            tripId: string;
            /** Format: int64 */
            version: number;
            /** Format: int32 */
            position?: number;
            goodsOnBoard?: boolean;
        };
        InsertionOptionsView: {
            /** Format: uuid */
            orderId: string;
            orderNumber: string;
            customerName: string | null;
            priority: string;
            /** Format: date */
            serviceDate: string;
            destination: components["schemas"]["SequenceOptimizationViewPlace"] | null;
            windowStart: string | null;
            windowEnd: string | null;
            weightKg: number;
            volumeM3: number;
            pallets: number;
            eligible: boolean;
            /** @enum {string|null} */
            notEligibleReason: "NOT_RELEASED" | "NOT_TODAY" | "ALREADY_PLANNED" | null;
            /** Format: int32 */
            tripsConsidered: number;
            /** Format: int32 */
            tripsMeasured: number;
            options: components["schemas"]["InsertionOptionsViewOption"][];
        };
        InsertionOptionsViewOption: {
            /** Format: int32 */
            rank: number;
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** @enum {string} */
            tripStatus: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
            /** Format: int64 */
            tripVersion: number;
            vehiclePlate: string | null;
            carrierName: string | null;
            onRoad: boolean;
            feasible: boolean;
            /** @enum {string|null} */
            blockedReason: "TRUCK_LOADED" | "GOODS_NOT_ON_BOARD" | "TRIP_CLOSED" | "RUN_CLOSED" | "DESTINATION_ALREADY_SERVED" | "UNIT_TOO_TALL" | "CAPACITY" | null;
            requiresGoodsOnBoard: boolean;
            /** Format: int32 */
            position: number;
            insertAfter: string | null;
            joinsExistingStop: boolean;
            addedKm: number | null;
            /** Format: int64 */
            addedMinutes: number | null;
            /** Format: date-time */
            newEtaArrivalAt: string | null;
            newStopMissesWindow: boolean;
            /** Format: int32 */
            windowsAtRiskBefore: number;
            /** Format: int32 */
            windowsAtRiskAfter: number;
            /** @enum {string|null} */
            capacityBinding: "WEIGHT" | "VOLUME" | "FLOOR" | "HEIGHT" | "PALLETS" | null;
            capacityUsedPercentAfter: number | null;
            truckDistanceKm: number | null;
            truck: components["schemas"]["EnRouteOptimizationViewStart"];
            /** @enum {string} */
            provenance: "ROAD" | "ESTIMATE" | "NONE";
            before: components["schemas"]["SequenceOptimizationViewPlan"];
            after: components["schemas"]["SequenceOptimizationViewPlan"];
        };
        IntegrationClientRequest: {
            name: string;
            description?: string;
            scopes: string[];
            /** Format: uuid */
            carrierId?: string;
        };
        IntegrationClientSecretView: {
            client: components["schemas"]["IntegrationClientView"];
            clientId: string;
            secret: string;
            bearerToken: string;
            /** Format: date-time */
            previousSecretValidUntil: string | null;
            notice: string;
        };
        IntegrationClientView: {
            /** Format: uuid */
            id: string;
            clientId: string;
            name: string;
            description: string | null;
            scopes: string[];
            /** Format: uuid */
            carrierId: string | null;
            active: boolean;
            /** Format: date-time */
            lastUsedAt: string | null;
            /** Format: date-time */
            secretRotatedAt: string | null;
            /** Format: date-time */
            rotationGraceEndsAt: string | null;
            /** Format: date-time */
            revokedAt: string | null;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
        };
        IntegrationHealthView: {
            /** Format: int64 */
            deliveriesPending: number;
            /** Format: date-time */
            oldestPendingAt: string | null;
            /** Format: int64 */
            deliveriesFailed: number;
            /** Format: int64 */
            deliveriesProcessed: number;
            /** Format: int64 */
            inactiveSubscriptionsWithBacklog: number;
            /** Format: date-time */
            requestsSince: string;
            /** Format: int64 */
            requestsSucceeded: number;
            /** Format: int64 */
            requestsPartial: number;
            /** Format: int64 */
            requestsRejected: number;
            /** Format: int64 */
            requestsFailed: number;
        };
        IntegrationIdentityControllerIntegrationIdentity: {
            clientId?: string;
            name?: string;
            companyCode?: string;
            companyName?: string;
            companyTimeZone?: string;
            scopes?: string[];
        };
        IntegrationItemError: {
            code?: string;
            message?: string;
            fields?: {
                [key: string]: string;
            }[];
        };
        IntegrationRequestView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            integrationClientId: string;
            operation: string;
            idempotencyKey: string | null;
            externalSystem: string | null;
            externalReference: string | null;
            /** @enum {string} */
            status: "SUCCEEDED" | "PARTIAL" | "REJECTED" | "FAILED";
            /** Format: int32 */
            httpStatus: number;
            /** Format: int32 */
            itemCount: number;
            /** Format: int32 */
            succeededCount: number;
            /** Format: int32 */
            failedCount: number;
            /** Format: uuid */
            resourceId: string | null;
            errorSummary: string | null;
            correlationId: string | null;
            /** Format: date-time */
            receivedAt: string;
            /** Format: date-time */
            completedAt: string;
            /** Format: int32 */
            durationMs: number;
        };
        IntegrationScopeView: {
            code: string;
            group: string;
            requiresCarrier: boolean;
        };
        IssuedTrackingLinkView: {
            link: components["schemas"]["TrackingLinkView"];
            token: string;
            path: string;
        };
        KpiCostView: {
            currency: string;
            /** Format: int64 */
            tripsEstimated: number;
            estimatedAmount: number;
            /** Format: int64 */
            tripsWithActual: number;
            actualAmount: number;
            /** Format: int64 */
            tripsComparable: number;
            comparableEstimated: number;
            comparableActual: number;
            variance: number | null;
            variancePercent: number | null;
        };
        KpiDailyRow: {
            /** Format: date */
            date: string;
            /** Format: int64 */
            trips: number;
            /** Format: int64 */
            tripsCancelled: number;
            /** Format: int64 */
            tripsCompleted: number;
            /** Format: int64 */
            departuresMeasured: number;
            /** Format: int64 */
            departuresLate: number;
            onTimeDeparturePercent: number | null;
            /** Format: int64 */
            deliveriesRecorded: number;
            /** Format: int64 */
            deliveriesDelivered: number;
            deliverySuccessPercent: number | null;
            /** Format: int64 */
            exceptions: number;
            /** Format: int64 */
            exceptionsOpen: number;
        };
        KpiExceptionsView: {
            /** Format: int64 */
            exceptions: number;
            /** Format: int64 */
            open: number;
            /** Format: int64 */
            resolved: number;
            per100Trips: number | null;
        };
        KpiFilter: {
            /** Format: date */
            from?: string;
            /** Format: date */
            to?: string;
        };
        KpiFinanceView: {
            byCurrency: components["schemas"]["KpiFinanceViewCurrencyRow"][];
            averageDaysToPayment: number | null;
            /** Format: int64 */
            paidInvoices: number;
        };
        KpiFinanceViewCurrencyRow: {
            currency: string;
            openAccrualBalance: number;
            /** Format: int64 */
            openAccruals: number;
            /** Format: int64 */
            accrualsBilled: number;
            accruedAmount: number;
            invoicedAmount: number;
            varianceAmount: number;
            variancePercent: number | null;
            allocatedCost: number;
            allocatedWeightKg: number;
            costPerKg: number | null;
        };
        KpiOrdersView: {
            /** Format: int64 */
            inputOrders: number;
            /** Format: int64 */
            planned: number;
            /** Format: int64 */
            unplanned: number;
            /** Format: int64 */
            readyToPlan: number;
            /** Format: int64 */
            notReady: number;
            /** Format: int64 */
            cancelled: number;
            plannedPercent: number | null;
        };
        KpiReportView: {
            /** Format: date */
            from: string;
            /** Format: date */
            to: string;
            /** Format: int32 */
            days: number;
            /** Format: date-time */
            generatedAt: string;
            shipments: components["schemas"]["KpiShipmentsView"];
            service: components["schemas"]["KpiServiceView"];
            exceptions: components["schemas"]["KpiExceptionsView"];
            utilization: components["schemas"]["KpiUtilizationView"];
            orders: components["schemas"]["KpiOrdersView"] | null;
            tenders: components["schemas"]["KpiTenderView"] | null;
            cost: components["schemas"]["KpiCostView"][] | null;
            settlement: components["schemas"]["KpiSettlementView"] | null;
            finance: components["schemas"]["KpiFinanceView"] | null;
            daily: components["schemas"]["KpiDailyRow"][];
        };
        KpiServiceView: {
            /** Format: int64 */
            stops: number;
            /** Format: int64 */
            stopsCompleted: number;
            /** Format: int64 */
            stopsSkipped: number;
            /** Format: int64 */
            stopsFailed: number;
            /** Format: int64 */
            serviceWindowsMeasured: number;
            /** Format: int64 */
            serviceWindowsMissed: number;
            onTimeServicePercent: number | null;
            /** Format: int64 */
            deliveriesRecorded: number;
            /** Format: int64 */
            deliveriesDelivered: number;
            /** Format: int64 */
            deliveriesShort: number;
            /** Format: int64 */
            deliveriesNotAttempted: number;
            deliverySuccessPercent: number | null;
        };
        KpiSettlementView: {
            /** Format: int64 */
            invoicesReceived: number;
            /** Format: int64 */
            invoicesApproved: number;
            /** Format: int64 */
            invoicesWithDiscrepancy: number;
            discrepancyRatePercent: number | null;
            cycleMedianHours: number | null;
            cycleP90Hours: number | null;
            byCarrier: components["schemas"]["KpiSettlementViewCarrierRow"][];
        };
        KpiSettlementViewCarrierRow: {
            /** Format: uuid */
            carrierId: string;
            carrierName: string | null;
            currency: string;
            /** Format: int64 */
            invoices: number;
            /** Format: int64 */
            approved: number;
            /** Format: int64 */
            withDiscrepancy: number;
            discrepancyRatePercent: number | null;
            amountObserved: number;
            amountSaved: number;
            cycleMedianHours: number | null;
            cycleP90Hours: number | null;
        };
        KpiShipmentsView: {
            /** Format: int64 */
            trips: number;
            /** Format: int64 */
            tripsRun: number;
            /** Format: int64 */
            tripsCancelled: number;
            /** Format: int64 */
            tripsCompleted: number;
            byStatus: {
                [key: string]: number;
            };
            /** Format: int64 */
            departuresMeasured: number;
            /** Format: int64 */
            departuresLate: number;
            onTimeDeparturePercent: number | null;
            completionPercent: number | null;
        };
        KpiTenderView: {
            /** Format: int64 */
            attempts: number;
            /** Format: int64 */
            accepted: number;
            /** Format: int64 */
            rejected: number;
            /** Format: int64 */
            expired: number;
            /** Format: int64 */
            cancelled: number;
            /** Format: int64 */
            awaitingResponse: number;
            /** Format: int64 */
            draft: number;
            /** Format: int64 */
            answered: number;
            acceptancePercent: number | null;
            rejectionPercent: number | null;
        };
        KpiUtilizationView: {
            /** Format: int64 */
            trips: number;
            weightUsedKg: number;
            weightCapacityKg: number;
            weightPercent: number | null;
            volumeUsedM3: number;
            volumeCapacityM3: number;
            volumePercent: number | null;
            palletsUsed: number;
            palletCapacity: number;
            palletsPercent: number | null;
        };
        LiveFleetView: {
            /** Format: date-time */
            generatedAt: string;
            /** Format: int64 */
            staleAfterSeconds: number;
            /** Format: int64 */
            refreshSeconds: number;
            totals: components["schemas"]["LiveFleetViewTotals"];
            vehicles: components["schemas"]["LiveFleetViewVehicle"][];
        };
        LiveFleetViewNextStop: {
            /** Format: uuid */
            stopId: string;
            /** Format: int32 */
            sequence: number;
            name: string | null;
            latitude: number | null;
            longitude: number | null;
            /** @enum {string} */
            executionStatus: "PENDING" | "ARRIVED" | "IN_SERVICE" | "COMPLETED" | "SKIPPED" | "FAILED";
            windowStart: string | null;
            windowEnd: string | null;
            /** Format: date-time */
            etaAt: string | null;
            /** @enum {string|null} */
            etaBasis: "LIVE_POSITION" | "PLAN" | "AT_STOP" | null;
            /** @enum {string|null} */
            etaSource: "MEASURED_ROUTE" | "FALLBACK" | null;
            /** Format: int64 */
            minutesLate: number;
        };
        LiveFleetViewOrderRef: {
            /** Format: uuid */
            orderId: string;
            orderNumber: string;
            customerName: string | null;
        };
        LiveFleetViewPlace: {
            name: string;
            latitude: number | null;
            longitude: number | null;
        };
        LiveFleetViewPosition: {
            latitude: number;
            longitude: number;
            /** Format: date-time */
            recordedAt: string;
            source: string;
            speedKph: number | null;
            headingDegrees: number | null;
            /** Format: int64 */
            ageSeconds: number;
        };
        LiveFleetViewStop: {
            /** Format: uuid */
            stopId: string;
            /** Format: int32 */
            sequence: number;
            name: string | null;
            address: string | null;
            latitude: number | null;
            longitude: number | null;
            /** @enum {string} */
            executionStatus: "PENDING" | "ARRIVED" | "IN_SERVICE" | "COMPLETED" | "SKIPPED" | "FAILED";
            windowStart: string | null;
            windowEnd: string | null;
            /** Format: date-time */
            plannedEtaAt: string | null;
            /** Format: date-time */
            actualArrivalAt: string | null;
            /** Format: date-time */
            actualDepartureAt: string | null;
        };
        LiveFleetViewTotals: {
            /** Format: int32 */
            total: number;
            /** Format: int32 */
            onTime: number;
            /** Format: int32 */
            atRisk: number;
            /** Format: int32 */
            late: number;
            /** Format: int32 */
            noSignal: number;
            /** Format: int32 */
            unknown: number;
        };
        LiveFleetViewTrackPoint: {
            latitude: number;
            longitude: number;
            /** Format: date-time */
            recordedAt: string;
            source: string;
        };
        LiveFleetViewTripDetail: {
            vehicle: components["schemas"]["LiveFleetViewVehicle"];
            origin: components["schemas"]["LiveFleetViewPlace"] | null;
            stops: components["schemas"]["LiveFleetViewStop"][];
            track: components["schemas"]["LiveFleetViewTrackPoint"][];
            nextStopOrders: components["schemas"]["LiveFleetViewOrderRef"][];
        };
        LiveFleetViewVehicle: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** @enum {string} */
            tripStatus: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
            /** Format: uuid */
            carrierId: string | null;
            carrierName: string | null;
            vehiclePlate: string | null;
            driverName: string | null;
            /** Format: date-time */
            departedAt: string | null;
            /** @enum {string} */
            state: "ON_TIME" | "AT_RISK" | "LATE" | "NO_SIGNAL" | "UNKNOWN";
            /** @enum {string} */
            signal: "LIVE" | "STALE" | "NONE";
            /** @enum {string} */
            scheduleState: "ON_TIME" | "AT_RISK" | "LATE" | "UNKNOWN";
            position: components["schemas"]["LiveFleetViewPosition"] | null;
            nextStop: components["schemas"]["LiveFleetViewNextStop"] | null;
            /** Format: int32 */
            stopsDone: number;
            /** Format: int32 */
            stopsTotal: number;
            /** Format: int32 */
            openIncidents: number;
            vehicleHasGps: boolean;
            /** Format: date-time */
            stoppedSince: string | null;
            /** Format: int32 */
            stoppedMinutes: number | null;
        };
        LocationBatchRequest: {
            locations: components["schemas"]["LocationUpsertRequest"][];
        };
        LocationBatchResult: {
            /** Format: int32 */
            submitted?: number;
            /** Format: int32 */
            succeeded?: number;
            /** Format: int32 */
            failed?: number;
            results?: components["schemas"]["LocationBatchResultItem"][];
        };
        LocationBatchResultItem: {
            /** Format: int32 */
            index?: number;
            reference?: string;
            result?: components["schemas"]["LocationUpsertResult"];
            error?: components["schemas"]["IntegrationItemError"];
        };
        LocationFilter: {
            search?: string;
            /** @enum {string} */
            type?: "WAREHOUSE" | "DISTRIBUTION_CENTER" | "PLANT" | "HUB" | "OTHER" | "CUSTOMER" | "STORE" | "BRANCH" | "DELIVERY_POINT";
            /** @enum {string} */
            role?: "ORIGIN" | "DESTINATION";
            /** Format: uuid */
            zoneId?: string;
            active?: boolean;
        };
        LocationFrequencyDateRangeRequest: {
            /** Format: date */
            effectiveFrom?: string;
            /** Format: date */
            effectiveTo?: string;
        };
        LocationFrequencyRequest: {
            /** Format: uuid */
            frequencyId: string;
            /** Format: date */
            effectiveFrom?: string;
            /** Format: date */
            effectiveTo?: string;
        };
        LocationFrequencyView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            frequencyId: string;
            frequencyCode: string | null;
            frequencyName: string | null;
            /** Format: date */
            effectiveFrom: string | null;
            /** Format: date */
            effectiveTo: string | null;
            active: boolean;
            /** Format: date-time */
            createdAt: string;
        };
        LocationImportPreview: {
            code: string | null;
            /** @enum {string} */
            outcome: "CREATE" | "SKIPPED_DUPLICATE" | "REJECTED";
            /** Format: int32 */
            rowNumber: number;
            name: string | null;
            /** @enum {string|null} */
            type: "WAREHOUSE" | "DISTRIBUTION_CENTER" | "PLANT" | "HUB" | "OTHER" | "CUSTOMER" | "STORE" | "BRANCH" | "DELIVERY_POINT" | null;
            roles: ("ORIGIN" | "DESTINATION")[];
            zoneCode: string | null;
            country: string;
            timeZone: string;
            latitude: number | null;
            longitude: number | null;
            /** Format: int32 */
            serviceTimeMinutes: number;
            externalSystem: string | null;
            externalReference: string | null;
        };
        LocationProposalServiceLocationProposalView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            locationId: string;
            locationCode: string;
            locationName: string;
            locationAddress: string | null;
            currentLatitude: number | null;
            currentLongitude: number | null;
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** Format: uuid */
            tripStopId: string;
            /** Format: int32 */
            stopSequence: number | null;
            proposedByName: string | null;
            latitude: number;
            longitude: number;
            accuracyM: number | null;
            previousLatitude: number | null;
            previousLongitude: number | null;
            /** Format: int32 */
            distanceFromCurrentM: number | null;
            note: string | null;
            /** Format: date-time */
            capturedAt: string;
            /** @enum {string} */
            status: "PENDING" | "APPROVED" | "REJECTED";
            reviewedByName: string | null;
            /** Format: date-time */
            reviewedAt: string | null;
            reviewNote: string | null;
            /** Format: date-time */
            createdAt: string;
        };
        LocationRequest: {
            code: string;
            name: string;
            /** @enum {string} */
            type: "WAREHOUSE" | "DISTRIBUTION_CENTER" | "PLANT" | "HUB" | "OTHER" | "CUSTOMER" | "STORE" | "BRANCH" | "DELIVERY_POINT";
            roles: ("ORIGIN" | "DESTINATION")[];
            address?: string;
            addressReference?: string;
            district?: string;
            province?: string;
            department?: string;
            country: string;
            timeZone: string;
            latitude?: number;
            longitude?: number;
            /** Format: uuid */
            zoneId?: string;
            /** Format: int32 */
            serviceTimeMinutes: number;
            externalSystem?: string;
            externalReference?: string;
            contactName?: string;
            contactPhone?: string;
            deliveryInstructions?: string;
            /** @enum {string} */
            geoSource?: "MANUAL" | "GEOCODED" | "FIELD_CAPTURED";
            /** @enum {string} */
            geoPrecision?: "ADDRESS" | "STREET" | "LOCALITY" | "REGION";
            contactEmail?: string;
        };
        LocationResourceRequest: {
            /** Format: uuid */
            locationId: string;
            code: string;
            name: string;
            /** @enum {string} */
            resourceType: "DOCK" | "DOOR" | "BAY" | "YARD";
            /** Format: int32 */
            defaultSlotMinutes?: number;
        };
        LocationResourceView: {
            /** Format: uuid */
            id?: string;
            /** Format: uuid */
            locationId?: string;
            code?: string;
            name?: string;
            /** @enum {string} */
            resourceType?: "DOCK" | "DOOR" | "BAY" | "YARD";
            /** Format: int32 */
            defaultSlotMinutes?: number;
            active?: boolean;
            openingHours?: components["schemas"]["LocationResourceViewDayHoursView"][];
            /** Format: date-time */
            createdAt?: string;
            /** Format: date-time */
            updatedAt?: string;
        };
        LocationResourceViewDayHoursView: {
            /** @enum {string} */
            day?: "MONDAY" | "TUESDAY" | "WEDNESDAY" | "THURSDAY" | "FRIDAY" | "SATURDAY" | "SUNDAY";
            opensAt?: string;
            closesAt?: string;
        };
        LocationUpsertRequest: {
            code: string;
            name: string;
            type: string;
            roles: string[];
            address?: string;
            addressReference?: string;
            district?: string;
            province?: string;
            department?: string;
            country: string;
            timeZone: string;
            latitude?: number;
            longitude?: number;
            zoneCode?: string;
            /** Format: int32 */
            serviceTimeMinutes?: number;
            externalSystem?: string;
            externalReference?: string;
            active?: boolean;
        };
        LocationUpsertResult: {
            /** Format: uuid */
            id?: string;
            code?: string;
            /** @enum {string} */
            outcome?: "CREATED" | "UPDATED" | "UNCHANGED";
        };
        LocationView: {
            /** Format: uuid */
            id: string;
            code: string;
            name: string;
            /** @enum {string} */
            type: "WAREHOUSE" | "DISTRIBUTION_CENTER" | "PLANT" | "HUB" | "OTHER" | "CUSTOMER" | "STORE" | "BRANCH" | "DELIVERY_POINT";
            roles: ("ORIGIN" | "DESTINATION")[];
            address: string | null;
            addressReference: string | null;
            district: string | null;
            province: string | null;
            department: string | null;
            country: string;
            timeZone: string;
            latitude: number | null;
            longitude: number | null;
            /** Format: uuid */
            zoneId: string | null;
            zoneCode: string | null;
            zoneName: string | null;
            /** Format: int32 */
            serviceTimeMinutes: number;
            /** Format: int32 */
            geofenceRadiusM: number | null;
            externalSystem: string | null;
            externalReference: string | null;
            contactName: string | null;
            contactPhone: string | null;
            deliveryInstructions: string | null;
            contactEmail: string | null;
            /** @enum {string|null} */
            geoSource: "MANUAL" | "GEOCODED" | "FIELD_CAPTURED" | null;
            /** @enum {string|null} */
            geoPrecision: "ADDRESS" | "STREET" | "LOCALITY" | "REGION" | null;
            /** Format: date-time */
            geocodedAt: string | null;
            active: boolean;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
        };
        LogisticsDocumentPortDocument: {
            /** Format: uuid */
            id: string;
            sourceSystem: string;
            /** @enum {string} */
            documentType: "INVOICE" | "DELIVERY_NOTE" | "REMISSION_GUIDE" | "GRE_REMITENTE" | "GRE_TRANSPORTISTA" | "OTHER";
            documentNumber: string;
            /** Format: date */
            issueDate: string | null;
            recipientName: string | null;
            amount: number | null;
            currency: string | null;
            externalStatus: string | null;
            /** Format: date-time */
            receivedAt: string;
            issuerTaxId: string | null;
            recipientTaxId: string | null;
            fiscal: components["schemas"]["LogisticsDocumentPortFiscal"];
            recipients: components["schemas"]["LogisticsDocumentPortRecipient"][];
        };
        LogisticsDocumentPortFiscal: {
            fiscalCountry: string | null;
            fiscalDocumentCode: string | null;
            authorizationNumber: string | null;
            /** Format: date */
            transportStartDate: string | null;
            /** Format: date */
            transportEndDate: string | null;
            carrierTaxId: string | null;
            carrierName: string | null;
            vehiclePlate: string | null;
            originAddress: string | null;
            transferReason: string | null;
        };
        LogisticsDocumentPortFiscalIdentity: {
            fiscalCountry: string | null;
            fiscalDocumentCode: string | null;
            authorizationNumber: string | null;
        };
        LogisticsDocumentPortItem: {
            code: string | null;
            additionalCode: string | null;
            description: string;
            quantity: number | null;
            unit: string | null;
        };
        LogisticsDocumentPortRecipient: {
            taxId: string | null;
            name: string | null;
            destinationAddress: string | null;
            transferReason: string | null;
            destinationEstablishmentCode: string | null;
            route: string | null;
            relatedDocumentCode: string | null;
            relatedDocumentNumber: string | null;
            relatedDocumentAuthorizationNumber: string | null;
            /** Format: date */
            relatedDocumentDate: string | null;
            items: components["schemas"]["LogisticsDocumentPortItem"][];
        };
        LogisticsDocumentResultV1: {
            /** Format: uuid */
            id?: string;
            outcome?: string;
            /** Format: int32 */
            linkedOrders?: number;
            unknownOrders?: string[];
        };
        LogisticsDocumentV1: {
            sourceSystem: string;
            documentType: string;
            documentNumber: string;
            /** Format: date */
            issueDate?: string;
            issuerTaxId?: string;
            recipientTaxId?: string;
            recipientName?: string;
            amount?: number;
            currency?: string;
            status?: string;
            orders: components["schemas"]["LogisticsDocumentV1OrderKey"][];
            fiscalCountry?: string;
            fiscalDocumentCode?: string;
            authorizationNumber?: string;
            /** Format: date */
            transportStartDate?: string;
            /** Format: date */
            transportEndDate?: string;
            carrierTaxId?: string;
            carrierName?: string;
            vehiclePlate?: string;
            originAddress?: string;
            transferReason?: string;
            recipients?: components["schemas"]["LogisticsDocumentV1Recipient"][];
        };
        LogisticsDocumentV1Item: {
            code?: string;
            additionalCode?: string;
            description: string;
            quantity?: number;
            unit?: string;
        };
        LogisticsDocumentV1OrderKey: {
            externalSource: string;
            externalReference: string;
        };
        LogisticsDocumentV1Recipient: {
            taxId?: string;
            name?: string;
            destinationAddress?: string;
            transferReason?: string;
            destinationEstablishmentCode?: string;
            route?: string;
            relatedDocumentCode?: string;
            relatedDocumentNumber?: string;
            relatedDocumentAuthorizationNumber?: string;
            /** Format: date */
            relatedDocumentDate?: string;
            items?: components["schemas"]["LogisticsDocumentV1Item"][];
        };
        MappingIssue: {
            field?: string;
            column?: string;
            severity?: string;
            code?: string;
            message?: string;
        };
        MasterMatch: {
            /** @enum {string} */
            status?: "RESOLVED" | "AMBIGUOUS" | "UNKNOWN";
            query?: string;
            /** @enum {string} */
            matchedBy?: "CODE" | "NAME" | "ONLY_ONE";
            /** Format: uuid */
            id?: string;
            code?: string;
            name?: string;
            /** Format: double */
            score?: number;
            candidates?: components["schemas"]["MasterMatchCandidate"][];
            resolved?: boolean;
        };
        MasterMatchCandidate: {
            /** Format: uuid */
            id?: string;
            code?: string;
            name?: string;
            /** Format: double */
            score?: number;
        };
        MaterialProfileBatchResultV1: {
            /** Format: int32 */
            received?: number;
            /** Format: int32 */
            applied?: number;
            /** Format: int32 */
            refused?: number;
            results?: components["schemas"]["MaterialProfileBatchResultV1Item"][];
        };
        MaterialProfileBatchResultV1Item: {
            /** Format: int32 */
            index?: number;
            materialCode?: string;
            outcome?: string;
            message?: string;
        };
        MaterialProfileFilter: {
            search?: string;
        };
        MaterialProfileResultV1: {
            materialCode?: string;
            outcome?: string;
            /** Format: int64 */
            version?: number;
            /** Format: date-time */
            sourceUpdatedAt?: string;
        };
        MaterialProfileView: {
            /** Format: uuid */
            id: string;
            materialCode: string;
            description: string | null;
            sourceSystem: string;
            /** Format: date-time */
            sourceUpdatedAt: string;
            lengthM: number | null;
            widthM: number | null;
            heightM: number | null;
            unitWeightKg: number | null;
            unitVolumeM3: number | null;
            /** @enum {string|null} */
            stackMode: "NONE" | "STACKABLE" | "NESTABLE" | null;
            /** Format: int32 */
            stackMaxQuantity: number | null;
            nestIncrementM: number | null;
            maxTopLoadKg: number | null;
            orientationLocked: boolean;
            /** Format: int64 */
            version: number;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
        };
        MeView: {
            user: components["schemas"]["UserView"];
            companies: components["schemas"]["CompanyAccessView"][];
        };
        MoveOrderRequest: {
            /** Format: uuid */
            targetTripId: string;
        };
        NotificationFeedView: {
            /** Format: int64 */
            unreadCount: number;
            notifications: components["schemas"]["NotificationView"][];
        };
        NotificationView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            type: "TRIP_DELAYED" | "EXCEPTION_OPENED" | "TENDER_REJECTED" | "TENDER_EXPIRED" | "DRIVER_LICENSE_EXPIRING" | "TRIP_COMPLETED" | "TRIP_DISPATCHED" | "TRIP_READY_TO_CLOSE" | "DELIVERY_FAILED" | "TRIP_MESSAGE_RECEIVED" | "AI_DELAY_RISK_HIGH" | "AI_CRITICAL_FINDING";
            /** @enum {string} */
            severity: "INFO" | "WARNING" | "CRITICAL";
            /** @enum {string} */
            entityType: "TRIP" | "DRIVER";
            /** Format: uuid */
            entityId: string;
            entityLabel: string | null;
            messageArgs: {
                [key: string]: unknown;
            };
            /** Format: date-time */
            occurredAt: string;
            /** Format: date-time */
            readAt: string | null;
            /** Format: date-time */
            resolvedAt: string | null;
        };
        OperationalStatusView: {
            /** @enum {string} */
            state: "ACTIVE" | "SUSPENDED";
            /** @enum {string|null} */
            reason: "NON_PAYMENT" | "MANUAL" | "TERMINATED" | null;
            /** Format: date-time */
            appliedAt: string | null;
        };
        OrderAttempts: {
            /** Format: int32 */
            rescheduleCount: number;
            lastReschedule: components["schemas"]["OrderAttemptsRescheduleSummary"] | null;
            redeliveryOf: components["schemas"]["OrderAttemptsOrderLink"] | null;
            /** Format: uuid */
            rootOrderId: string | null;
            /** Format: int32 */
            redeliveryAttempt: number | null;
            redeliveredBy: components["schemas"]["OrderAttemptsOrderLink"] | null;
        };
        OrderAttemptsOrderLink: {
            /** Format: uuid */
            id: string;
            orderNumber: string;
            /** @enum {string} */
            status: "NOT_READY" | "READY_FOR_PLANNING" | "PLANNED" | "IN_EXECUTION" | "DELIVERED" | "PARTIALLY_DELIVERED" | "DELIVERY_FAILED" | "CANCELLED";
        };
        OrderAttemptsRescheduleSummary: {
            /** Format: date */
            fromServiceDate: string;
            /** Format: date */
            toServiceDate: string;
            /** @enum {string} */
            reasonCode: "CUSTOMER_REQUEST" | "CUSTOMER_ABSENT" | "NO_STOCK" | "ADDRESS_ISSUE" | "NO_CAPACITY" | "CREDIT_HOLD" | "WEATHER_OR_ROAD" | "OTHER";
            /** Format: date-time */
            createdAt: string;
        };
        OrderBatchRequest: {
            orders: components["schemas"]["OrderUpsertRequest"][];
        };
        OrderBatchResult: {
            /** Format: int32 */
            submitted?: number;
            /** Format: int32 */
            succeeded?: number;
            /** Format: int32 */
            failed?: number;
            results?: components["schemas"]["OrderBatchResultItem"][];
        };
        OrderBatchResultItem: {
            /** Format: int32 */
            index?: number;
            reference?: string;
            result?: components["schemas"]["OrderUpsertResult"];
            error?: components["schemas"]["IntegrationItemError"];
        };
        OrderBulkRescheduleServiceBulkRescheduleResult: {
            /** Format: int32 */
            submitted: number;
            /** Format: int32 */
            rescheduled: number;
            /** Format: int32 */
            refused: number;
            results: components["schemas"]["OrderBulkRescheduleServiceBulkRescheduleResultItem"][];
        };
        OrderBulkRescheduleServiceBulkRescheduleResultItem: {
            /** Format: int32 */
            index: number;
            /** Format: uuid */
            orderId: string;
            orderNumber: string | null;
            rescheduled: boolean;
            /** @enum {string} */
            outcome: "RESCHEDULED" | "REFUSED";
            /** Format: date */
            fromServiceDate: string | null;
            /** Format: date */
            serviceDate: string | null;
            releasedFromShipment: string | null;
            message: string | null;
        };
        OrderConnectorEventView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            connectorId: string;
            topic: string;
            externalId: string;
            externalNumber: string | null;
            /** @enum {string} */
            status: "RECEIVED" | "CREATED" | "UPDATED" | "UNCHANGED" | "HELD" | "SKIPPED" | "FAILED";
            detail: string | null;
            /** Format: uuid */
            orderId: string | null;
            orderNumber: string | null;
            /** Format: int32 */
            attempts: number;
            /** Format: date-time */
            sourceUpdatedAt: string | null;
            /** Format: date-time */
            receivedAt: string;
            /** Format: date-time */
            processedAt: string | null;
            /** Format: date-time */
            writtenBackAt: string | null;
            retryable: boolean;
        };
        OrderConnectorRequest: {
            type?: string;
            name: string;
            /** Format: uuid */
            originId: string;
            defaultPriority?: string;
            /** Format: int32 */
            serviceDateOffsetDays?: number;
            markReadyForPlanning?: boolean;
            defaultCountry?: string;
            geocodeDestinations?: boolean;
            acceptStatuses?: string;
            cancelStatuses?: string;
            odooBaseUrl?: string;
            odooDatabase?: string;
            odooUsername?: string;
            odooWriteBack?: boolean;
            secret?: string;
            enabled?: boolean;
            /** Format: int64 */
            version?: number;
            storeId?: string;
            apiToken?: string;
            sapb1BaseUrl?: string;
            sapb1CompanyDb?: string;
            sapb1Username?: string;
            sapb1Document?: string;
            sapb1WriteBack?: boolean;
            sapb1WriteBackField?: string;
            sapb1TlsSha256?: string;
        };
        OrderConnectorView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            type: "SHOPIFY" | "WOOCOMMERCE" | "ODOO" | "JUMPSELLER" | "TIENDANUBE" | "SAP_B1";
            name: string;
            externalSource: string;
            enabled: boolean;
            /** Format: uuid */
            integrationClientId: string;
            /** Format: uuid */
            originId: string;
            originCode: string | null;
            defaultPriority: string;
            /** Format: int32 */
            serviceDateOffsetDays: number;
            markReadyForPlanning: boolean;
            defaultCountry: string | null;
            geocodeDestinations: boolean;
            acceptStatuses: string;
            cancelStatuses: string;
            odooBaseUrl: string | null;
            odooDatabase: string | null;
            odooUsername: string | null;
            odooWriteBack: boolean;
            keyConfigured: boolean;
            secretHint: string | null;
            webhookPath: string | null;
            webhookUrl: string | null;
            pollCursor: string | null;
            /** Format: date-time */
            lastPolledAt: string | null;
            lastPollError: string | null;
            /** Format: date-time */
            lastEventAt: string | null;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
            /** Format: int64 */
            version: number;
            storeId: string | null;
            apiTokenConfigured: boolean;
            apiTokenHint: string | null;
            sapb1BaseUrl: string | null;
            sapb1CompanyDb: string | null;
            sapb1Username: string | null;
            /** @enum {string|null} */
            sapb1Document: "ORDERS" | "DELIVERY_NOTES" | null;
            sapb1WriteBack: boolean;
            sapb1WriteBackField: string | null;
            sapb1TlsSha256: string | null;
        };
        OrderDeliveryView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            tripStopId: string;
            /** Format: int32 */
            stopSequence: number | null;
            /** Format: uuid */
            orderId: string;
            orderNumber: string | null;
            /** @enum {string} */
            result: "DELIVERED" | "PARTIAL" | "REJECTED" | "FAILED" | "NOT_ATTEMPTED";
            /** Format: date-time */
            deliveredAt: string | null;
            receiverName: string | null;
            receiverDocument: string | null;
            notes: string | null;
            /** @enum {string} */
            source: "OPERATOR" | "SYSTEM" | "INTEGRATION" | "CARRIER_PORTAL";
            recordedByName: string | null;
            /** Format: date-time */
            recordedAt: string;
            evidence: components["schemas"]["DeliveryEvidenceView"][];
            quantities: components["schemas"]["OrderDeliveryViewDeliveryQuantitiesView"] | null;
            lines: components["schemas"]["OrderDeliveryViewDeliveryLineView"][];
        };
        OrderDeliveryViewDeliveryLineView: {
            /** Format: uuid */
            orderLineId: string;
            /** Format: int32 */
            lineNumber: number | null;
            materialCode: string | null;
            uom: string;
            quantityAttempted: number;
            quantityDelivered: number;
            quantityRefused: number;
            notes: string | null;
        };
        OrderDeliveryViewDeliveryQuantitiesView: {
            attemptedWeightKg: number;
            attemptedVolumeM3: number;
            attemptedPallets: number;
            deliveredWeightKg: number;
            deliveredVolumeM3: number;
            deliveredPallets: number;
            refusedWeightKg: number;
            refusedVolumeM3: number;
            refusedPallets: number;
            outstandingWeightKg: number;
            outstandingVolumeM3: number;
            outstandingPallets: number;
        };
        OrderDetailView: {
            /** Format: uuid */
            id: string;
            orderNumber: string;
            externalSource: string | null;
            externalReference: string | null;
            /** Format: uuid */
            originId: string;
            originCode: string | null;
            originName: string | null;
            /** Format: uuid */
            destinationId: string;
            destinationCode: string | null;
            destinationName: string | null;
            customerName: string | null;
            customerReference: string | null;
            /** Format: date */
            serviceDate: string;
            /** @enum {string} */
            priority: "LOW" | "NORMAL" | "HIGH" | "URGENT";
            requestedWindowStart: string | null;
            requestedWindowEnd: string | null;
            /** @enum {string} */
            status: "NOT_READY" | "READY_FOR_PLANNING" | "PLANNED" | "IN_EXECUTION" | "DELIVERED" | "PARTIALLY_DELIVERED" | "DELIVERY_FAILED" | "CANCELLED";
            /** @enum {string} */
            fulfillmentStatus: "PENDING" | "DELIVERED" | "PARTIALLY_DELIVERED" | "REJECTED" | "FAILED" | "NOT_ATTEMPTED";
            cancelReason: string | null;
            totalWeightKg: number;
            totalVolumeM3: number;
            totalPallets: number;
            declaredWeightKg: number | null;
            declaredVolumeM3: number | null;
            declaredPallets: number | null;
            /** @enum {string} */
            totalsSource: "CALCULATED" | "DECLARED";
            lines: components["schemas"]["OrderDetailViewOrderLineView"][];
            /** Format: int64 */
            version: number;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
            allocatedWeightKg: number;
            allocatedVolumeM3: number;
            allocatedPallets: number;
            pendingWeightKg: number;
            pendingVolumeM3: number;
            pendingPallets: number;
            geometry: components["schemas"]["OrderDetailViewOrderGeometryView"];
            /** Format: uuid */
            orderTypeId: string | null;
            attempts: components["schemas"]["OrderAttempts"];
        };
        OrderDetailViewOrderGeometryView: {
            planningVolumeM3: number;
            floorAreaM2: number;
            maxStackHeightM: number | null;
            maxUnitHeightM: number | null;
            /** Format: int32 */
            stacks: number;
            /** Format: int32 */
            unmeasuredLines: number;
            referenceHeightM: number | null;
            allocatedFloorAreaM2: number;
            pendingFloorAreaM2: number;
        };
        OrderDetailViewOrderLineView: {
            /** Format: uuid */
            id: string;
            /** Format: int32 */
            lineNumber: number;
            materialCode: string;
            materialDescription: string;
            quantity: number;
            uom: string;
            unitWeightKg: number | null;
            unitVolumeM3: number | null;
            lineWeightKg: number | null;
            lineVolumeM3: number | null;
            palletQuantity: number | null;
            lengthM: number | null;
            widthM: number | null;
            heightM: number | null;
            /** @enum {string|null} */
            stackMode: "NONE" | "STACKABLE" | "NESTABLE" | null;
            /** Format: int32 */
            stackMaxQuantity: number | null;
            nestIncrementM: number | null;
            maxTopLoadKg: number | null;
            orientationLocked: boolean | null;
            /** @enum {string|null} */
            physicalSource: "PROFILE" | "ORDER_LINE" | null;
            /** Format: int64 */
            materialProfileVersion: number | null;
            /** @enum {string|null} */
            geometryStatus: "MEASURED" | "UNMEASURED" | "DOES_NOT_FIT" | null;
            geometryReason: string | null;
            /** Format: int32 */
            stacks: number | null;
            stackHeightM: number | null;
            effectiveVolumeM3: number | null;
            floorAreaM2: number | null;
        };
        OrderDraftView: {
            /** Format: int32 */
            index?: number;
            origin?: components["schemas"]["MasterMatch"];
            destination?: components["schemas"]["MasterMatch"];
            customerName?: string;
            customerReference?: string;
            /** Format: date */
            serviceDate?: string;
            /** @enum {string} */
            priority?: "LOW" | "NORMAL" | "HIGH" | "URGENT";
            windowStart?: string;
            windowEnd?: string;
            declaredWeightKg?: number;
            declaredPallets?: number;
            lines?: components["schemas"]["OrderDraftViewLine"][];
            confidence?: {
                [key: string]: string;
            };
            issues?: components["schemas"]["OrderDraftViewIssue"][];
            sourceExcerpt?: string;
            ready?: boolean;
        };
        OrderDraftViewIssue: {
            field?: string;
            /** @enum {string} */
            severity?: "ERROR" | "WARNING";
            code?: string;
            detail?: string;
        };
        OrderDraftViewLine: {
            /** Format: int32 */
            lineNumber?: number;
            material?: components["schemas"]["MasterMatch"];
            materialCode?: string;
            materialDescription?: string;
            quantity?: number;
            uom?: string;
            confidence?: string;
        };
        OrderFilter: {
            orderNumber?: string;
            /** Format: uuid */
            originId?: string;
            /** Format: uuid */
            destinationId?: string;
            /** Format: date */
            serviceDateFrom?: string;
            /** Format: date */
            serviceDateTo?: string;
            /** @enum {string} */
            status?: "NOT_READY" | "READY_FOR_PLANNING" | "PLANNED" | "IN_EXECUTION" | "DELIVERED" | "PARTIALLY_DELIVERED" | "DELIVERY_FAILED" | "CANCELLED";
            /** @enum {string} */
            priority?: "LOW" | "NORMAL" | "HIGH" | "URGENT";
        };
        OrderHoldView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            orderId: string;
            /** @enum {string} */
            holdType: "COMMERCIAL" | "INVENTORY" | "ADDRESS" | "CUSTOMER" | "TRANSPORT" | "INTEGRATION" | "MANUAL" | "OTHER";
            reasonCode: string | null;
            reason: string;
            /** @enum {string} */
            source: "OPERATOR" | "INTEGRATION";
            blocking: boolean;
            active: boolean;
            /** Format: uuid */
            createdBy: string | null;
            /** Format: uuid */
            createdByClient: string | null;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            releasedAt: string | null;
            /** Format: uuid */
            releasedBy: string | null;
            /** Format: uuid */
            releasedByClient: string | null;
            releaseReason: string | null;
            /** Format: int64 */
            version: number;
        };
        OrderImportReport: {
            dryRun: boolean;
            applied: boolean;
            /** Format: uuid */
            batchId: string | null;
            fileName: string | null;
            /** @enum {string} */
            format: "XLSX" | "CSV";
            externalSource: string;
            /** Format: int32 */
            rowCount: number;
            /** Format: int32 */
            orderCount: number;
            /** Format: int32 */
            createdCount: number;
            /** Format: int32 */
            skippedCount: number;
            /** Format: int32 */
            rejectedCount: number;
            /** Format: int32 */
            issueCount: number;
            issuesTruncated: boolean;
            orders: components["schemas"]["OrderImportReportOrderPreview"][];
            issues: components["schemas"]["OrderImportReportIssue"][];
        };
        OrderImportReportIssue: {
            /** Format: int32 */
            rowNumber: number;
            column: string | null;
            externalReference: string | null;
            message: string;
        };
        OrderImportReportOrderPreview: {
            externalReference: string;
            /** @enum {string} */
            outcome: "CREATE" | "SKIPPED_DUPLICATE" | "REJECTED";
            /** Format: int32 */
            firstRowNumber: number;
            originCode: string | null;
            originName: string | null;
            destinationCode: string | null;
            destinationName: string | null;
            customerName: string | null;
            /** Format: date */
            serviceDate: string | null;
            /** @enum {string} */
            priority: "LOW" | "NORMAL" | "HIGH" | "URGENT";
            /** Format: int32 */
            lineCount: number;
            totalWeightKg: number;
            totalVolumeM3: number;
            totalPallets: number;
            /** @enum {string} */
            totalsSource: "CALCULATED" | "DECLARED";
            orderNumber: string | null;
        };
        OrderIntakeRequest: {
            text: string;
            /** @enum {string} */
            source?: "EMAIL" | "WHATSAPP" | "SPREADSHEET" | "TEXT";
            fileName?: string;
        };
        OrderIntakeView: {
            /** @enum {string} */
            aiStatus?: "GENERATED" | "INSTALLATION_DISABLED" | "NOT_CONFIGURED" | "FEATURE_DISABLED" | "COMPANY_DISABLED" | "BUDGET_EXHAUSTED" | "REFUSED" | "TRUNCATED" | "FAILED" | "NOTHING_TO_NARRATE";
            aiModel?: string;
            aiCached?: boolean;
            /** @enum {string} */
            source?: "EMAIL" | "WHATSAPP" | "SPREADSHEET" | "TEXT";
            drafts?: components["schemas"]["OrderDraftView"][];
            warnings?: string[];
            /** Format: int32 */
            readyCount?: number;
            /** Format: date-time */
            generatedAt?: string;
        };
        OrderRedeliveryServiceCashBalance: {
            currency: string;
            terms: number;
            covered: number;
            balance: number;
        };
        OrderRedeliveryServicePendingLine: {
            /** Format: uuid */
            lineId: string;
            /** Format: int32 */
            lineNumber: number;
            materialCode: string;
            materialDescription: string;
            uom: string;
            ordered: number;
            delivered: number;
            pending: number;
        };
        OrderRedeliveryServiceRedeliveryModeView: {
            /** @enum {string} */
            redeliveryMode: "REOPEN" | "REDELIVERY_ORDER";
        };
        OrderRedeliveryServiceRedeliveryPreview: {
            /** Format: uuid */
            orderId: string;
            orderNumber: string;
            /** @enum {string} */
            status: "NOT_READY" | "READY_FOR_PLANNING" | "PLANNED" | "IN_EXECUTION" | "DELIVERED" | "PARTIALLY_DELIVERED" | "DELIVERY_FAILED" | "CANCELLED";
            nextOrderNumber: string;
            /** Format: int32 */
            attempt: number;
            allowed: boolean;
            refusal: string | null;
            /** @enum {string} */
            linesSource: "DELIVERY_LINES" | "FULL_ORDER" | "NONE";
            lines: components["schemas"]["OrderRedeliveryServicePendingLine"][];
            cashOnDelivery: components["schemas"]["OrderRedeliveryServiceCashBalance"] | null;
            /** Format: uuid */
            originId: string;
            originCode: string | null;
            originName: string | null;
        };
        OrderRedeliverySettingsServiceOrderRedeliverySettingsView: {
            /** @enum {string} */
            redeliveryMode: "REOPEN" | "REDELIVERY_ORDER";
        };
        OrderRequest: {
            externalSource?: string;
            externalReference?: string;
            /** Format: uuid */
            originId: string;
            /** Format: uuid */
            destinationId: string;
            customerName?: string;
            customerReference?: string;
            /** Format: date */
            serviceDate: string;
            /** @enum {string} */
            priority: "LOW" | "NORMAL" | "HIGH" | "URGENT";
            requestedWindowStart?: string;
            requestedWindowEnd?: string;
            declaredWeightKg?: number;
            declaredVolumeM3?: number;
            declaredPallets?: number;
            /** Format: int64 */
            version?: number;
            lines: components["schemas"]["OrderRequestOrderLineRequest"][];
            orderType?: string;
        };
        OrderRequestOrderLineRequest: {
            materialCode: string;
            materialDescription: string;
            quantity: number;
            uom: string;
            unitWeightKg?: number;
            unitVolumeM3?: number;
            palletQuantity?: number;
            lengthM?: number;
            widthM?: number;
            heightM?: number;
            /** @enum {string} */
            stackMode?: "NONE" | "STACKABLE" | "NESTABLE";
            /** Format: int32 */
            stackMaxQuantity?: number;
            nestIncrementM?: number;
            maxTopLoadKg?: number;
            orientationLocked?: boolean;
        };
        OrderRescheduleServiceOrderRescheduleView: {
            /** Format: uuid */
            id: string;
            /** Format: date */
            fromServiceDate: string;
            /** Format: date */
            toServiceDate: string;
            /** @enum {string} */
            reasonCode: "CUSTOMER_REQUEST" | "CUSTOMER_ABSENT" | "NO_STOCK" | "ADDRESS_ISSUE" | "NO_CAPACITY" | "CREDIT_HOLD" | "WEATHER_OR_ROAD" | "OTHER";
            note: string | null;
            /** Format: uuid */
            releasedTripId: string | null;
            releasedShipmentNumber: string | null;
            /** Format: date-time */
            createdAt: string;
            /** Format: uuid */
            createdBy: string | null;
        };
        OrderSourceView: {
            /** Format: uuid */
            connectorId: string;
            connectorName: string;
            /** @enum {string} */
            connectorType: "SHOPIFY" | "WOOCOMMERCE" | "ODOO" | "JUMPSELLER" | "TIENDANUBE" | "SAP_B1";
            externalId: string;
            externalNumber: string | null;
            /** @enum {string} */
            lastStatus: "RECEIVED" | "CREATED" | "UPDATED" | "UNCHANGED" | "HELD" | "SKIPPED" | "FAILED";
            /** Format: date-time */
            lastReceivedAt: string;
        };
        OrderStatusCountsView: {
            counts: {
                [key: string]: number;
            };
            /** Format: int64 */
            total: number;
        };
        OrderStatusV1: {
            orderNumber?: string;
            externalSource?: string;
            externalReference?: string;
            status?: string;
            /** Format: date-time */
            cancelledAt?: string;
            cancelReason?: string;
            /** Format: date-time */
            updatedAt?: string;
            redelivery?: components["schemas"]["OrderStatusV1RedeliveryV1"];
        };
        OrderStatusV1LineV1: {
            /** Format: int32 */
            lineNumber?: number;
            materialCode?: string;
            materialDescription?: string;
            quantity?: number;
            uom?: string;
        };
        OrderStatusV1RedeliveryV1: {
            originalOrderNumber?: string;
            originalExternalSource?: string;
            originalExternalReference?: string;
            rootOrderNumber?: string;
            /** Format: int32 */
            attempt?: number;
            reasonCode?: string;
            lines?: components["schemas"]["OrderStatusV1LineV1"][];
        };
        OrderTypeRequest: {
            code: string;
            name: string;
            numberPrefix: string;
            active?: boolean;
        };
        OrderTypeView: {
            /** Format: uuid */
            id: string;
            code: string;
            name: string;
            numberPrefix: string;
            active: boolean;
            /** Format: int64 */
            version: number;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
        };
        OrderUpsertRequest: {
            externalSource: string;
            externalReference: string;
            originCode: string;
            destinationCode: string;
            customerName?: string;
            customerReference?: string;
            /** Format: date */
            serviceDate: string;
            priority: string;
            requestedWindowStart?: string;
            requestedWindowEnd?: string;
            declaredWeightKg?: number;
            declaredVolumeM3?: number;
            declaredPallets?: number;
            lines?: components["schemas"]["OrderUpsertRequestLineRequest"][];
            markReadyForPlanning?: boolean;
            cashOnDelivery?: components["schemas"]["OrderUpsertRequestCashOnDeliveryRequest"];
            orderType?: string;
        };
        OrderUpsertRequestCashOnDeliveryRequest: {
            currency: string;
            amount: number;
            acceptedMethods: string[];
            notes?: string;
        };
        OrderUpsertRequestLineRequest: {
            materialCode: string;
            materialDescription: string;
            quantity: number;
            uom: string;
            unitWeightKg?: number;
            unitVolumeM3?: number;
            palletQuantity?: number;
            lengthM?: number;
            widthM?: number;
            heightM?: number;
            stackMode?: string;
            /** Format: int32 */
            stackMaxQuantity?: number;
            nestIncrementM?: number;
            maxTopLoadKg?: number;
            orientationLocked?: boolean;
        };
        OrderUpsertResult: {
            /** Format: uuid */
            id?: string;
            orderNumber?: string;
            status?: string;
            /** @enum {string} */
            outcome?: "CREATED" | "UPDATED" | "UNCHANGED";
            releaseRefusedBy?: string[];
        };
        OrderView: {
            /** Format: uuid */
            id: string;
            orderNumber: string;
            externalSource: string | null;
            externalReference: string | null;
            /** Format: uuid */
            originId: string;
            originCode: string | null;
            originName: string | null;
            /** Format: uuid */
            destinationId: string;
            destinationCode: string | null;
            destinationName: string | null;
            customerName: string | null;
            customerReference: string | null;
            /** Format: date */
            serviceDate: string;
            /** @enum {string} */
            priority: "LOW" | "NORMAL" | "HIGH" | "URGENT";
            requestedWindowStart: string | null;
            requestedWindowEnd: string | null;
            /** @enum {string} */
            status: "NOT_READY" | "READY_FOR_PLANNING" | "PLANNED" | "IN_EXECUTION" | "DELIVERED" | "PARTIALLY_DELIVERED" | "DELIVERY_FAILED" | "CANCELLED";
            /** @enum {string} */
            fulfillmentStatus: "PENDING" | "DELIVERED" | "PARTIALLY_DELIVERED" | "REJECTED" | "FAILED" | "NOT_ATTEMPTED";
            cancelReason: string | null;
            totalWeightKg: number;
            totalVolumeM3: number;
            totalPallets: number;
            declaredWeightKg: number | null;
            declaredVolumeM3: number | null;
            declaredPallets: number | null;
            /** @enum {string} */
            totalsSource: "CALCULATED" | "DECLARED";
            /** Format: int32 */
            lineCount: number;
            /** Format: int64 */
            version: number;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
            allocatedWeightKg: number;
            allocatedVolumeM3: number;
            allocatedPallets: number;
            pendingWeightKg: number;
            pendingVolumeM3: number;
            pendingPallets: number;
            geometry: components["schemas"]["OrderViewOrderGeometrySummary"];
            /** @enum {string} */
            routeResolution: "RESOLVED" | "NOT_FOUND" | "AMBIGUOUS" | "NOT_CONFIGURED";
            /** Format: uuid */
            routeId: string | null;
            routeCode: string | null;
            routeName: string | null;
            zoneCode: string | null;
            zoneName: string | null;
            /** Format: uuid */
            orderTypeId: string | null;
            attempts: components["schemas"]["OrderAttempts"];
        };
        OrderViewOrderGeometrySummary: {
            planningVolumeM3: number;
            floorAreaM2: number;
            maxStackHeightM: number | null;
            maxUnitHeightM: number | null;
            /** Format: int32 */
            stacks: number | null;
            /** Format: int32 */
            unmeasuredLines: number;
            referenceHeightM: number | null;
        };
        OrganizationView: {
            /** Format: uuid */
            id: string;
            code: string;
            name: string;
        };
        OriginShipmentNumberingServiceOriginShipmentNumberingRequest: {
            prefix: string;
        };
        OriginShipmentNumberingServiceOriginShipmentNumberingView: {
            /** Format: uuid */
            originId: string;
            prefix: string;
            /** Format: int64 */
            lastValue: number;
            nextNumber: string;
        };
        OwnFleetCostProfileRequest: {
            /** Format: uuid */
            vehicleId?: string;
            /** Format: uuid */
            vehicleTypeId?: string;
            currency: string;
            /** Format: date */
            effectiveFrom: string;
            /** Format: date */
            effectiveTo?: string;
            fixedTripAmount?: number;
            fuelPerKm?: number;
            driverPerHour?: number;
            vehiclePerHour?: number;
            maintenancePerKm?: number;
            depreciationPerKm?: number;
            tollAmount?: number;
            notes?: string;
        };
        OwnFleetCostProfileView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            vehicleId: string | null;
            vehicleLabel: string | null;
            /** Format: uuid */
            vehicleTypeId: string | null;
            vehicleTypeLabel: string | null;
            currency: string;
            /** Format: date */
            effectiveFrom: string;
            /** Format: date */
            effectiveTo: string | null;
            active: boolean;
            /** @enum {string} */
            state: "ACTIVE" | "INCOMPLETE" | "EXPIRED" | "FUTURE" | "INACTIVE";
            fixedTripAmount: number | null;
            fuelPerKm: number | null;
            driverPerHour: number | null;
            vehiclePerHour: number | null;
            maintenancePerKm: number | null;
            depreciationPerKm: number | null;
            tollAmount: number | null;
            needsDistance: boolean;
            needsDuty: boolean;
            notes: string | null;
        };
        OwnFleetCostingControllerActiveRequest: {
            active?: boolean;
        };
        OwnFleetQuoteView: {
            /** Format: uuid */
            tripId: string;
            /** @enum {string} */
            nature: "EXTERNAL_CARRIER_PRICE" | "OWN_FLEET_INTERNAL_COST";
            currency: string | null;
            comparableTotal: number | null;
            partialSubtotal: number | null;
            complete: boolean;
            /** Format: uuid */
            profileId: string | null;
            /** @enum {string|null} */
            profileScope: "VEHICLE" | "VEHICLE_TYPE" | null;
            blockingReasons: ("DISTANCE_UNKNOWN" | "DUTY_UNKNOWN")[];
            /** @enum {string|null} */
            unavailableReason: "NO_VEHICLE_ASSIGNED" | "NOT_OWN_FLEET" | "NO_PROFILE_IN_FORCE" | null;
            lines: components["schemas"]["OwnFleetQuoteViewLine"][];
        };
        OwnFleetQuoteViewLine: {
            /** @enum {string} */
            component: "FIXED_TRIP" | "FUEL_PER_KM" | "DRIVER_PER_HOUR" | "VEHICLE_PER_HOUR" | "MAINTENANCE_PER_KM" | "DEPRECIATION_PER_KM" | "TOLL";
            /** @enum {string} */
            status: "APPLIED" | "NOT_CALCULABLE";
            rate: number;
            quantity: number | null;
            /** @enum {string|null} */
            unit: "KM" | "HOUR" | null;
            /** @enum {string|null} */
            quantitySource: "MEASURED_ROUTE" | "STRAIGHT_LINE_ESTIMATE" | "TRIP_EXECUTION_WINDOW" | "RESOURCE_DUTY_WINDOW" | "PROFILE_FLAT" | null;
            amount: number;
            /** @enum {string|null} */
            reason: "DISTANCE_UNKNOWN" | "DUTY_UNKNOWN" | null;
        };
        PageQuery: {
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            sort?: string;
        };
        PageResponseAccrualSummaryView: {
            content?: components["schemas"]["AccrualSummaryView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseAdministeredUserView: {
            content?: components["schemas"]["AdministeredUserView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseAuditEventView: {
            content?: components["schemas"]["AuditEventView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseCarrierInvoiceSummaryView: {
            content?: components["schemas"]["CarrierInvoiceSummaryView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseCarrierView: {
            content?: components["schemas"]["CarrierView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseControlTowerTripView: {
            content?: components["schemas"]["ControlTowerTripView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseCustomerNotificationViewsNotificationView: {
            content?: components["schemas"]["CustomerNotificationViewsNotificationView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseDocumentDeliveryRowView: {
            content?: components["schemas"]["DocumentDeliveryRowView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseDriverView: {
            content?: components["schemas"]["DriverView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseEligibleOrderView: {
            content?: components["schemas"]["EligibleOrderView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseExecutionReviewViewsFindingRow: {
            content?: components["schemas"]["ExecutionReviewViewsFindingRow"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseFleetDocumentView: {
            content?: components["schemas"]["FleetDocumentView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseFreightClaimViewsClaimSummary: {
            content?: components["schemas"]["FreightClaimViewsClaimSummary"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseFrequencyView: {
            content?: components["schemas"]["FrequencyView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseIntegrationClientView: {
            content?: components["schemas"]["IntegrationClientView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseIntegrationRequestView: {
            content?: components["schemas"]["IntegrationRequestView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseLocationView: {
            content?: components["schemas"]["LocationView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseMaterialProfileView: {
            content?: components["schemas"]["MaterialProfileView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseOrderConnectorEventView: {
            content?: components["schemas"]["OrderConnectorEventView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseOrderStatusV1: {
            content?: components["schemas"]["OrderStatusV1"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseOrderView: {
            content?: components["schemas"]["OrderView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponsePlanningRunView: {
            content?: components["schemas"]["PlanningRunView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseRateCardView: {
            content?: components["schemas"]["RateCardView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseRouteView: {
            content?: components["schemas"]["RouteView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseSchedulingRowView: {
            content?: components["schemas"]["SchedulingRowView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseShipmentEventV1: {
            content?: components["schemas"]["ShipmentEventV1"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseShipmentPlanHeaderV1: {
            content?: components["schemas"]["ShipmentPlanHeaderV1"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseShipmentTrackingRowView: {
            content?: components["schemas"]["ShipmentTrackingRowView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseTripView: {
            content?: components["schemas"]["TripView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseVehicleTypeView: {
            content?: components["schemas"]["VehicleTypeView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseVehicleView: {
            content?: components["schemas"]["VehicleView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseWebhookDeliveryView: {
            content?: components["schemas"]["WebhookDeliveryView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseWebhookSubscriptionView: {
            content?: components["schemas"]["WebhookSubscriptionView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PageResponseZoneView: {
            content?: components["schemas"]["ZoneView"][];
            /** Format: int32 */
            page?: number;
            /** Format: int32 */
            size?: number;
            /** Format: int64 */
            totalElements?: number;
        };
        PasswordResetControllerPasswordResetRequest: {
            /** Format: email */
            email: string;
        };
        PayableExportView: {
            /** Format: uuid */
            id: string;
            exportReference: string;
            /** @enum {string} */
            format: "JSON" | "CSV";
            payload: string;
            /** Format: date-time */
            exportedAt: string;
            alreadyExported: boolean;
        };
        PayablePaymentResultV1: {
            /** Format: uuid */
            invoiceId?: string;
            invoiceNumber?: string;
            /** Format: uuid */
            paymentId?: string;
            outcome?: string;
            status?: string;
            paidAmount?: number;
            openBalance?: number;
            /** Format: date */
            dueDate?: string;
        };
        PayablePaymentV1: {
            invoice: components["schemas"]["PayablePaymentV1InvoiceRef"];
            paymentReference: string;
            /** Format: date */
            paidOn: string;
            amount: number;
            currency: string;
            withholdings?: components["schemas"]["PayablePaymentV1Withholding"][];
            sourceSystem?: string;
        };
        PayablePaymentV1InvoiceRef: {
            /** Format: uuid */
            invoiceId?: string;
            carrierTaxId?: string;
            documentType?: string;
            documentNumber?: string;
            carrierCode?: string;
            invoiceNumber?: string;
        };
        PayablePaymentV1Withholding: {
            kind: string;
            amount?: number;
            certificateNumber?: string;
            /** Format: date */
            certificateDate?: string;
        };
        PayableReportViewsAgingCarrier: {
            /** Format: uuid */
            carrierId: string;
            carrierName: string | null;
            currency: string;
            amounts: {
                [key: string]: number;
            };
            total: number;
            /** Format: int64 */
            count: number;
        };
        PayableReportViewsAgingTotal: {
            currency: string;
            amounts: {
                [key: string]: number;
            };
            total: number;
            /** Format: int64 */
            count: number;
        };
        PayableReportViewsAgingView: {
            /** Format: date */
            asOf: string;
            buckets: ("NOT_DUE" | "DAYS_1_30" | "DAYS_31_60" | "DAYS_61_90" | "DAYS_OVER_90" | "NO_DUE_DATE")[];
            totals: components["schemas"]["PayableReportViewsAgingTotal"][];
            carriers: components["schemas"]["PayableReportViewsAgingCarrier"][];
        };
        PayableReportViewsCurrencySummary: {
            currency: string;
            /** Format: int64 */
            overdueCount: number;
            overdueAmount: number;
            /** Format: int64 */
            dueSoonCount: number;
            dueSoonAmount: number;
        };
        PayableReportViewsDuePayableView: {
            /** Format: uuid */
            invoiceId: string;
            invoiceNumber: string;
            /** Format: uuid */
            carrierId: string;
            carrierName: string | null;
            currency: string;
            /** @enum {string} */
            status: "RECEIVED" | "MATCHING" | "MATCHED" | "DISCREPANCY" | "UNDER_REVIEW" | "APPROVED" | "REJECTED" | "EXPORTED" | "SCHEDULED" | "PARTIALLY_PAID" | "PAID" | "ON_HOLD";
            /** Format: date */
            invoiceDate: string;
            /** Format: date */
            dueDate: string;
            /** Format: int64 */
            daysToDue: number;
            openBalance: number;
            paidAmount: number;
            payableAmount: number;
        };
        PayableReportViewsPendingPaymentRequestView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            invoiceId: string;
            invoiceNumber: string;
            carrierName: string | null;
            currency: string;
            amount: number;
            paymentReference: string;
            /** Format: date */
            paidOn: string;
            /** Format: uuid */
            requestedBy: string;
            /** Format: date-time */
            requestedAt: string;
            openBalance: number;
        };
        PayableReportViewsSummaryView: {
            /** Format: date */
            asOf: string;
            /** Format: int32 */
            dueSoonDays: number;
            /** Format: int64 */
            pendingPaymentRequests: number;
            currencies: components["schemas"]["PayableReportViewsCurrencySummary"][];
        };
        PayableRequestsDecisionRequest: {
            comment: string;
        };
        PayableRequestsManualPaymentRequest: {
            paymentReference: string;
            /** Format: date */
            paidOn: string;
            amount: number;
            currency: string;
            withholdings?: components["schemas"]["PayableRequestsReportedWithholdingRequest"][];
        };
        PayableRequestsReasonRequest: {
            reason: string;
        };
        PayableRequestsReportedWithholdingRequest: {
            /** @enum {string} */
            kind: "PE_DETRACTION" | "PE_RETENTION" | "EC_INCOME_TAX_WITHHOLDING" | "EC_VAT_WITHHOLDING";
            amount?: number;
            certificateNumber?: string;
            /** Format: date */
            certificateDate?: string;
        };
        PayableRequestsScheduleRequest: {
            /** Format: date */
            scheduledPaymentDate: string;
        };
        PayableView: {
            /** Format: uuid */
            invoiceId: string;
            invoiceNumber: string;
            /** @enum {string} */
            documentKind: "INVOICE" | "CREDIT_NOTE" | "DEBIT_NOTE";
            fiscalDocumentCode: string | null;
            /** Format: uuid */
            carrierId: string;
            carrierName: string | null;
            currency: string;
            /** @enum {string} */
            status: "RECEIVED" | "MATCHING" | "MATCHED" | "DISCREPANCY" | "UNDER_REVIEW" | "APPROVED" | "REJECTED" | "EXPORTED" | "SCHEDULED" | "PARTIALLY_PAID" | "PAID" | "ON_HOLD";
            /** Format: date */
            invoiceDate: string;
            /** Format: date */
            dueDate: string | null;
            /** Format: int32 */
            paymentTermsDays: number | null;
            /** Format: date */
            scheduledPaymentDate: string | null;
            onHoldReason: string | null;
            netAmount: number;
            withholdings: components["schemas"]["CarrierInvoiceViewWithholdingView"][];
            withholdingTotalAmount: number;
            payableAmount: number;
            paidAmount: number;
            openBalance: number;
            /** Format: int32 */
            daysOverdue: number | null;
            allowedActions: ("SCHEDULE" | "HOLD" | "RELEASE" | "REQUEST_PAYMENT")[];
            payments: components["schemas"]["PayableViewPaymentView"][];
            requests: components["schemas"]["PayableViewPaymentRequestView"][];
        };
        PayableViewPaymentRequestView: {
            /** Format: uuid */
            id: string;
            paymentReference: string;
            /** Format: date */
            paidOn: string;
            amount: number;
            currency: string;
            withholdings: components["schemas"]["ReportedWithholding"][];
            /** @enum {string} */
            status: "PENDING" | "CONFIRMED" | "REJECTED";
            /** Format: uuid */
            requestedBy: string;
            /** Format: date-time */
            requestedAt: string;
            /** Format: uuid */
            decidedBy: string | null;
            /** Format: date-time */
            decidedAt: string | null;
            decisionComment: string | null;
        };
        PayableViewPaymentView: {
            /** Format: uuid */
            id: string;
            paymentReference: string;
            /** Format: date */
            paidOn: string;
            amount: number;
            currency: string;
            withholdings: components["schemas"]["ReportedWithholding"][];
            /** @enum {string} */
            source: "INTEGRATION" | "OPERATOR";
            /** Format: uuid */
            recordedBy: string | null;
            /** Format: uuid */
            confirmedBy: string | null;
            /** Format: date-time */
            createdAt: string;
        };
        PlaceHoldRequest: {
            /** @enum {string} */
            holdType: "COMMERCIAL" | "INVENTORY" | "ADDRESS" | "CUSTOMER" | "TRANSPORT" | "INTEGRATION" | "MANUAL" | "OTHER";
            reasonCode?: string;
            reason: string;
            blocking?: boolean;
        };
        PlanningActionRequest: {
            /** Format: int64 */
            version: number;
            reason?: string;
            engine?: string;
        };
        PlanningKpis: {
            /** Format: int32 */
            trips: number;
            /** Format: int32 */
            vehicles: number;
            /** Format: int32 */
            plannedOrders: number;
            /** Format: int32 */
            unplannedOrders: number;
            /** Format: int32 */
            lateOrders: number;
            totalDistanceKm: number;
            /** Format: int64 */
            totalDurationMinutes: number;
            weightUtilizationPercent: number | null;
            volumeUtilizationPercent: number | null;
            palletUtilizationPercent: number | null;
            distanceEstimated: boolean;
            totalCost: number | null;
            pricing: components["schemas"]["ProposalPricing"];
            floorUtilizationPercent: number | null;
            heightUtilizationPercent: number | null;
        };
        PlanningRunDetailView: {
            run: components["schemas"]["PlanningRunView"];
            trips: components["schemas"]["TripView"][];
        };
        PlanningRunFilter: {
            planNumber?: string;
            /** Format: uuid */
            originId?: string;
            /** Format: date */
            planningDateFrom?: string;
            /** Format: date */
            planningDateTo?: string;
            /** @enum {string} */
            status?: "DRAFT" | "CONFIRMED" | "CANCELLED";
        };
        PlanningRunRequest: {
            /** Format: uuid */
            originId: string;
            /** Format: date */
            planningDate: string;
            notes?: string;
        };
        PlanningRunView: {
            /** Format: uuid */
            id: string;
            planNumber: string;
            /** Format: uuid */
            originId: string;
            originCode: string | null;
            originName: string | null;
            /** Format: date */
            planningDate: string;
            /** @enum {string} */
            mode: "MANUAL" | "AUTOMATIC";
            /** @enum {string} */
            status: "DRAFT" | "CONFIRMED" | "CANCELLED";
            notes: string | null;
            /** Format: int64 */
            tripCount: number;
            /** Format: int64 */
            assignedOrderCount: number;
            /** Format: date-time */
            confirmedAt: string | null;
            /** Format: date-time */
            cancelledAt: string | null;
            cancelReason: string | null;
            /** Format: int64 */
            version: number;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
        };
        PortalArrivalRequest: {
            /** Format: date-time */
            occurredAt?: string;
            notes?: string;
            latitude?: number;
            longitude?: number;
        };
        PortalCashSummaryView: {
            /** Format: date */
            date: string;
            /** @enum {string} */
            scope: "DRIVER" | "CARRIER";
            totals: components["schemas"]["PortalCashSummaryViewCurrencyTotal"][];
            trips: components["schemas"]["PortalCashSummaryViewTripCash"][];
        };
        PortalCashSummaryViewByMethod: {
            cash: number;
            transfer: number;
            yapePlin: number;
            check: number;
            credit: number;
        };
        PortalCashSummaryViewCurrencyTotal: {
            currency: string;
            byMethod: components["schemas"]["PortalCashSummaryViewByMethod"];
            paid: number;
            credit: number;
            toHandIn: number;
            handedIn: number;
            pendingHandIn: number;
            stillToCollect: number;
        };
        PortalCashSummaryViewHandover: {
            /** @enum {string} */
            status: "NOT_COUNTED" | "PENDING" | "CONFIRMED";
            expectedAmount: number;
            handedAmount: number;
            outstanding: number;
        };
        PortalCashSummaryViewItem: {
            /** @enum {string} */
            kind: "ORDER" | "TASK";
            /** Format: uuid */
            id: string;
            label: string;
            customerName: string | null;
            currency: string;
            amount: number;
            collectedHere: number;
            remaining: number;
            /** @enum {string|null} */
            deliveryResult: "DELIVERED" | "PARTIAL" | "REJECTED" | "FAILED" | "NOT_ATTEMPTED" | null;
            collections: components["schemas"]["PortalCashSummaryViewPayment"][];
        };
        PortalCashSummaryViewPayment: {
            /** @enum {string} */
            method: "CASH" | "TRANSFER" | "YAPE_PLIN" | "CHECK" | "CREDIT";
            amount: number;
            reference: string | null;
            /** Format: date-time */
            collectedAt: string;
        };
        PortalCashSummaryViewStopCash: {
            /** Format: uuid */
            stopId: string;
            /** Format: int32 */
            sequence: number;
            destinationName: string | null;
            items: components["schemas"]["PortalCashSummaryViewItem"][];
        };
        PortalCashSummaryViewTripCash: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** @enum {string} */
            tripStatus: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
            driverName: string | null;
            currencies: components["schemas"]["PortalCashSummaryViewTripCurrency"][];
            stops: components["schemas"]["PortalCashSummaryViewStopCash"][];
        };
        PortalCashSummaryViewTripCurrency: {
            currency: string;
            byMethod: components["schemas"]["PortalCashSummaryViewByMethod"];
            paid: number;
            credit: number;
            toHandIn: number;
            stillToCollect: number;
            handover: components["schemas"]["PortalCashSummaryViewHandover"];
        };
        PortalDeliveryView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            result: "DELIVERED" | "PARTIAL" | "REJECTED" | "FAILED" | "NOT_ATTEMPTED";
            /** Format: date-time */
            deliveredAt: string | null;
            receiverName: string | null;
            receiverDocument: string | null;
            notes: string | null;
            /** @enum {string} */
            source: "OPERATOR" | "SYSTEM" | "INTEGRATION" | "CARRIER_PORTAL";
            /** Format: date-time */
            recordedAt: string;
            /** Format: int32 */
            evidenceCount: number;
            refusedWeightKg: number | null;
            refusedVolumeM3: number | null;
            refusedPallets: number | null;
            refusedLines: components["schemas"]["PortalDeliveryViewRefusedLineView"][];
        };
        PortalDeliveryViewRefusedLineView: {
            /** Format: uuid */
            orderLineId: string;
            /** Format: int32 */
            lineNumber: number | null;
            materialCode: string | null;
            quantity: number;
            uom: string;
            notes: string | null;
        };
        PortalDeviceControllerDeviceRegistrationRequest: {
            platform?: string;
            registrationToken?: string;
            appVersion?: string;
        };
        PortalDocumentView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            documentId: string;
            /** @enum {string} */
            documentType: "INVOICE" | "DELIVERY_NOTE" | "REMISSION_GUIDE" | "GRE_REMITENTE" | "GRE_TRANSPORTISTA" | "OTHER";
            documentNumber: string;
            orderNumbers: string[];
            customerName: string | null;
            /** @enum {string} */
            status: "PENDING" | "DELIVERED" | "REJECTED" | "NOT_DELIVERED";
            /** @enum {string|null} */
            reasonCode: "CUSTOMER_ABSENT" | "CUSTOMER_REFUSED" | "CUSTOMER_CLOSED" | "ADDRESS_NOT_FOUND" | "DOCUMENT_ERROR" | "GOODS_REJECTED" | "OTHER" | null;
            remark: string | null;
            /** Format: date-time */
            reportedAt: string | null;
            /** Format: date-time */
            recordedAt: string | null;
            /** Format: date-time */
            returnedAt: string | null;
            editable: boolean;
            evidence: components["schemas"]["DocumentEvidenceRefView"][];
            fiscal: components["schemas"]["LogisticsDocumentPortFiscalIdentity"] | null;
        };
        PortalDriverAppControllerProposalRequest: {
            latitude?: number;
            longitude?: number;
            accuracyM?: number;
            note?: string;
            /** Format: date-time */
            capturedAt?: string;
        };
        PortalIncidentView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            tripStopId: string | null;
            /** Format: int32 */
            stopSequence: number | null;
            /** @enum {string} */
            exceptionType: "TRAFFIC_DELAY" | "VEHICLE_BREAKDOWN" | "CUSTOMER_CLOSED" | "DELIVERY_REJECTED" | "ADDRESS_NOT_FOUND" | "DELIVERY_FAILED" | "OTHER" | "LOAD_DISCREPANCY";
            /** @enum {string} */
            status: "OPEN" | "RESOLVED";
            /** Format: date-time */
            reportedAt: string;
            notes: string | null;
            /** Format: date-time */
            resolvedAt: string | null;
            /** Format: int32 */
            videoCount: number;
        };
        PortalInvoiceViewsDetail: {
            /** Format: uuid */
            id: string;
            invoiceNumber: string;
            /** @enum {string} */
            documentKind: "INVOICE" | "CREDIT_NOTE" | "DEBIT_NOTE";
            fiscalDocumentCode: string | null;
            vatLabel: string | null;
            /** Format: date */
            invoiceDate: string;
            currency: string;
            totalAmount: number;
            /** @enum {string} */
            status: "IN_REVIEW" | "APPROVED" | "SCHEDULED" | "PARTIALLY_PAID" | "PAID" | "ON_HOLD" | "REJECTED";
            /** Format: date */
            dueDate: string | null;
            paidAmount: number;
            openBalance: number | null;
            withholdings: components["schemas"]["CarrierInvoiceViewWithholdingView"][];
            withholdingTotalAmount: number;
            netAmount: number | null;
            payableAmount: number | null;
            rejectionReason: string | null;
            lines: components["schemas"]["PortalInvoiceViewsLine"][];
            payments: components["schemas"]["PortalInvoiceViewsPayment"][];
        };
        PortalInvoiceViewsLine: {
            /** Format: int32 */
            lineNumber: number;
            description: string;
            lineAmount: number;
            /** @enum {string} */
            chargeCode: "FREIGHT" | "BASE" | "DISTANCE" | "WEIGHT" | "VOLUME" | "PALLETS" | "LOADING_METERS" | "STOP_OFF" | "FUEL_SURCHARGE" | "WAITING_TIME" | "TOLL" | "OTHER_ACCESSORIAL" | "PENALTY";
        };
        PortalInvoiceViewsPayment: {
            paymentReference: string;
            /** Format: date */
            paidOn: string;
            amount: number;
            withholdings: components["schemas"]["ReportedWithholding"][];
        };
        PortalInvoiceViewsSummary: {
            /** Format: uuid */
            id: string;
            invoiceNumber: string;
            /** @enum {string} */
            documentKind: "INVOICE" | "CREDIT_NOTE" | "DEBIT_NOTE";
            fiscalDocumentCode: string | null;
            /** Format: date */
            invoiceDate: string;
            currency: string;
            totalAmount: number;
            /** @enum {string} */
            status: "IN_REVIEW" | "APPROVED" | "SCHEDULED" | "PARTIALLY_PAID" | "PAID" | "ON_HOLD" | "REJECTED";
            /** Format: date */
            dueDate: string | null;
            paidAmount: number;
            openBalance: number | null;
            withholdingTotalAmount: number | null;
        };
        PortalPositionRequest: {
            source?: string;
            positions: components["schemas"]["PortalPositionRequestPoint"][];
        };
        PortalPositionRequestPoint: {
            /** Format: date-time */
            recordedAt: string;
            latitude: number;
            longitude: number;
            accuracyM?: number;
            speedKph?: number;
            headingDegrees?: number;
            batteryPercent?: number;
        };
        PortalPositionResult: {
            /** Format: int32 */
            recorded: number;
            /** Format: int32 */
            skipped: number;
            /** Format: int32 */
            refused: number;
        };
        PortalRouteView: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** @enum {string} */
            status: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
            /** @enum {string} */
            phase: "UPCOMING" | "ON_ROAD" | "FINISHED";
            /** Format: int64 */
            tripVersion: number;
            origin: components["schemas"]["PortalRouteViewPoint"] | null;
            stops: components["schemas"]["PortalRouteViewRouteStop"][];
            position: components["schemas"]["PortalRouteViewPosition"] | null;
            start: components["schemas"]["PortalRouteViewStart"] | null;
            legs: components["schemas"]["PortalRouteViewLeg"][];
            distanceKm: number;
            /** @enum {string} */
            provenance: "ROAD" | "ESTIMATE" | "NONE";
            geometry: components["schemas"]["PortalRouteViewGeometry"] | null;
            /** @enum {string|null} */
            sequenceSource: "OPTIMIZED" | "MANUAL" | "DRIVER" | null;
            /** Format: date-time */
            sequenceChangedAt: string | null;
            reorder: components["schemas"]["PortalRouteViewReorder"];
        };
        PortalRouteViewEta: {
            /** Format: date-time */
            arrivalAt: string;
            /** Format: date-time */
            departureAt: string;
            /** @enum {string} */
            source: "MEASURED_ROUTE" | "FALLBACK";
            missesWindow: boolean;
            /** @enum {string} */
            basis: "LIVE" | "PLANNED";
        };
        PortalRouteViewGeometry: {
            encoding: string;
            polyline: string;
            provider: string;
        };
        PortalRouteViewLeg: {
            /** Format: uuid */
            fromStopId: string | null;
            /** Format: uuid */
            toStopId: string;
            distanceKm: number | null;
            /** Format: int64 */
            travelMinutes: number | null;
            /** @enum {string|null} */
            provenance: "ROAD" | "ESTIMATE" | "NONE" | null;
        };
        PortalRouteViewPoint: {
            name: string;
            latitude: number | null;
            longitude: number | null;
        };
        PortalRouteViewPosition: {
            latitude: number;
            longitude: number;
            /** Format: date-time */
            recordedAt: string;
        };
        PortalRouteViewProposal: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            status: "PENDING" | "APPROVED" | "REJECTED" | "SUPERSEDED";
            stopIds: string[];
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            decidedAt: string | null;
            decisionReason: string | null;
        };
        PortalRouteViewReorder: {
            /** @enum {string} */
            mode: "FREE" | "APPROVAL" | "DISABLED";
            allowed: boolean;
            blockers: ("DISABLED" | "NOT_ON_ROAD" | "FEWER_THAN_TWO_PENDING")[];
            requiresApproval: boolean;
            proposal: components["schemas"]["PortalRouteViewProposal"] | null;
        };
        PortalRouteViewRouteStop: {
            /** Format: uuid */
            stopId: string;
            /** Format: int32 */
            sequence: number;
            /** @enum {string} */
            status: "PENDING" | "ARRIVED" | "IN_SERVICE" | "COMPLETED" | "SKIPPED" | "FAILED";
            movable: boolean;
            locationCode: string | null;
            locationName: string | null;
            address: string | null;
            latitude: number | null;
            longitude: number | null;
            windowStart: string | null;
            windowEnd: string | null;
            contactName: string | null;
            contactPhone: string | null;
            /** Format: date-time */
            plannedArrivalAt: string | null;
            eta: components["schemas"]["PortalRouteViewEta"] | null;
        };
        PortalRouteViewStart: {
            /** @enum {string} */
            source: "AT_STOP" | "LIVE_POSITION" | "LAST_STOP" | "ORIGIN" | "PLANNED_DEPARTURE";
            label: string | null;
            latitude: number | null;
            longitude: number | null;
            /** Format: date-time */
            at: string;
        };
        PortalStopOrderView: {
            /** Format: uuid */
            orderId: string;
            orderNumber: string;
            customerName: string | null;
            assignedWeightKg: number;
            assignedVolumeM3: number;
            assignedPallets: number;
            delivery: components["schemas"]["PortalDeliveryView"] | null;
            lines: components["schemas"]["PortalStopOrderViewPortalOrderLineView"][];
            cashOnDelivery: components["schemas"]["PortalStopOrderViewPortalCashOnDeliveryView"] | null;
        };
        PortalStopOrderViewPortalCashOnDeliveryView: {
            currency: string;
            amount: number;
            acceptedMethods: ("CASH" | "TRANSFER" | "YAPE_PLIN" | "CHECK" | "CREDIT")[];
            paid: number;
            onCredit: number;
            remaining: number;
            collections: components["schemas"]["PortalStopOrderViewPortalCollectionView"][];
            collectOnFailedDelivery: boolean;
        };
        PortalStopOrderViewPortalCollectionTaskView: {
            /** Format: uuid */
            taskId: string;
            customerName: string;
            /** @enum {string} */
            documentType: "INVOICE" | "RECEIPT" | "DEBIT_NOTE" | "OTHER";
            documentNumber: string;
            currency: string;
            amount: number;
            acceptedMethods: ("CASH" | "TRANSFER" | "YAPE_PLIN" | "CHECK" | "CREDIT")[];
            /** Format: date */
            dueDate: string | null;
            notes: string | null;
            collected: number;
            remaining: number;
            /** @enum {string} */
            status: "OPEN" | "PARTIAL" | "COLLECTED" | "CANCELLED";
            collections: components["schemas"]["PortalStopOrderViewPortalCollectionView"][];
        };
        PortalStopOrderViewPortalCollectionView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            kind: "COLLECTION" | "ADJUSTMENT";
            /** @enum {string} */
            method: "CASH" | "TRANSFER" | "YAPE_PLIN" | "CHECK" | "CREDIT";
            amount: number;
            reference: string | null;
            /** Format: date-time */
            collectedAt: string;
            hasVoucher: boolean;
            /** @enum {string} */
            source: "CARRIER_PORTAL" | "OFFICE";
        };
        PortalStopOrderViewPortalOrderLineView: {
            /** Format: uuid */
            orderLineId: string;
            /** Format: int32 */
            lineNumber: number;
            materialCode: string;
            materialDescription: string | null;
            quantity: number;
            uom: string;
            unitWeightKg: number | null;
        };
        PortalStopView: {
            /** Format: uuid */
            stopId: string | null;
            /** Format: int32 */
            sequence: number | null;
            destinationName: string | null;
            address: string | null;
            contactName: string | null;
            contactPhone: string | null;
            deliveryInstructions: string | null;
            latitude: number | null;
            longitude: number | null;
            documents: components["schemas"]["PortalDocumentView"][];
            /** @enum {string|null} */
            executionStatus: "PENDING" | "ARRIVED" | "IN_SERVICE" | "COMPLETED" | "SKIPPED" | "FAILED" | null;
            allowedExecutionTransitions: ("PENDING" | "ARRIVED" | "IN_SERVICE" | "COMPLETED" | "SKIPPED" | "FAILED")[] | null;
            /** Format: date-time */
            actualArrivalAt: string | null;
            /** Format: date-time */
            serviceStartedAt: string | null;
            /** Format: date-time */
            actualDepartureAt: string | null;
            orders: components["schemas"]["PortalStopOrderView"][];
            collectionTasks: components["schemas"]["PortalStopOrderViewPortalCollectionTaskView"][];
        };
        PortalTripDetailView: {
            trip: components["schemas"]["PortalTripSummaryView"];
            evidenceEnabled: boolean;
            stops: components["schemas"]["PortalStopView"][];
            incidents: components["schemas"]["PortalIncidentView"][];
            routeChange: components["schemas"]["PortalTripDetailViewRouteChange"] | null;
            start: components["schemas"]["PortalTripDetailViewTripStart"] | null;
        };
        PortalTripDetailViewRouteChange: {
            /** Format: date-time */
            changedAt: string;
            /** @enum {string} */
            source: "OPTIMIZED" | "MANUAL" | "DRIVER";
            baselineKm: number;
            resultKm: number;
        };
        PortalTripDetailViewTripStart: {
            allowed: boolean;
            blockers: ("EXTERNAL_CONFIRMATION_REQUIRED" | "DRIVER_START_DISABLED" | "NO_VEHICLE" | "NO_DRIVER" | "LOAD_CHECK_REQUIRED")[];
            /** @enum {string} */
            dispatchMode: "MANUAL" | "EXTERNAL_REQUIRED" | "HYBRID";
            /** @enum {string} */
            loadCheckMode: "OFF" | "OPTIONAL" | "REQUIRED";
        };
        PortalTripStartRequest: {
            /** Format: date-time */
            startedAt?: string;
            latitude?: number;
            longitude?: number;
            odometerKm?: number;
        };
        PortalTripSummaryView: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** @enum {string} */
            status: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
            /** Format: date */
            planningDate: string;
            /** Format: date-time */
            dispatchedAt: string | null;
            originName: string | null;
            vehicleLicensePlate: string | null;
            driverName: string | null;
            /** Format: int32 */
            stopCount: number;
            /** Format: int32 */
            documentCount: number;
            /** Format: int32 */
            pendingCount: number;
            /** Format: int32 */
            deliveredCount: number;
            /** Format: int32 */
            rejectedCount: number;
            /** Format: int32 */
            notDeliveredCount: number;
            /** Format: int32 */
            returnedCount: number;
            /** Format: int32 */
            orderCount: number;
            /** Format: int32 */
            recordedOrderCount: number;
            locationFeed: components["schemas"]["PortalTripSummaryViewLocationFeed"] | null;
            /** @enum {string} */
            phase: "UPCOMING" | "ON_ROAD" | "FINISHED";
            /** Format: date-time */
            plannedDepartureAt: string | null;
        };
        PortalTripSummaryViewLocationFeed: {
            gpsReporting: boolean;
            /** Format: date-time */
            lastPositionAt: string | null;
            /** @enum {string|null} */
            lastPositionSource: "DEVICE" | "GPS" | null;
        };
        PreviewRow: {
            /** Format: int32 */
            rowNumber?: number;
            status?: string;
            values?: {
                [key: string]: string;
            };
            issues?: components["schemas"]["RowIssue"][];
            duplicate?: components["schemas"]["PreviewRowDuplicate"];
            geocode?: components["schemas"]["PreviewRowGeocode"];
        };
        PreviewRowDuplicate: {
            kind?: string;
            existingCode?: string;
            existingName?: string;
        };
        PreviewRowGeocode: {
            plan?: string;
            query?: string;
        };
        ProactiveAiAlertServiceScanResult: {
            enabled?: boolean;
            /** Format: int32 */
            delayRisks?: number;
            /** Format: int32 */
            criticalFindings?: number;
            /** Format: int32 */
            raised?: number;
            /** Format: date-time */
            scannedAt?: string;
        };
        ProblemClassificationRequest: {
            /** @enum {string} */
            context: "INCIDENT" | "STOP_FAILURE" | "DELIVERY";
            text: string;
            /** Format: uuid */
            stopId?: string;
        };
        ProblemClassificationView: {
            /** @enum {string} */
            aiStatus?: "GENERATED" | "INSTALLATION_DISABLED" | "NOT_CONFIGURED" | "FEATURE_DISABLED" | "COMPANY_DISABLED" | "BUDGET_EXHAUSTED" | "REFUSED" | "TRUNCATED" | "FAILED" | "NOTHING_TO_NARRATE";
            aiModel?: string;
            /** @enum {string} */
            context?: "INCIDENT" | "STOP_FAILURE" | "DELIVERY";
            category?: string;
            description?: string;
            urgency?: string;
            confidence?: string;
            allowed?: string[];
            /** Format: date-time */
            generatedAt?: string;
        };
        ProposalPricing: {
            totalCost: number | null;
            currency: string | null;
            /** @enum {string|null} */
            reason: "NO_TRIPS" | "NO_AGREEMENT_FOR_SOME_TRIP" | "MIXED_CURRENCIES" | "OWN_FLEET_NOT_COSTABLE" | null;
            /** Format: int32 */
            pricedTrips: number;
            /** Format: int32 */
            totalTrips: number;
            /** Format: int32 */
            ownFleetCostedTrips: number;
            /** Format: int32 */
            incompleteTrips: number;
        };
        ProvisionedTenantView: {
            status?: string;
            controlPlaneTenantId?: string;
            externalTenantId?: string;
            externalOrganizationId?: string;
            externalCompanyId?: string;
            resources?: {
                [key: string]: unknown;
            };
            rawReference?: string;
            provisionedAt?: string;
            replayed?: boolean;
            correlationId?: string;
        };
        PublicSurveyRequest: {
            /** Format: int32 */
            rating: number;
            comment?: string;
        };
        PublicSurveyView: {
            /** Format: int32 */
            rating: number;
            comment: string | null;
            /** Format: date-time */
            submittedAt: string;
            alreadySubmitted: boolean;
        };
        PublicTrackingView: {
            companyName: string;
            orderNumber: string;
            reference: string | null;
            destinationName: string | null;
            /** @enum {string} */
            status: "RECEIVED" | "PLANNED" | "IN_TRANSIT" | "ARRIVED" | "DELIVERED" | "PARTIALLY_DELIVERED" | "REJECTED" | "NOT_DELIVERED" | "CANCELLED";
            timeline: components["schemas"]["PublicTrackingViewStep"][];
            arrivalWindow: components["schemas"]["PublicTrackingViewArrivalWindow"] | null;
            carrierName: string | null;
            vehiclePlate: string | null;
            proofOfDelivery: components["schemas"]["PublicTrackingViewProofOfDelivery"] | null;
            timeZone: string;
            /** Format: date-time */
            expiresAt: string;
            /** Format: date-time */
            generatedAt: string;
            survey: components["schemas"]["PublicTrackingViewSurvey"];
        };
        PublicTrackingViewArrivalWindow: {
            /** Format: date-time */
            from: string;
            /** Format: date-time */
            to: string;
            /** @enum {string} */
            basis: "ESTIMATE" | "SERVICE_WINDOW";
        };
        PublicTrackingViewProofOfDelivery: {
            receiverName: string | null;
            /** Format: date-time */
            deliveredAt: string;
        };
        PublicTrackingViewStep: {
            /** @enum {string} */
            code: "RECEIVED" | "PLANNED" | "IN_TRANSIT" | "ARRIVED" | "OUTCOME";
            /** @enum {string} */
            state: "DONE" | "PENDING";
            /** Format: date-time */
            at: string | null;
            /** @enum {string|null} */
            outcome: "RECEIVED" | "PLANNED" | "IN_TRANSIT" | "ARRIVED" | "DELIVERED" | "PARTIALLY_DELIVERED" | "REJECTED" | "NOT_DELIVERED" | "CANCELLED" | null;
        };
        PublicTrackingViewSurvey: {
            available: boolean;
            submitted: boolean;
            /** Format: int32 */
            rating: number | null;
        };
        PublicWidgetLookupRequest: {
            orderNumber?: string;
            verification?: string;
            embedOrigin?: string;
        };
        PublicWidgetLookupView: {
            trackingToken: string;
            trackingPath: string;
            tracking: components["schemas"]["PublicTrackingView"];
        };
        PushDeviceServicePushDeviceView: {
            /** Format: uuid */
            id?: string;
            platform?: string;
            appVersion?: string;
            /** Format: date-time */
            lastSeenAt?: string;
            /** Format: date-time */
            createdAt?: string;
        };
        RateCardFilter: {
            code?: string;
            name?: string;
            /** Format: uuid */
            carrierId?: string;
            /** @enum {string} */
            scope?: "CARRIER" | "ORIGIN" | "LANE" | "ROUTE";
            /** Format: uuid */
            vehicleTypeId?: string;
            currency?: string;
            /** Format: date */
            onDate?: string;
            active?: boolean;
        };
        RateCardRequest: {
            code: string;
            name: string;
            /** Format: uuid */
            carrierId: string;
            /** @enum {string} */
            scope: "CARRIER" | "ORIGIN" | "LANE" | "ROUTE";
            /** Format: uuid */
            originId?: string;
            /** Format: uuid */
            destinationId?: string;
            /** Format: uuid */
            routeId?: string;
            /** Format: uuid */
            vehicleTypeId?: string;
            currency: string;
            /** Format: date */
            validFrom: string;
            /** Format: date */
            validTo?: string;
            baseAmount?: number;
            amountPerKm?: number;
            amountPerKg?: number;
            amountPerM3?: number;
            amountPerPallet?: number;
            minimumAmount?: number;
            amountPerStop?: number;
            fuelSurchargePercent?: number;
            amountPerWaitingHour?: number;
            tollAmount?: number;
            accessorialAmount?: number;
            accessorialLabel?: string;
            maximumAmount?: number;
            amountPerLoadingMeter?: number;
        };
        RateCardView: {
            /** Format: uuid */
            id: string;
            code: string;
            name: string;
            /** Format: uuid */
            carrierId: string;
            carrierCode: string | null;
            carrierName: string | null;
            /** @enum {string} */
            scope: "CARRIER" | "ORIGIN" | "LANE" | "ROUTE";
            /** Format: uuid */
            scopeTargetId: string | null;
            scopeTargetCode: string | null;
            scopeTargetName: string | null;
            /** Format: uuid */
            vehicleTypeId: string | null;
            vehicleTypeCode: string | null;
            vehicleTypeName: string | null;
            currency: string;
            /** Format: date */
            validFrom: string;
            /** Format: date */
            validTo: string | null;
            baseAmount: number | null;
            amountPerKm: number | null;
            amountPerKg: number | null;
            amountPerM3: number | null;
            amountPerPallet: number | null;
            minimumAmount: number | null;
            /** Format: uuid */
            destinationId: string | null;
            destinationCode: string | null;
            destinationName: string | null;
            amountPerStop: number | null;
            fuelSurchargePercent: number | null;
            amountPerWaitingHour: number | null;
            tollAmount: number | null;
            accessorialAmount: number | null;
            accessorialLabel: string | null;
            maximumAmount: number | null;
            amountPerLoadingMeter: number | null;
            active: boolean;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
        };
        ReleaseHoldRequest: {
            releaseReason: string;
            /** Format: int64 */
            version?: number;
        };
        ReleaseRequest: {
            overrideReason?: string;
        };
        ReportedWithholding: {
            /** @enum {string} */
            kind: "PE_DETRACTION" | "PE_RETENTION" | "EC_INCOME_TAX_WITHHOLDING" | "EC_VAT_WITHHOLDING";
            amount: number | null;
            certificateNumber: string | null;
            /** Format: date */
            certificateDate: string | null;
        };
        RescheduleRequestsBulkRescheduleRequest: {
            orderIds: string[];
            /** Format: date */
            serviceDate: string;
            reasonCode: string;
            note?: string;
        };
        RescheduleRequestsRedeliveryRequest: {
            /** Format: date */
            serviceDate: string;
            reasonCode: string;
            note?: string;
            /** Format: uuid */
            originId?: string;
        };
        RescheduleRequestsRescheduleRequest: {
            /** Format: date */
            serviceDate: string;
            reasonCode: string;
            note?: string;
        };
        ResourceBlockView: {
            /** Format: uuid */
            id?: string;
            /** Format: uuid */
            resourceId?: string;
            /** Format: date-time */
            startsAt?: string;
            /** Format: date-time */
            endsAt?: string;
            reason?: string;
        };
        ResourceCalendarRequest: {
            days: components["schemas"]["ResourceCalendarRequestDayHours"][];
        };
        ResourceCalendarRequestDayHours: {
            /** @enum {string} */
            day: "MONDAY" | "TUESDAY" | "WEDNESDAY" | "THURSDAY" | "FRIDAY" | "SATURDAY" | "SUNDAY";
            opensAt: string;
            closesAt: string;
        };
        RevokeTrackingLinkRequest: {
            reason: string;
            /** Format: int64 */
            version?: number;
        };
        RoleView: {
            code: string;
            name: string;
            description: string | null;
            /** @enum {string} */
            scopeLevel: "ORGANIZATION" | "COMPANY" | "CARRIER" | "DRIVER";
            assignable: boolean;
            permissionCodes: string[];
        };
        RouteDetailView: {
            /** Format: uuid */
            id: string;
            code: string;
            name: string;
            /** Format: uuid */
            originId: string;
            originCode: string | null;
            originName: string | null;
            /** Format: uuid */
            zoneId: string | null;
            zoneCode: string | null;
            zoneName: string | null;
            /** Format: uuid */
            frequencyId: string | null;
            frequencyCode: string | null;
            frequencyName: string | null;
            referenceDistanceKm: number | null;
            /** Format: int32 */
            referenceDurationMinutes: number | null;
            stops: components["schemas"]["RouteDetailViewRouteStopView"][];
            active: boolean;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
        };
        RouteDetailViewRouteStopView: {
            /** Format: uuid */
            destinationId: string;
            destinationCode: string | null;
            destinationName: string | null;
            /** Format: int32 */
            sequence: number;
            /** Format: int32 */
            serviceTimeOverrideMinutes: number | null;
            /** Format: int32 */
            destinationServiceTimeMinutes: number | null;
            /** Format: int32 */
            effectiveServiceTimeMinutes: number | null;
        };
        RouteFilter: {
            code?: string;
            name?: string;
            /** Format: uuid */
            originId?: string;
            /** Format: uuid */
            zoneId?: string;
            active?: boolean;
        };
        RouteRequest: {
            code: string;
            name: string;
            /** Format: uuid */
            originId: string;
            /** Format: uuid */
            zoneId?: string;
            /** Format: uuid */
            frequencyId?: string;
            referenceDistanceKm?: number;
            /** Format: int32 */
            referenceDurationMinutes?: number;
            stops: components["schemas"]["RouteRequestRouteStopRequest"][];
        };
        RouteRequestRouteStopRequest: {
            /** Format: uuid */
            destinationId: string;
            /** Format: int32 */
            serviceTimeOverrideMinutes?: number;
        };
        RouteStopOptimizationRequest: {
            /** Format: uuid */
            originId: string;
            destinationIds: string[];
        };
        RouteStopOptimizationView: {
            destinationIds: string[];
            currentDistanceKm: number;
            proposedDistanceKm: number;
            improved: boolean;
            estimated: boolean;
            rationale: string;
            model: string;
        };
        RouteView: {
            /** Format: uuid */
            id: string;
            code: string;
            name: string;
            /** Format: uuid */
            originId: string;
            originCode: string | null;
            originName: string | null;
            /** Format: uuid */
            zoneId: string | null;
            zoneCode: string | null;
            zoneName: string | null;
            /** Format: uuid */
            frequencyId: string | null;
            frequencyCode: string | null;
            frequencyName: string | null;
            referenceDistanceKm: number | null;
            /** Format: int32 */
            referenceDurationMinutes: number | null;
            /** Format: int32 */
            stopCount: number;
            active: boolean;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
        };
        RowIssue: {
            field?: string;
            severity?: string;
            code?: string;
            message?: string;
        };
        SchedulingFilter: {
            /** Format: uuid */
            originId?: string;
            routeCode?: string;
            /** Format: date */
            serviceDateFrom?: string;
            /** Format: date */
            serviceDateTo?: string;
            customer?: string;
            /** @enum {string} */
            priority?: "LOW" | "NORMAL" | "HIGH" | "URGENT";
            /** @enum {string} */
            eligibility?: "ELIGIBLE" | "WARNING" | "BLOCKED";
            hasHold?: boolean;
            /** @enum {string} */
            status?: "NOT_READY" | "READY_FOR_PLANNING" | "PLANNED" | "IN_EXECUTION" | "DELIVERED" | "PARTIALLY_DELIVERED" | "DELIVERY_FAILED" | "CANCELLED";
            frequency?: string;
            orderNumber?: string;
            rescheduled?: boolean;
        };
        SchedulingReason: {
            /** @enum {string} */
            code: "MISSING_ORIGIN" | "MISSING_DESTINATION" | "MISSING_CAPACITY" | "ROUTE_NOT_FOUND" | "ROUTE_AMBIGUOUS" | "ACTIVE_BLOCKING_HOLD" | "CUTOFF_MISSED" | "FREQUENCY_OVERRIDE" | "ROUTE_NOT_CONFIGURED";
            /** @enum {string} */
            severity: "ELIGIBLE" | "WARNING" | "BLOCKED";
            requiresOverride: boolean;
            detail: string;
        };
        SchedulingRowView: {
            /** Format: uuid */
            orderId: string;
            orderNumber: string;
            externalReference: string | null;
            customerName: string | null;
            customerReference: string | null;
            /** Format: uuid */
            originId: string;
            originCode: string | null;
            originName: string | null;
            /** Format: uuid */
            destinationId: string;
            destinationCode: string | null;
            destinationName: string | null;
            /** Format: date */
            scheduledDispatchDate: string;
            /** @enum {string} */
            priority: "LOW" | "NORMAL" | "HIGH" | "URGENT";
            /** @enum {string} */
            status: "NOT_READY" | "READY_FOR_PLANNING" | "PLANNED" | "IN_EXECUTION" | "DELIVERED" | "PARTIALLY_DELIVERED" | "DELIVERY_FAILED" | "CANCELLED";
            totalWeightKg: number;
            totalVolumeM3: number;
            totalPallets: number;
            /** Format: int64 */
            version: number;
            /** @enum {string} */
            eligibility: "ELIGIBLE" | "WARNING" | "BLOCKED";
            requiresOverride: boolean;
            reasons: components["schemas"]["SchedulingReason"][];
            /** Format: date-time */
            releaseDeadline: string | null;
            releaseDeadlineEndOfDay: boolean;
            /** @enum {string} */
            routeResolution: "RESOLVED" | "NOT_FOUND" | "AMBIGUOUS" | "NOT_CONFIGURED";
            routeCode: string | null;
            routeName: string | null;
            routeCandidates: string[];
            locationFrequencyCode: string | null;
            routeFrequencyCode: string | null;
            /** Format: int64 */
            activeHolds: number;
            /** Format: int64 */
            activeBlockingHolds: number;
            attempts: components["schemas"]["OrderAttempts"];
        };
        SchedulingSummaryView: {
            totals: components["schemas"]["SchedulingSummaryViewCounts"];
            groups: components["schemas"]["SchedulingSummaryViewGroup"][];
        };
        SchedulingSummaryViewCounts: {
            /** Format: int64 */
            total: number;
            /** Format: int64 */
            eligible: number;
            /** Format: int64 */
            warning: number;
            /** Format: int64 */
            blocked: number;
            /** Format: int64 */
            withHolds: number;
            /** Format: int64 */
            released: number;
        };
        SchedulingSummaryViewGroup: {
            /** Format: uuid */
            originId: string;
            originCode: string | null;
            originName: string | null;
            routeCode: string | null;
            routeName: string | null;
            /** Format: date */
            scheduledDispatchDate: string;
            counts: components["schemas"]["SchedulingSummaryViewCounts"];
        };
        SequenceApplyRequest: {
            destinationIds: string[];
            /** Format: int64 */
            version: number;
            source?: string;
        };
        SequenceOptimizationView: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** Format: int64 */
            tripVersion: number;
            /** @enum {string} */
            tripStatus: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
            applicable: boolean;
            notApplicableReason: string | null;
            algorithm: string;
            /** @enum {string} */
            provenance: "ROAD" | "ESTIMATE" | "NONE";
            provider: string | null;
            /** Format: date-time */
            departureAt: string;
            departureAssumed: boolean;
            origin: components["schemas"]["SequenceOptimizationViewPlace"] | null;
            current: components["schemas"]["SequenceOptimizationViewPlan"];
            proposed: components["schemas"]["SequenceOptimizationViewPlan"];
            savingsKm: number;
            savingsPercent: number;
            /** Format: int64 */
            savingsMinutes: number;
            improved: boolean;
            /** Format: int32 */
            unlocatedStops: number;
            lastChange: components["schemas"]["SequenceOptimizationViewLastChange"] | null;
        };
        SequenceOptimizationViewLastChange: {
            /** @enum {string} */
            source: "OPTIMIZED" | "MANUAL" | "DRIVER";
            /** Format: date-time */
            at: string;
            baselineKm: number;
            resultKm: number;
        };
        SequenceOptimizationViewPlace: {
            /** Format: uuid */
            id: string | null;
            code: string | null;
            name: string | null;
            latitude: number | null;
            longitude: number | null;
        };
        SequenceOptimizationViewPlan: {
            destinationIds: string[];
            distanceKm: number;
            /** Format: int64 */
            drivingMinutes: number;
            /** Format: int64 */
            totalMinutes: number;
            /** Format: int32 */
            windowViolations: number;
            /** Format: int32 */
            unscheduledStops: number;
            stops: components["schemas"]["SequenceOptimizationViewStop"][];
        };
        SequenceOptimizationViewStop: {
            /** Format: int32 */
            sequence: number;
            /** Format: uuid */
            destinationId: string;
            code: string | null;
            name: string | null;
            latitude: number | null;
            longitude: number | null;
            windowStart: string | null;
            windowEnd: string | null;
            legKm: number | null;
            /** Format: int64 */
            legMinutes: number | null;
            /** Format: date-time */
            etaArrivalAt: string | null;
            /** Format: date-time */
            etaDepartureAt: string | null;
            /** Format: int64 */
            waitMinutes: number;
            missesWindow: boolean;
        };
        SequencePreviewRequest: {
            destinationIds: string[];
        };
        SettlementControllerDiscrepancyDecisionRequest: {
            /** @enum {string} */
            decision: "OPEN" | "ACCEPTED" | "REJECTED";
            notes?: string;
        };
        SettlementControllerSettlementDecisionRequest: {
            comment?: string;
        };
        ShipmentEventV1: {
            /** Format: uuid */
            id?: string;
            eventType?: string;
            shipmentNumber?: string;
            /** Format: date-time */
            occurredAt?: string;
        };
        ShipmentPlanDeliveryV1: {
            result?: string;
            /** Format: date-time */
            deliveredAt?: string;
            receiverName?: string;
            /** Format: int32 */
            evidenceCount?: number;
            attempted?: components["schemas"]["ShipmentPlanDeliveryV1Amounts"];
            delivered?: components["schemas"]["ShipmentPlanDeliveryV1Amounts"];
            refused?: components["schemas"]["ShipmentPlanDeliveryV1Amounts"];
            lines?: components["schemas"]["ShipmentPlanDeliveryV1Line"][];
        };
        ShipmentPlanDeliveryV1Amounts: {
            weightKg?: number;
            volumeM3?: number;
            pallets?: number;
        };
        ShipmentPlanDeliveryV1Line: {
            /** Format: int32 */
            lineNumber?: number;
            materialCode?: string;
            uom?: string;
            quantityAttempted?: number;
            quantityDelivered?: number;
            quantityRefused?: number;
        };
        ShipmentPlanDriverV1: {
            code?: string;
            name?: string;
            documentNumber?: string;
        };
        ShipmentPlanHeaderV1: {
            /** Format: uuid */
            id?: string;
            companyCode?: string;
            companyName?: string;
            shipmentNumber?: string;
            planNumber?: string;
            /** Format: date */
            planningDate?: string;
            status?: string;
            originCode?: string;
            originName?: string;
            originLatitude?: number;
            originLongitude?: number;
            /** Format: date-time */
            plannedDepartureAt?: string;
            /** Format: date-time */
            readyAt?: string;
            /** Format: date-time */
            actualDepartureAt?: string;
            /** Format: date-time */
            actualCompletionAt?: string;
            carrierCode?: string;
            carrierName?: string;
            vehicleCode?: string;
            vehicleLicensePlate?: string;
            vehicleTypeCode?: string;
            capacitySource?: string;
            maxWeightKg?: number;
            maxVolumeM3?: number;
            maxPallets?: number;
            usedWeightKg?: number;
            usedVolumeM3?: number;
            usedPallets?: number;
            weightUtilizationPct?: number;
            volumeUtilizationPct?: number;
            palletsUtilizationPct?: number;
            /** Format: int32 */
            stopCount?: number;
            /** Format: int64 */
            orderCount?: number;
            /** Format: int64 */
            version?: number;
            /** Format: date-time */
            createdAt?: string;
            /** Format: date-time */
            updatedAt?: string;
            originExternalReference?: string;
            routeCode?: string;
            driver?: components["schemas"]["ShipmentPlanDriverV1"];
        };
        ShipmentPlanOrderV1: {
            /** Format: uuid */
            orderId?: string;
            orderNumber?: string;
            externalSource?: string;
            externalReference?: string;
            destinationCode?: string;
            weightKg?: number;
            volumeM3?: number;
            pallets?: number;
            deliveryResult?: string;
            /** Format: date-time */
            deliveredAt?: string;
            deliveryReceiverName?: string;
            deliveryNotes?: string;
            /** Format: int32 */
            evidenceCount?: number;
            /** Format: int32 */
            stopSequence?: number;
            delivery?: components["schemas"]["ShipmentPlanDeliveryV1"];
        };
        ShipmentPlanStopV1: {
            /** Format: uuid */
            locationId?: string;
            /** Format: int32 */
            sequence?: number;
            locationCode?: string;
            locationName?: string;
            latitude?: number;
            longitude?: number;
            serviceWindowStart?: string;
            serviceWindowEnd?: string;
        };
        ShipmentPlanV1: {
            shipment?: components["schemas"]["ShipmentPlanHeaderV1"];
            stops?: components["schemas"]["ShipmentPlanStopV1"][];
            orders?: components["schemas"]["ShipmentPlanOrderV1"][];
        };
        ShipmentTrackingRowView: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** @enum {string} */
            tripStatus: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
            /** Format: date */
            planningDate: string;
            /** Format: uuid */
            carrierId: string | null;
            carrierName: string | null;
            dispatchReference: string;
            /** Format: date-time */
            dispatchedAt: string;
            /** @enum {string} */
            dispatchVerification: "UNVERIFIED" | "MATCHED" | "MISMATCH" | "OVERRIDDEN";
            vehicleLicensePlate: string | null;
            driverName: string | null;
            originName: string | null;
            originLatitude: number | null;
            originLongitude: number | null;
            /** Format: int32 */
            stopsTotal: number;
            /** Format: int32 */
            stopsResolved: number;
            /** Format: int32 */
            documentCount: number;
            /** Format: int32 */
            pendingCount: number;
            /** Format: int32 */
            deliveredCount: number;
            /** Format: int32 */
            rejectedCount: number;
            /** Format: int32 */
            notDeliveredCount: number;
            /** Format: int32 */
            returnedCount: number;
            /** Format: int32 */
            inconsistentCount: number;
            /** Format: date-time */
            lastReportAt: string | null;
            stops: components["schemas"]["ShipmentTrackingStopView"][];
        };
        ShipmentTrackingStopView: {
            /** Format: uuid */
            stopId: string;
            /** Format: int32 */
            sequence: number;
            destinationName: string | null;
            address: string | null;
            latitude: number | null;
            longitude: number | null;
            /** @enum {string} */
            executionStatus: "PENDING" | "ARRIVED" | "IN_SERVICE" | "COMPLETED" | "SKIPPED" | "FAILED";
            /** Format: int32 */
            documentCount: number;
            /** Format: int32 */
            pendingCount: number;
            /** Format: int32 */
            deliveredCount: number;
            /** Format: int32 */
            rejectedCount: number;
            /** Format: int32 */
            notDeliveredCount: number;
        };
        ShipmentTrackingSummaryView: {
            /** Format: int64 */
            shipments: number;
            /** Format: int64 */
            inTransit: number;
            /** Format: int64 */
            completed: number;
            /** Format: int64 */
            withPendingDocuments: number;
            /** Format: int64 */
            documentsTotal: number;
            /** Format: int64 */
            documentsPending: number;
            /** Format: int64 */
            documentsDelivered: number;
            /** Format: int64 */
            documentsRejected: number;
            /** Format: int64 */
            documentsNotDelivered: number;
            /** Format: int64 */
            awaitingReturn: number;
            /** Format: int64 */
            dispatchMismatches: number;
        };
        SmartImportAnalysis: {
            /** @enum {string} */
            target?: "LOCATIONS" | "CUSTOMERS" | "VEHICLES" | "DRIVERS" | "ORDERS";
            /** @enum {string} */
            preset?: "AUTO" | "DRIVIN";
            fileName?: string;
            fileHash?: string;
            /** Format: int32 */
            rowCount?: number;
            headers?: string[];
            columns?: components["schemas"]["ColumnProfile"][];
            examples?: {
                [key: string]: string[];
            };
            fields?: components["schemas"]["TargetField"][];
            mapping?: components["schemas"]["ColumnMapping"][];
            mappingIssues?: components["schemas"]["MappingIssue"][];
            unusedColumns?: string[];
            mappingBlocking?: boolean;
            /** @enum {string} */
            mappingSource?: "AI" | "PRESET" | "MANUAL";
            aiStatus?: string;
            aiModel?: string;
            aiNotes?: string[];
            summary?: components["schemas"]["SmartImportAnalysisSummary"];
            geocoding?: components["schemas"]["SmartImportAnalysisGeocoding"];
            duplicateCheckComplete?: boolean;
            rows?: components["schemas"]["PreviewRow"][];
        };
        SmartImportAnalysisGeocoding: {
            provider?: string;
            available?: boolean;
            /** Format: int32 */
            withCoordinates?: number;
            /** Format: int32 */
            toGeocode?: number;
            /** Format: int32 */
            withoutAddress?: number;
        };
        SmartImportAnalysisSummary: {
            /** Format: int32 */
            total?: number;
            /** Format: int32 */
            valid?: number;
            /** Format: int32 */
            warnings?: number;
            /** Format: int32 */
            errors?: number;
            /** Format: int32 */
            duplicates?: number;
        };
        SmartImportCommitReport: {
            /** @enum {string} */
            target?: "LOCATIONS" | "CUSTOMERS" | "VEHICLES" | "DRIVERS" | "ORDERS";
            /** Format: int32 */
            received?: number;
            /** Format: int32 */
            created?: number;
            /** Format: int32 */
            skipped?: number;
            /** Format: int32 */
            failed?: number;
            /** Format: int32 */
            withoutCoordinates?: number;
            rows?: components["schemas"]["SmartImportCommitReportRowResult"][];
        };
        SmartImportCommitReportRowResult: {
            /** Format: int32 */
            rowNumber?: number;
            outcome?: string;
            code?: string;
            /** Format: uuid */
            id?: string;
            reference?: string;
            issues?: components["schemas"]["RowIssue"][];
        };
        SmartImportCommitRequest: {
            /** @enum {string} */
            target: "LOCATIONS" | "CUSTOMERS" | "VEHICLES" | "DRIVERS" | "ORDERS";
            fileHash: string;
            /** @enum {string} */
            preset?: "AUTO" | "DRIVIN";
            rows: components["schemas"]["SmartImportCommitRequestRow"][];
        };
        SmartImportCommitRequestRow: {
            /** Format: int32 */
            rowNumber?: number;
            values: {
                [key: string]: string;
            };
        };
        StopReorderResultView: {
            /** @enum {string} */
            outcome: "APPLIED" | "PROPOSED" | "REPLAYED";
            /** Format: uuid */
            proposalId: string | null;
            route: components["schemas"]["PortalRouteView"];
        };
        StopSequenceDecisionRequest: {
            /** Format: int64 */
            version?: number;
            reason?: string;
        };
        StopSequencePreviewView: {
            /** Format: uuid */
            tripId: string;
            /** Format: int64 */
            tripVersion: number;
            /** @enum {string} */
            mode: "FREE" | "APPROVAL" | "DISABLED";
            requiresApproval: boolean;
            changed: boolean;
            start: components["schemas"]["PortalRouteViewStart"];
            /** @enum {string} */
            provenance: "ROAD" | "ESTIMATE" | "NONE";
            before: components["schemas"]["StopSequencePreviewViewRun"];
            after: components["schemas"]["StopSequencePreviewViewRun"];
            deltaKm: number;
            /** Format: int64 */
            deltaMinutes: number;
            windowsNewlyAtRisk: string[];
        };
        StopSequencePreviewViewRun: {
            stopIds: string[];
            distanceKm: number;
            /** Format: int64 */
            drivingMinutes: number;
            /** Format: int64 */
            totalMinutes: number;
            /** Format: int32 */
            windowViolations: number;
            /** Format: int32 */
            unscheduledStops: number;
            stops: components["schemas"]["StopSequencePreviewViewRunStop"][];
        };
        StopSequencePreviewViewRunStop: {
            /** Format: uuid */
            stopId: string;
            /** Format: int32 */
            sequence: number;
            locationName: string | null;
            windowStart: string | null;
            windowEnd: string | null;
            legKm: number | null;
            /** Format: int64 */
            legMinutes: number | null;
            /** Format: date-time */
            etaArrivalAt: string | null;
            /** Format: date-time */
            etaDepartureAt: string | null;
            missesWindow: boolean;
        };
        StopSequenceProposalsView: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** @enum {string} */
            tripStatus: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
            /** Format: int64 */
            tripVersion: number;
            /** @enum {string|null} */
            sequenceSource: "OPTIMIZED" | "MANUAL" | "DRIVER" | null;
            /** Format: date-time */
            sequenceChangedAt: string | null;
            sequenceBaselineKm: number | null;
            sequenceResultKm: number | null;
            proposals: components["schemas"]["StopSequenceProposalsViewProposalView"][];
        };
        StopSequenceProposalsViewProposalView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            status: "PENDING" | "APPROVED" | "REJECTED" | "SUPERSEDED";
            proposedByName: string | null;
            /** Format: date-time */
            createdAt: string;
            /** Format: int64 */
            tripVersion: number;
            stops: components["schemas"]["StopSequenceProposalsViewProposedStop"][];
            distanceKmBefore: number | null;
            distanceKmAfter: number | null;
            /** Format: int32 */
            windowViolationsBefore: number | null;
            /** Format: int32 */
            windowViolationsAfter: number | null;
            decidedByName: string | null;
            /** Format: date-time */
            decidedAt: string | null;
            decisionReason: string | null;
            applicable: boolean;
        };
        StopSequenceProposalsViewProposedStop: {
            /** Format: uuid */
            stopId: string;
            /** Format: int32 */
            sequence: number;
            locationName: string | null;
        };
        StopSequenceRequest: {
            stopIds: string[];
            /** Format: int64 */
            tripVersion?: number;
        };
        SystemInfoResponse: {
            application?: string;
            version?: string;
            commit?: string;
            status?: string;
            profiles?: string[];
            /** Format: date-time */
            timestamp?: string;
        };
        TargetField: {
            key?: string;
            /** @enum {string} */
            kind?: "TEXT" | "CODE" | "INTEGER" | "DECIMAL" | "TIME" | "DATE" | "LATITUDE" | "LONGITUDE" | "PHONE" | "EMAIL" | "ENUM" | "ENUM_LIST";
            required?: boolean;
            /** Format: int32 */
            maxLength?: number;
            unit?: string;
            allowedValues?: string[];
            generated?: boolean;
            hint?: string;
        };
        TaxRegimeView: {
            /** @enum {string} */
            regime: "PE" | "EC" | "GENERIC";
            country: string;
            defaultCountry: string;
            fiscalCurrency: string | null;
            vatLabel: string;
            vatRate: number | null;
            freightVatRate: number | null;
            allowedVatRates: number[];
            breakdownRequired: boolean;
            breakdownTolerance: number;
            documentKinds: components["schemas"]["TaxRegimeViewDocumentKindView"][];
            documentNumber: components["schemas"]["TaxRegimeViewDocumentNumberView"];
            taxId: components["schemas"]["TaxRegimeViewTaxIdView"];
            /** @enum {string} */
            electronicValidation: "EXTERNAL_DEPENDENCY" | "ACCEPTED" | "NOT_ACCEPTED";
            withholdings: components["schemas"]["TaxRegimeViewWithholdingRuleView"][];
            stored: components["schemas"]["TaxRegimeViewStoredView"];
        };
        TaxRegimeViewDocumentKindView: {
            /** @enum {string} */
            kind: "INVOICE" | "CREDIT_NOTE" | "DEBIT_NOTE";
            code: string | null;
            label: string;
        };
        TaxRegimeViewDocumentNumberView: {
            pattern: string | null;
            placeholder: string | null;
            hint: string;
        };
        TaxRegimeViewStoredView: {
            fiscalCountry: string | null;
            vatRate: number | null;
            freightVatRate: number | null;
            withholdings: components["schemas"]["TaxRegimeViewStoredWithholdingView"][];
        };
        TaxRegimeViewStoredWithholdingView: {
            /** @enum {string} */
            kind: "PE_DETRACTION" | "PE_RETENTION" | "EC_INCOME_TAX_WITHHOLDING" | "EC_VAT_WITHHOLDING";
            enabled: boolean | null;
            code: string | null;
            rate: number | null;
            thresholdAmount: number | null;
        };
        TaxRegimeViewTaxIdView: {
            label: string;
            /** @enum {string} */
            rule: "PE_RUC" | "EC_RUC" | "FREE_TEXT";
            /** Format: int32 */
            length: number | null;
            pattern: string | null;
            hint: string;
        };
        TaxRegimeViewWithholdingRuleView: {
            /** @enum {string} */
            kind: "PE_DETRACTION" | "PE_RETENTION" | "EC_INCOME_TAX_WITHHOLDING" | "EC_VAT_WITHHOLDING";
            label: string;
            enabled: boolean;
            code: string | null;
            rate: number | null;
            /** @enum {string} */
            base: "TOTAL" | "SUBTOTAL" | "VAT";
            thresholdAmount: number | null;
            strictlyAboveThreshold: boolean;
            /** Format: int32 */
            scale: number;
            overridable: boolean;
            requiresNoOther: ("PE_DETRACTION" | "PE_RETENTION" | "EC_INCOME_TAX_WITHHOLDING" | "EC_VAT_WITHHOLDING")[];
        };
        TenderOfferV1: {
            shipmentNumber?: string;
            /** Format: int32 */
            attempt?: number;
            status?: string;
            /** Format: date */
            planningDate?: string;
            /** Format: date-time */
            plannedDepartureAt?: string;
            originCode?: string;
            originName?: string;
            /** Format: int32 */
            stopCount?: number;
            offeredAmount?: number;
            currency?: string;
            notes?: string;
            /** Format: date-time */
            sentAt?: string;
            /** Format: date-time */
            expiresAt?: string;
            /** Format: date-time */
            respondedAt?: string;
            responseNotes?: string;
        };
        TenderRequest: {
            offeredAmount?: number;
            currency?: string;
            notes?: string;
            /** Format: date-time */
            expiresAt?: string;
        };
        TenderResponseRequest: {
            notes?: string;
        };
        TenderResponseV1: {
            decision: string;
            reason?: string;
            /** Format: int32 */
            attempt?: number;
        };
        TenderWaterfallView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            tripId: string;
            /** @enum {string} */
            status: "ACTIVE" | "ACCEPTED" | "EXHAUSTED" | "CANCELLED";
            /** Format: int32 */
            maxAttempts: number;
            /** Format: int32 */
            responseMinutes: number;
            /** Format: int32 */
            attemptsUsed: number;
            currentOfferLapsed: boolean;
            autoAdvance: boolean;
            outcomeNote: string | null;
            /** Format: date-time */
            startedAt: string;
            /** Format: date-time */
            completedAt: string | null;
            candidates: components["schemas"]["TenderWaterfallViewCandidateView"][];
        };
        TenderWaterfallViewCandidateView: {
            /** Format: int32 */
            rank: number;
            /** Format: uuid */
            carrierId: string;
            carrierCode: string | null;
            carrierName: string | null;
            /** @enum {string} */
            status: "PENDING" | "OFFERED" | "ACCEPTED" | "REJECTED" | "EXPIRED" | "SKIPPED";
            quotedAmount: number | null;
            quotedCurrency: string | null;
            /** Format: uuid */
            rateCardId: string | null;
            /** Format: uuid */
            tenderId: string | null;
            /** Format: date-time */
            decidedAt: string | null;
        };
        TenderWithdrawRequest: {
            reason: string;
        };
        TolerancePolicyRequest: {
            /** Format: uuid */
            carrierId?: string;
            absoluteAmount?: number;
            percentage?: number;
            currency?: string;
        };
        TolerancePolicyView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            carrierId: string | null;
            carrierName: string | null;
            absoluteAmount: number | null;
            percentage: number | null;
            currency: string | null;
            active: boolean;
            /** Format: date-time */
            updatedAt: string;
        };
        TrackingBatchRequest: {
            provider: string;
            positions: components["schemas"]["TrackingPositionReport"][];
        };
        TrackingBatchResult: {
            /** Format: int32 */
            submitted?: number;
            /** Format: int32 */
            accepted?: number;
            /** Format: int32 */
            stored?: number;
            /** Format: int32 */
            refused?: number;
            results?: components["schemas"]["TrackingBatchResultItem"][];
        };
        TrackingBatchResultItem: {
            /** Format: int32 */
            index?: number;
            shipmentNumber?: string;
            /** @enum {string} */
            outcome?: "RECORDED" | "DUPLICATE" | "THINNED" | "STALE" | "UNKNOWN_SHIPMENT" | "NOT_TRACKABLE" | "INVALID";
            error?: components["schemas"]["IntegrationItemError"];
        };
        TrackingLinkView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            state: "ACTIVE" | "EXPIRED" | "REVOKED";
            /** Format: date-time */
            createdAt: string;
            /** Format: uuid */
            createdBy: string | null;
            /** Format: date-time */
            expiresAt: string;
            /** Format: date-time */
            revokedAt: string | null;
            revokeReason: string | null;
            /** Format: date-time */
            lastViewedAt: string | null;
            /** Format: int64 */
            viewCount: number;
            /** Format: int64 */
            version: number;
            /** @enum {string} */
            issuedFor: "OFFICE" | "CUSTOMER_NOTIFICATION" | "WIDGET";
        };
        TrackingPositionReport: {
            shipmentNumber: string;
            /** Format: date-time */
            occurredAt: string;
            latitude: number;
            longitude: number;
            speedKph?: number;
            headingDegrees?: number;
            externalVehicleReference?: string;
            correlationReference?: string;
        };
        TrackingPositionView: {
            /** Format: uuid */
            id: string | null;
            /** Format: date-time */
            occurredAt: string;
            /** Format: date-time */
            receivedAt: string | null;
            latitude: number;
            longitude: number;
            speedKph: number | null;
            headingDegrees: number | null;
            provider: string;
            externalVehicleReference: string | null;
        };
        TrackingWidgetServiceTrackingWidgetRequest: {
            enabled: boolean;
            allowedOrigins?: string[];
            themeColor?: string;
            /** Format: int64 */
            version?: number;
        };
        TrackingWidgetServiceTrackingWidgetView: {
            configured: boolean;
            enabled: boolean;
            widgetKey: string | null;
            allowedOrigins: string[];
            themeColor: string;
            /** Format: int64 */
            version: number | null;
            /** Format: date-time */
            updatedAt: string | null;
        };
        TransportEventView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            tripId: string;
            /** Format: uuid */
            tripStopId: string | null;
            /** Format: int32 */
            stopSequence: number | null;
            stopDestinationCode: string | null;
            stopDestinationName: string | null;
            /** @enum {string} */
            eventType: "TRIP_CONFIRMED" | "TRIP_READY" | "TRIP_DISPATCHED" | "TRIP_COMPLETED" | "TRIP_CANCELLED" | "ARRIVED_AT_STOP" | "SERVICE_STARTED" | "STOP_COMPLETED" | "STOP_SKIPPED" | "STOP_FAILED" | "DELIVERY_RECORDED" | "TENDER_SENT" | "TENDER_ACCEPTED" | "TENDER_REJECTED" | "TENDER_EXPIRED" | "TENDER_CANCELLED" | "EXCEPTION_REPORTED" | "EXCEPTION_RESOLVED" | "WAREHOUSE_LOADING_STARTED" | "WAREHOUSE_LOAD_READY" | "WAREHOUSE_LOAD_CANCELLED" | "WAREHOUSE_DISPATCH_CONFIRMED";
            /** Format: date-time */
            eventTime: string;
            /** Format: date-time */
            recordedAt: string;
            /** @enum {string} */
            source: "OPERATOR" | "SYSTEM" | "INTEGRATION" | "CARRIER_PORTAL";
            actorName: string | null;
            notes: string | null;
            metadata: string | null;
            distanceToStopKm: number | null;
        };
        TripAssignmentView: {
            /** Format: uuid */
            assignmentId: string;
            /** Format: uuid */
            orderId: string;
            orderNumber: string;
            /** Format: uuid */
            destinationId: string;
            destinationCode: string | null;
            destinationName: string | null;
            customerName: string | null;
            /** Format: date */
            serviceDate: string;
            priority: string;
            requestedWindowStart: string | null;
            requestedWindowEnd: string | null;
            assignedWeightKg: number;
            assignedVolumeM3: number;
            assignedPallets: number;
            wholeOrder: boolean;
            /** Format: date-time */
            assignedAt: string;
            assignedFloorAreaM2: number;
            assignedStackHeightM: number | null;
        };
        TripCapacityView: {
            /** Format: uuid */
            tripId: string;
            /** @enum {string} */
            source: "LIVE" | "SNAPSHOT" | "NONE";
            /** Format: int64 */
            orderCount: number;
            weight: components["schemas"]["CapacityDimension"];
            volume: components["schemas"]["CapacityDimension"];
            pallets: components["schemas"]["CapacityDimension"];
            floor: components["schemas"]["CapacityDimension"];
            height: components["schemas"]["CapacityDimension"];
            withinCapacity: boolean;
            /** @enum {string|null} */
            bindingDimension: "WEIGHT" | "VOLUME" | "FLOOR" | "HEIGHT" | "PALLETS" | null;
        };
        TripCostComponentView: {
            /** @enum {string} */
            component: "BASE" | "DISTANCE" | "WEIGHT" | "VOLUME" | "PALLETS" | "LOADING_METERS" | "STOP_OFF" | "FUEL_SURCHARGE" | "WAITING_TIME" | "TOLL" | "OTHER_ACCESSORIAL" | "MINIMUM_ADJUSTMENT" | "MAXIMUM_ADJUSTMENT";
            /** @enum {string} */
            status: "APPLIED" | "NOT_CALCULABLE";
            rate: number | null;
            quantity: number | null;
            /** @enum {string|null} */
            unit: "KM" | "KG" | "M3" | "PALLET" | "LOADING_METER" | "STOP" | "HOUR" | "PERCENT" | null;
            /** @enum {string|null} */
            quantitySource: "ROUTE_REFERENCE" | "ORDER_DECLARED_TOTALS" | "MEASURED_ROUTE" | "TRIP_STOPS" | "LINEHAUL_SUBTOTAL" | "RECORDED_WAITING" | "EFFECTIVE_GEOMETRY" | null;
            amount: number;
            /** @enum {string|null} */
            reason: "DISTANCE_UNKNOWN" | "WEIGHT_UNKNOWN" | "VOLUME_UNKNOWN" | "PALLETS_UNKNOWN" | "STOPS_UNKNOWN" | "WAITING_NOT_RECORDED" | "FLOOR_AREA_UNKNOWN" | "LOAD_WIDTH_UNKNOWN" | null;
        };
        TripCostView: {
            /** Format: uuid */
            tripId: string;
            priced: boolean;
            currency: string | null;
            estimatedAmount: number | null;
            /** Format: date-time */
            estimatedAt: string | null;
            /** Format: uuid */
            rateCardId: string | null;
            rateCardCode: string | null;
            rateCardName: string | null;
            /** @enum {string|null} */
            rateCardScope: "CARRIER" | "ORIGIN" | "LANE" | "ROUTE" | null;
            estimateComplete: boolean;
            components: components["schemas"]["TripCostComponentView"][];
            actualAmount: number | null;
            actualReference: string | null;
            actualNotes: string | null;
            /** Format: date-time */
            actualRecordedAt: string | null;
            variance: number | null;
            closed: boolean;
            /** Format: date-time */
            closedAt: string | null;
            /** Format: date-time */
            updatedAt: string | null;
        };
        TripCreateRequest: {
            /** Format: uuid */
            vehicleId?: string;
            /** Format: date-time */
            plannedDepartureAt?: string;
            /** Format: int64 */
            version: number;
        };
        TripDetailView: {
            trip: components["schemas"]["TripView"];
            assignments: components["schemas"]["TripAssignmentView"][];
            stops: components["schemas"]["TripStopView"][];
            exceptions: components["schemas"]["TripExceptionView"][];
            deliveries: components["schemas"]["OrderDeliveryView"][];
            routing: components["schemas"]["TripRouteMetrics"];
            compliance: components["schemas"]["ComplianceFinding"][];
        };
        TripDocumentQueryServiceOrderDocuments: {
            /** Format: uuid */
            orderId: string;
            documents: components["schemas"]["LogisticsDocumentPortDocument"][];
        };
        TripDriverAppControllerReviewRequest: {
            note?: string;
        };
        TripDriverRequest: {
            /** Format: uuid */
            driverId?: string;
            /** Format: int64 */
            version: number;
        };
        TripEmissionView: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** @enum {string} */
            status: "CALCULATED" | "NO_VEHICLE" | "NO_FACTOR" | "NO_DISTANCE";
            kgCo2e: number | null;
            distanceKm: number | null;
            estimated: boolean;
            /** Format: int32 */
            unmeasurableLegs: number;
            provider: string | null;
            vehiclePlate: string | null;
            /** Format: uuid */
            vehicleTypeId: string | null;
            vehicleTypeCode: string | null;
            vehicleTypeName: string | null;
            /** @enum {string|null} */
            fuelType: "DIESEL" | "GASOLINE" | "LPG" | "CNG" | "ELECTRIC" | "HYBRID" | "OTHER" | null;
            factorKgCo2ePerKm: number | null;
            /** @enum {string} */
            basis: "WEIGHT" | "EFFECTIVE_VOLUME" | "FLOOR_AREA" | "PALLETS" | "STOPS" | "EQUAL";
            weightKg: number;
            gramsPerTonneKm: number | null;
            /** Format: int32 */
            unallocatedOrderCount: number;
            /** @enum {string|null} */
            unallocatedReason: "NO_BASIS" | "NO_MEASURABLE_ORDER" | "NO_ORDERS" | null;
            orders: components["schemas"]["TripEmissionViewOrderEmission"][];
        };
        TripEmissionViewOrderEmission: {
            /** Format: uuid */
            assignmentId: string;
            /** Format: uuid */
            orderId: string;
            orderNumber: string;
            customerLabel: string | null;
            /** Format: uuid */
            destinationId: string | null;
            destinationLabel: string | null;
            basisQuantity: number | null;
            share: number | null;
            kgCo2e: number | null;
        };
        TripExceptionRequest: {
            /** Format: uuid */
            tripStopId?: string;
            /** @enum {string} */
            exceptionType: "TRAFFIC_DELAY" | "VEHICLE_BREAKDOWN" | "CUSTOMER_CLOSED" | "DELIVERY_REJECTED" | "ADDRESS_NOT_FOUND" | "DELIVERY_FAILED" | "OTHER" | "LOAD_DISCREPANCY";
            /** Format: date-time */
            occurredAt?: string;
            notes?: string;
        };
        TripExceptionResolutionRequest: {
            /** Format: date-time */
            occurredAt?: string;
            notes: string;
        };
        TripExceptionView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            tripId: string;
            /** Format: uuid */
            tripStopId: string | null;
            /** Format: int32 */
            stopSequence: number | null;
            stopDestinationCode: string | null;
            stopDestinationName: string | null;
            /** @enum {string} */
            exceptionType: "TRAFFIC_DELAY" | "VEHICLE_BREAKDOWN" | "CUSTOMER_CLOSED" | "DELIVERY_REJECTED" | "ADDRESS_NOT_FOUND" | "DELIVERY_FAILED" | "OTHER" | "LOAD_DISCREPANCY";
            /** @enum {string} */
            status: "OPEN" | "RESOLVED";
            /** Format: date-time */
            reportedAt: string;
            notes: string | null;
            /** Format: date-time */
            resolvedAt: string | null;
            resolutionNotes: string | null;
            /** Format: int32 */
            videoCount: number;
        };
        TripExecutionRequest: {
            /** Format: int64 */
            version: number;
            /** Format: date-time */
            occurredAt?: string;
            overrideReason?: string;
        };
        TripFilter: {
            shipmentNumber?: string;
            /** @enum {string} */
            status?: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
            /** Format: uuid */
            originId?: string;
            /** Format: uuid */
            carrierId?: string;
            /** Format: uuid */
            vehicleId?: string;
            /** Format: uuid */
            driverId?: string;
            /** Format: date */
            planningDateFrom?: string;
            /** Format: date */
            planningDateTo?: string;
        };
        TripLoadCheckServiceDiscrepancyView: {
            /** Format: uuid */
            orderId: string;
            orderNumber: string;
            /** Format: uuid */
            orderLineId: string | null;
            materialCode: string | null;
            materialDescription: string | null;
            uom: string | null;
            /** @enum {string} */
            kind: "MISSING" | "EXTRA" | "DAMAGED";
            quantity: number | null;
            reason: string;
        };
        TripLoadCheckServiceLoadCheckView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            outcome: "CONFIRMED" | "WITH_DISCREPANCIES";
            notes: string | null;
            hasPhoto: boolean;
            /** Format: date-time */
            checkedAt: string;
            checkedByName: string | null;
            /** Format: uuid */
            tripExceptionId: string | null;
            discrepancies: components["schemas"]["TripLoadCheckServiceDiscrepancyView"][];
        };
        TripLoadCheckServiceTripLoadCheckView: {
            /** Format: uuid */
            tripId: string;
            /** @enum {string} */
            mode: "OFF" | "OPTIONAL" | "REQUIRED";
            check: components["schemas"]["TripLoadCheckServiceLoadCheckView"] | null;
            photosEnabled: boolean;
        };
        TripMessageServiceTripMessageThreadView: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            messages: components["schemas"]["TripMessageServiceTripMessageView"][];
            /** Format: int32 */
            unreadCount: number;
            photosEnabled: boolean;
        };
        TripMessageServiceTripMessageView: {
            /** Format: uuid */
            id: string;
            /** @enum {string} */
            authorSide: "CARRIER" | "OFFICE";
            authorName: string | null;
            body: string | null;
            hasPhoto: boolean;
            /** Format: date-time */
            sentAt: string;
            /** Format: date-time */
            readAt: string | null;
            mine: boolean;
        };
        TripMessageServiceUnreadTripView: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** Format: int32 */
            unreadCount: number;
            /** Format: date-time */
            lastMessageAt: string;
        };
        TripRouteMetrics: {
            totalDistanceKm: number;
            totalDuration: string;
            legs: components["schemas"]["TripRouteMetricsTripRouteLegView"][];
            provider: string | null;
            estimated: boolean;
            /** Format: int32 */
            unmeasurableLegs: number;
            complete: boolean;
        };
        TripRouteMetricsTripRouteLegView: {
            /** Format: int32 */
            fromStopSequence: number | null;
            fromLabel: string;
            /** Format: int32 */
            toStopSequence: number;
            toLabel: string;
            distanceKm: number;
            /** Format: int64 */
            travelMinutes: number;
            estimated: boolean;
        };
        TripRouteRequest: {
            /** Format: uuid */
            routeId?: string;
            applySequence?: boolean;
            /** Format: int64 */
            version: number;
        };
        TripStopExecutionRequest: {
            /** Format: date-time */
            occurredAt?: string;
            notes?: string;
        };
        TripStopFailureRequest: {
            /** Format: date-time */
            occurredAt?: string;
            /** @enum {string} */
            exceptionType: "TRAFFIC_DELAY" | "VEHICLE_BREAKDOWN" | "CUSTOMER_CLOSED" | "DELIVERY_REJECTED" | "ADDRESS_NOT_FOUND" | "DELIVERY_FAILED" | "OTHER" | "LOAD_DISCREPANCY";
            notes?: string;
        };
        TripStopOrderRequest: {
            destinationIds: string[];
        };
        TripStopView: {
            /** Format: uuid */
            id: string;
            /** Format: int32 */
            sequence: number;
            /** Format: uuid */
            destinationId: string;
            destinationCode: string | null;
            destinationName: string | null;
            latitude: number | null;
            longitude: number | null;
            address: string | null;
            serviceWindowStart: string | null;
            serviceWindowEnd: string | null;
            /** Format: int64 */
            orderCount: number;
            /** @enum {string} */
            executionStatus: "PENDING" | "ARRIVED" | "IN_SERVICE" | "COMPLETED" | "SKIPPED" | "FAILED";
            allowedExecutionTransitions: ("PENDING" | "ARRIVED" | "IN_SERVICE" | "COMPLETED" | "SKIPPED" | "FAILED")[];
            /** Format: date-time */
            actualArrivalAt: string | null;
            /** Format: date-time */
            serviceStartedAt: string | null;
            /** Format: date-time */
            actualDepartureAt: string | null;
            executionNotes: string | null;
            /** Format: int64 */
            dwellMinutes: number | null;
            /** Format: int32 */
            openExceptionCount: number;
            /** Format: date-time */
            etaArrivalAt: string | null;
            /** Format: date-time */
            etaDepartureAt: string | null;
            /** @enum {string|null} */
            etaSource: "MEASURED_ROUTE" | "FALLBACK" | null;
            /** Format: date-time */
            etaCalculatedAt: string | null;
            etaMissesWindow: boolean;
            contactName: string | null;
            contactPhone: string | null;
            deliveryInstructions: string | null;
        };
        TripTenderView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            tripId: string;
            /** Format: int32 */
            attempt: number;
            /** @enum {string} */
            status: "DRAFT" | "SENT" | "ACCEPTED" | "REJECTED" | "EXPIRED" | "CANCELLED";
            /** Format: uuid */
            carrierId: string;
            carrierName: string | null;
            offeredAmount: number | null;
            currency: string | null;
            notes: string | null;
            /** Format: date-time */
            expiresAt: string | null;
            /** Format: date-time */
            sentAt: string | null;
            /** Format: date-time */
            respondedAt: string | null;
            /** @enum {string|null} */
            responseSource: "OPERATOR" | "INTEGRATION" | null;
            /** Format: uuid */
            respondedByClient: string | null;
            responseNotes: string | null;
            /** Format: date-time */
            expiredAt: string | null;
            /** Format: date-time */
            cancelledAt: string | null;
            cancelReason: string | null;
            allowedTransitions: ("DRAFT" | "SENT" | "ACCEPTED" | "REJECTED" | "EXPIRED" | "CANCELLED")[];
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
        };
        TripTrackingView: {
            shipmentNumber: string;
            status: string;
            trackable: boolean;
            providerConfigured: boolean;
            vehicleCode: string | null;
            vehicleLicensePlate: string | null;
            lastPosition: components["schemas"]["TrackingPositionView"] | null;
            track: components["schemas"]["TrackingPositionView"][];
        };
        TripVehicleRequest: {
            /** Format: uuid */
            vehicleId: string;
            /** Format: date-time */
            plannedDepartureAt?: string;
            /** Format: int64 */
            version: number;
        };
        TripView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            companyId: string;
            /** Format: uuid */
            planningRunId: string;
            planNumber: string | null;
            /** Format: date */
            planningDate: string;
            /** Format: int32 */
            tripNumber: number;
            shipmentNumber: string;
            /** @enum {string} */
            status: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
            /** Format: uuid */
            originId: string | null;
            originCode: string | null;
            originName: string | null;
            originLatitude: number | null;
            originLongitude: number | null;
            /** Format: uuid */
            vehicleId: string | null;
            vehicleCode: string | null;
            vehicleLicensePlate: string | null;
            vehicleTypeCode: string | null;
            /** Format: uuid */
            carrierId: string | null;
            carrierName: string | null;
            /** Format: uuid */
            acceptedCarrierId: string | null;
            acceptedCarrierName: string | null;
            awaitsCarrierVehicle: boolean;
            /** Format: uuid */
            driverId: string | null;
            driverCode: string | null;
            driverName: string | null;
            driverPhone: string | null;
            driverLicenseNumber: string | null;
            /** Format: date */
            driverLicenseExpiresOn: string | null;
            /** @enum {string|null} */
            driverLicenseStatus: "UNRECORDED" | "VALID" | "EXPIRING_SOON" | "EXPIRED" | null;
            /** Format: uuid */
            routeId: string | null;
            routeCode: string | null;
            routeName: string | null;
            /** Format: date-time */
            plannedDepartureAt: string | null;
            /** Format: date-time */
            readyAt: string | null;
            /** Format: date-time */
            actualDepartureAt: string | null;
            /** Format: date-time */
            actualCompletionAt: string | null;
            /** Format: date-time */
            cancelledAt: string | null;
            cancelReason: string | null;
            allowedTransitions: ("DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED")[];
            capacity: components["schemas"]["TripCapacityView"];
            /** Format: int32 */
            stopCount: number;
            /** Format: int64 */
            orderCount: number;
            /** Format: int64 */
            version: number;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
        };
        TripWarehouseView: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** @enum {string} */
            dispatchConfirmationMode: "MANUAL" | "EXTERNAL_REQUIRED" | "HYBRID";
            /** @enum {string|null} */
            dispatchSource: "OPERATOR" | "INTEGRATION" | "OPERATOR_OVERRIDE" | "DRIVER" | null;
            /** Format: date-time */
            actualDepartureAt: string | null;
            /** @enum {string} */
            verificationStatus: "UNVERIFIED" | "MATCHED" | "MISMATCH" | "OVERRIDDEN";
            documents: components["schemas"]["TripWarehouseViewDocument"][];
            milestones: components["schemas"]["TripWarehouseViewMilestone"][];
        };
        TripWarehouseViewDocument: {
            /** Format: uuid */
            id: string;
            sourceSystem: string;
            dispatchReference: string;
            /** Format: int32 */
            revision: number;
            current: boolean;
            /** @enum {string} */
            outcome: "APPLIED" | "RECONCILED" | "UNAPPLIED" | "RECORDED_UNMATCHED";
            /** @enum {string} */
            verificationStatus: "UNVERIFIED" | "MATCHED" | "MISMATCH" | "OVERRIDDEN";
            loadReference: string | null;
            warehouseCode: string | null;
            /** Format: date-time */
            actualDispatchAt: string;
            carrierCode: string | null;
            carrierName: string | null;
            vehicleLicensePlate: string | null;
            vehicleTrailerPlate: string | null;
            driverName: string | null;
            driverDocumentNumber: string | null;
            sealNumber: string | null;
            transportDocumentNumber: string | null;
            /** Format: int32 */
            totalHandlingUnits: number | null;
            totalWeightKg: number | null;
            totalVolumeM3: number | null;
            /** Format: date-time */
            receivedAt: string;
            discrepancies: components["schemas"]["DispatchConfirmationResultDiscrepancy"][];
            orders: components["schemas"]["TripWarehouseViewOrder"][];
        };
        TripWarehouseViewMilestone: {
            /** @enum {string} */
            type: "LOADING_STARTED" | "LOAD_READY" | "LOAD_CANCELLED";
            eventId: string;
            loadReference: string | null;
            warehouseCode: string | null;
            /** Format: date-time */
            occurredAt: string;
            /** Format: date-time */
            receivedAt: string;
        };
        TripWarehouseViewOrder: {
            /** Format: uuid */
            orderId: string | null;
            externalSource: string;
            externalReference: string;
            warehouseOrderNumber: string | null;
            status: string | null;
            /** Format: int32 */
            handlingUnits: number | null;
            weightKg: number | null;
            volumeM3: number | null;
            /** @enum {string} */
            matchResult: "MATCHED" | "VARIANCE" | "UNCOMPARABLE" | "EXTRA" | "UNKNOWN";
            /** Format: int32 */
            stacks: number | null;
            effectiveVolumeM3: number | null;
            loadingMeters: number | null;
            geometryReason: string | null;
        };
        UnaccruedTripsView: {
            /** Format: date */
            from: string;
            /** Format: date */
            to: string;
            /** @enum {string} */
            trigger: "DISPATCHED" | "DELIVERED";
            rows: components["schemas"]["UnaccruedTripsViewRow"][];
            truncated: boolean;
        };
        UnaccruedTripsViewRow: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string;
            /** Format: uuid */
            carrierId: string | null;
            carrierName: string | null;
            /** Format: date-time */
            executedAt: string;
            /** @enum {string} */
            reason: "NO_CARRIER" | "NO_TRIP_COST" | "NOT_CALCULABLE" | "PENDING_SWEEP";
        };
        UnavailabilityRequest: {
            /** @enum {string} */
            reason: "MAINTENANCE" | "REPAIR" | "INSPECTION" | "ABSENCE" | "HOLIDAY" | "TRAINING" | "MEDICAL" | "OTHER";
            /** Format: date-time */
            startsAt: string;
            /** Format: date-time */
            endsAt: string;
            notes?: string;
        };
        UnavailabilityView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            vehicleId: string | null;
            /** Format: uuid */
            driverId: string | null;
            /** @enum {string} */
            reason: "MAINTENANCE" | "REPAIR" | "INSPECTION" | "ABSENCE" | "HOLIDAY" | "TRAINING" | "MEDICAL" | "OTHER";
            /** Format: date-time */
            startsAt: string;
            /** Format: date-time */
            endsAt: string;
            notes: string | null;
        };
        UserInviteRequest: {
            /** Format: email */
            email: string;
            fullName: string;
            roleCodes: string[];
            /** Format: uuid */
            carrierId?: string;
            /** Format: uuid */
            driverId?: string;
        };
        UserProfileRequest: {
            fullName: string;
        };
        UserRolesRequest: {
            roleCodes: string[];
            /** Format: uuid */
            driverId?: string;
        };
        UserView: {
            /** Format: uuid */
            id: string;
            email: string;
            fullName: string;
        };
        VehicleFilter: {
            code?: string;
            licensePlate?: string;
            /** Format: uuid */
            carrierId?: string;
            /** Format: uuid */
            vehicleTypeId?: string;
            /** @enum {string} */
            availabilityStatus?: "AVAILABLE" | "IN_MAINTENANCE" | "OUT_OF_SERVICE";
            active?: boolean;
        };
        VehicleImportPreview: {
            code: string | null;
            /** @enum {string} */
            outcome: "CREATE" | "SKIPPED_DUPLICATE" | "REJECTED";
            /** Format: int32 */
            rowNumber: number;
            licensePlate: string | null;
            carrierCode: string | null;
            vehicleTypeCode: string | null;
            maxWeightOverrideKg: number | null;
            maxVolumeOverrideM3: number | null;
            /** Format: int32 */
            maxPalletsOverride: number | null;
            /** @enum {string} */
            availabilityStatus: "AVAILABLE" | "IN_MAINTENANCE" | "OUT_OF_SERVICE";
            externalReference: string | null;
        };
        VehicleRequest: {
            code: string;
            licensePlate: string;
            /** Format: uuid */
            carrierId?: string;
            /** Format: uuid */
            vehicleTypeId: string;
            maxWeightOverrideKg?: number;
            maxVolumeOverrideM3?: number;
            /** Format: int32 */
            maxPalletsOverride?: number;
            /** @enum {string} */
            availabilityStatus: "AVAILABLE" | "IN_MAINTENANCE" | "OUT_OF_SERVICE";
            externalReference?: string;
        };
        VehicleTypeFilter: {
            code?: string;
            name?: string;
            /** @enum {string} */
            bodyType?: "DRY_VAN" | "REFRIGERATED" | "FLATBED" | "TANKER" | "CONTAINER" | "CURTAIN_SIDER" | "OTHER";
            active?: boolean;
        };
        VehicleTypeImportPreview: {
            code: string | null;
            /** @enum {string} */
            outcome: "CREATE" | "SKIPPED_DUPLICATE" | "REJECTED";
            /** Format: int32 */
            rowNumber: number;
            name: string | null;
            maxWeightKg: number | null;
            maxVolumeM3: number | null;
            /** Format: int32 */
            maxPallets: number;
            lengthM: number | null;
            widthM: number | null;
            heightM: number | null;
            /** @enum {string|null} */
            bodyType: "DRY_VAN" | "REFRIGERATED" | "FLATBED" | "TANKER" | "CONTAINER" | "CURTAIN_SIDER" | "OTHER" | null;
            temperatureControlled: boolean;
            minTemperatureCelsius: number | null;
            maxTemperatureCelsius: number | null;
            /** Format: int32 */
            axles: number | null;
        };
        VehicleTypeRequest: {
            code: string;
            name: string;
            maxWeightKg: number;
            maxVolumeM3: number;
            /** Format: int32 */
            maxPallets: number;
            lengthM?: number;
            widthM?: number;
            heightM?: number;
            /** @enum {string} */
            bodyType?: "DRY_VAN" | "REFRIGERATED" | "FLATBED" | "TANKER" | "CONTAINER" | "CURTAIN_SIDER" | "OTHER";
            temperatureControlled?: boolean;
            minTemperatureCelsius?: number;
            maxTemperatureCelsius?: number;
            /** Format: int32 */
            axles?: number;
            loadFloorFillFactor?: number;
            /** @enum {string} */
            fuelType?: "DIESEL" | "GASOLINE" | "LPG" | "CNG" | "ELECTRIC" | "HYBRID" | "OTHER";
            emissionFactorKgCo2ePerKm?: number;
        };
        VehicleTypeView: {
            /** Format: uuid */
            id: string;
            code: string;
            name: string;
            maxWeightKg: number;
            maxVolumeM3: number;
            /** Format: int32 */
            maxPallets: number;
            lengthM: number | null;
            widthM: number | null;
            heightM: number | null;
            /** @enum {string|null} */
            bodyType: "DRY_VAN" | "REFRIGERATED" | "FLATBED" | "TANKER" | "CONTAINER" | "CURTAIN_SIDER" | "OTHER" | null;
            temperatureControlled: boolean;
            minTemperatureCelsius: number | null;
            maxTemperatureCelsius: number | null;
            /** Format: int32 */
            axles: number | null;
            active: boolean;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
            loadFloorFillFactor: number | null;
            /** @enum {string|null} */
            fuelType: "DIESEL" | "GASOLINE" | "LPG" | "CNG" | "ELECTRIC" | "HYBRID" | "OTHER" | null;
            emissionFactorKgCo2ePerKm: number | null;
        };
        VehicleView: {
            /** Format: uuid */
            id: string;
            code: string;
            licensePlate: string;
            /** Format: uuid */
            carrierId: string | null;
            carrierCode: string | null;
            carrierBusinessName: string | null;
            /** Format: uuid */
            vehicleTypeId: string;
            vehicleTypeCode: string | null;
            vehicleTypeName: string | null;
            maxWeightOverrideKg: number | null;
            maxVolumeOverrideM3: number | null;
            /** Format: int32 */
            maxPalletsOverride: number | null;
            effectiveMaxWeightKg: number;
            effectiveMaxVolumeM3: number;
            /** Format: int32 */
            effectiveMaxPallets: number;
            /** @enum {string} */
            availabilityStatus: "AVAILABLE" | "IN_MAINTENANCE" | "OUT_OF_SERVICE";
            externalReference: string | null;
            active: boolean;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
        };
        WarehouseMilestoneBatchResultV1: {
            /** Format: int32 */
            received?: number;
            /** Format: int32 */
            recorded?: number;
            /** Format: int32 */
            refused?: number;
            results?: components["schemas"]["WarehouseMilestoneBatchResultV1Item"][];
        };
        WarehouseMilestoneBatchResultV1Item: {
            /** Format: int32 */
            index?: number;
            eventId?: string;
            result?: string;
            message?: string;
        };
        WarehouseMilestoneBatchV1: {
            sourceSystem: string;
            milestones: components["schemas"]["WarehouseMilestoneBatchV1Milestone"][];
        };
        WarehouseMilestoneBatchV1Milestone: {
            eventId?: string;
            type?: string;
            transportReference?: string;
            loadReference?: string;
            warehouseCode?: string;
            /** Format: date-time */
            occurredAt?: string;
        };
        WarehouseOrderEventBatchResultV1: {
            /** Format: int32 */
            received?: number;
            /** Format: int32 */
            recorded?: number;
            /** Format: int32 */
            refused?: number;
            results?: components["schemas"]["WarehouseOrderEventBatchResultV1Item"][];
        };
        WarehouseOrderEventBatchResultV1Item: {
            /** Format: int32 */
            index?: number;
            eventId?: string;
            result?: string;
            orderNumber?: string;
            message?: string;
        };
        WarehouseOrderEventBatchV1: {
            sourceSystem: string;
            events: components["schemas"]["WarehouseOrderEventBatchV1Event"][];
        };
        WarehouseOrderEventBatchV1Event: {
            eventId?: string;
            type?: string;
            externalSource?: string;
            externalReference?: string;
            warehouseOrderNumber?: string;
            warehouseCode?: string;
            /** Format: date-time */
            occurredAt?: string;
            reason?: string;
            lines?: components["schemas"]["WarehouseOrderEventBatchV1Line"][];
        };
        WarehouseOrderEventBatchV1Line: {
            /** Format: int32 */
            lineNumber?: number;
            materialCode?: string;
            uom?: string;
            requested?: number;
            shipped?: number;
            cancelled?: number;
        };
        WebhookDeliveryDetailView: {
            delivery: components["schemas"]["WebhookDeliveryView"];
            payload: string;
            attempts: components["schemas"]["WebhookDeliveryDetailViewAttempt"][];
        };
        WebhookDeliveryDetailViewAttempt: {
            /** Format: uuid */
            id: string;
            /** Format: int32 */
            attemptNumber: number;
            /** Format: date-time */
            attemptedAt: string;
            /** Format: int32 */
            durationMs: number;
            /** Format: int32 */
            statusCode: number | null;
            /** @enum {string} */
            outcome: "DELIVERED" | "RETRYABLE_FAILURE" | "PERMANENT_FAILURE";
            error: string | null;
        };
        WebhookDeliveryView: {
            /** Format: uuid */
            id: string;
            /** Format: uuid */
            subscriptionId: string;
            subscriptionName: string;
            /** Format: uuid */
            eventId: string;
            eventType: string;
            /** Format: date-time */
            occurredAt: string;
            /** @enum {string} */
            status: "PENDING" | "PROCESSED" | "FAILED";
            /** Format: int32 */
            attemptCount: number;
            /** Format: date-time */
            nextAttemptAt: string;
            /** Format: date-time */
            lastAttemptAt: string | null;
            /** Format: date-time */
            completedAt: string | null;
            /** Format: int32 */
            lastStatusCode: number | null;
            lastError: string | null;
            /** Format: date-time */
            createdAt: string;
        };
        WebhookSubscriptionRequest: {
            name: string;
            description?: string;
            targetUrl: string;
            eventTypes: string[];
        };
        WebhookSubscriptionSecretView: {
            subscription: components["schemas"]["WebhookSubscriptionView"];
            secret: string;
            signatureHeader: string;
            signedPayloadFormat: string;
            notice: string;
        };
        WebhookSubscriptionView: {
            /** Format: uuid */
            id: string;
            name: string;
            description: string | null;
            targetUrl: string;
            eventTypes: string[];
            active: boolean;
            suspendedReason: string | null;
            secretHint: string;
            /** Format: date-time */
            secretRotatedAt: string | null;
            /** Format: int32 */
            consecutiveFailures: number;
            /** Format: date-time */
            lastSuccessAt: string | null;
            /** Format: date-time */
            lastFailureAt: string | null;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
        };
        WorkAssignmentRequest: {
            /** Format: date */
            operationalDate: string;
            /** Format: uuid */
            vehicleId: string;
            /** Format: uuid */
            driverId?: string;
            notes?: string;
            tripIds?: string[];
        };
        WorkAssignmentView: {
            /** Format: uuid */
            id: string;
            /** Format: date */
            operationalDate: string;
            /** Format: uuid */
            vehicleId: string;
            vehicleCode: string | null;
            /** Format: uuid */
            driverId: string | null;
            driverName: string | null;
            /** @enum {string} */
            status: "PLANNED" | "CONFIRMED" | "CANCELLED";
            notes: string | null;
            /** Format: int64 */
            version: number;
            feasible: boolean;
            trips: components["schemas"]["WorkAssignmentViewTripView"][];
            conflicts: components["schemas"]["WorkAssignmentViewConflictView"][];
        };
        WorkAssignmentViewConflictView: {
            /** Format: int32 */
            sequence: number;
            /** Format: uuid */
            tripId: string | null;
            /** @enum {string} */
            reason: "DRIVER_UNAVAILABLE" | "VEHICLE_UNAVAILABLE" | "MAINTENANCE_BLOCK" | "SHIFT_CONFLICT" | "TRIP_OVERLAP" | "INSUFFICIENT_REPOSITION_TIME" | "ROUTING_UNKNOWN" | "LICENSE_INVALID" | "CARRIER_MISMATCH" | "COMPLIANCE_DOCUMENT_EXPIRED" | "COMPLIANCE_DOCUMENT_UNRECORDED";
            detail: string;
            blocking: boolean;
        };
        WorkAssignmentViewTripView: {
            /** Format: uuid */
            tripId: string;
            shipmentNumber: string | null;
            /** Format: int32 */
            sequence: number;
            /** Format: date-time */
            plannedStart: string | null;
            /** Format: date-time */
            plannedEnd: string | null;
            /** Format: int32 */
            repositionMinutes: number | null;
        };
        ZoneFilter: {
            code?: string;
            name?: string;
            active?: boolean;
        };
        ZoneRequest: {
            code: string;
            name: string;
            description?: string;
        };
        ZoneView: {
            /** Format: uuid */
            id: string;
            code: string;
            name: string;
            description: string | null;
            active: boolean;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
        };
    };
    responses: never;
    parameters: never;
    requestBodies: never;
    headers: never;
    pathItems: never;
}
export type $defs = Record<string, never>;
export interface operations {
    create_25: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of; its organization receives the new company */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CompanyCreateRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CompanyProfileView"];
                };
            };
        };
    };
    current: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CompanyProfileView"];
                };
            };
        };
    };
    update_23: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CompanyProfileRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CompanyProfileView"];
                };
            };
        };
    };
    current_3: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CashOnDeliverySettingsServiceCashOnDeliverySettingsView"];
                };
            };
        };
    };
    update_26: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CashOnDeliverySettingsServiceCashOnDeliverySettingsView"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CashOnDeliverySettingsServiceCashOnDeliverySettingsView"];
                };
            };
        };
    };
    current_2: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DriverAppSettingsServiceDriverAppSettingsView"];
                };
            };
        };
    };
    update_25: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["DriverAppSettingsServiceDriverAppSettingsRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DriverAppSettingsServiceDriverAppSettingsView"];
                };
            };
        };
    };
    loadGeometry: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CompanyLoadGeometryView"];
                };
            };
        };
    };
    current_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderRedeliverySettingsServiceOrderRedeliverySettingsView"];
                };
            };
        };
    };
    update_24: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["OrderRedeliverySettingsServiceOrderRedeliverySettingsView"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderRedeliverySettingsServiceOrderRedeliverySettingsView"];
                };
            };
        };
    };
    list_28: {
        parameters: {
            query: {
                filter: components["schemas"]["AdministeredUserFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseAdministeredUserView"];
                };
            };
        };
    };
    invite: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UserInviteRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AdministeredUserView"];
                };
            };
        };
    };
    roles: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["RoleView"][];
                };
            };
        };
    };
    get_21: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                membershipId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AdministeredUserView"];
                };
            };
        };
    };
    updateProfile: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                membershipId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UserProfileRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AdministeredUserView"];
                };
            };
        };
    };
    resendInvitation: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                membershipId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Accepted */
            202: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
        };
    };
    restore: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                membershipId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AdministeredUserView"];
                };
            };
        };
    };
    revoke_2: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                membershipId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AdministeredUserView"];
                };
            };
        };
    };
    changeRoles: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                membershipId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UserRolesRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AdministeredUserView"];
                };
            };
        };
    };
    forLocation: {
        parameters: {
            query: {
                locationId: string;
                from: string;
                to: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AppointmentView"][];
                };
            };
        };
    };
    book: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AppointmentRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AppointmentView"];
                };
            };
        };
    };
    forTrip: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AppointmentView"][];
                };
            };
        };
    };
    list_27: {
        parameters: {
            query: {
                locationId: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationResourceView"][];
                };
            };
        };
    };
    create_24: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["LocationResourceRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationResourceView"];
                };
            };
        };
    };
    update_22: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["LocationResourceRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationResourceView"];
                };
            };
        };
    };
    activate_11: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationResourceView"];
                };
            };
        };
    };
    block: {
        parameters: {
            query: {
                startsAt: string;
                endsAt: string;
                reason: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description No Content */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
        };
    };
    blocks: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ResourceBlockView"][];
                };
            };
        };
    };
    liftBlock: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
                blockId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description No Content */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
        };
    };
    replaceCalendar: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ResourceCalendarRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationResourceView"];
                };
            };
        };
    };
    deactivate_13: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationResourceView"];
                };
            };
        };
    };
    get_32: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AppointmentView"];
                };
            };
        };
    };
    arrive_1: {
        parameters: {
            query?: {
                at?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AppointmentView"];
                };
            };
        };
    };
    cancel_6: {
        parameters: {
            query?: {
                reason?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AppointmentView"];
                };
            };
        };
    };
    complete_2: {
        parameters: {
            query?: {
                at?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AppointmentView"];
                };
            };
        };
    };
    confirm_4: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AppointmentView"];
                };
            };
        };
    };
    markNoShow: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AppointmentView"];
                };
            };
        };
    };
    reschedule_1: {
        parameters: {
            query: {
                windowStart: string;
                windowEnd?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AppointmentView"];
                };
            };
        };
    };
    list_43: {
        parameters: {
            query: {
                filter: components["schemas"]["AuditFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseAuditEventView"];
                };
            };
        };
    };
    request: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PasswordResetControllerPasswordResetRequest"];
            };
        };
        responses: {
            /** @description Accepted */
            202: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
        };
    };
    report_6: {
        parameters: {
            query: {
                filter: components["schemas"]["KpiFilter"];
                carrierId?: string;
                driverId?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CodViewsReportView"];
                };
            };
        };
    };
    export_6: {
        parameters: {
            query: {
                filter: components["schemas"]["KpiFilter"];
                carrierId?: string;
                driverId?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    confirm_3: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                handoverId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["CodCollectionServiceHandoverDecision"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CodViewsTripDetailView"];
                };
            };
        };
    };
    reject_5: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                handoverId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CodCollectionServiceHandoverDecision"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CodViewsTripDetailView"];
                };
            };
        };
    };
    trip_3: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CodViewsTripDetailView"];
                };
            };
        };
    };
    adjustTask: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                taskId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CodCollectionServiceAdjustmentCommand"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CodViewsTripDetailView"];
                };
            };
        };
    };
    collectTask_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                taskId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CashOnDeliveryControllerOfficeCollectionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CodViewsTripDetailView"];
                };
            };
        };
    };
    voucher: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                collectionId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    recordHandover: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CodCollectionServiceHandoverCommand"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CodViewsTripDetailView"];
                };
            };
        };
    };
    adjust: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                orderId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CodCollectionServiceAdjustmentCommand"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CodViewsTripDetailView"];
                };
            };
        };
    };
    collect_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                stopId: string;
                orderId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CashOnDeliveryControllerOfficeCollectionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CodViewsTripDetailView"];
                };
            };
        };
    };
    list_26: {
        parameters: {
            query?: {
                status?: string;
                q?: string;
                tripId?: string;
                from?: string;
                to?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CollectionTaskViewsTaskListView"];
                };
            };
        };
    };
    create_23: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CollectionTaskServiceTaskRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CollectionTaskViewsTaskView"];
                };
            };
        };
    };
    get_20: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                taskId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CollectionTaskViewsTaskView"];
                };
            };
        };
    };
    update_21: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                taskId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CollectionTaskServiceTaskRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CollectionTaskViewsTaskView"];
                };
            };
        };
    };
    assign: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                taskId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CollectionTaskServiceAssignRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CollectionTaskViewsTaskView"];
                };
            };
        };
    };
    unassign: {
        parameters: {
            query?: {
                version?: number;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                taskId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CollectionTaskViewsTaskView"];
                };
            };
        };
    };
    cancel_5: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                taskId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CollectionTaskServiceCancelRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CollectionTaskViewsTaskView"];
                };
            };
        };
    };
    candidates: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                taskId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CollectionTaskViewsTripCandidateView"][];
                };
            };
        };
    };
    current_4: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CompanyAccessView"];
                };
            };
        };
    };
    list_25: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OwnFleetCostProfileView"][];
                };
            };
        };
    };
    create_22: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["OwnFleetCostProfileRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OwnFleetCostProfileView"];
                };
            };
        };
    };
    get_19: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OwnFleetCostProfileView"];
                };
            };
        };
    };
    update_20: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["OwnFleetCostProfileRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OwnFleetCostProfileView"];
                };
            };
        };
    };
    setActive: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["OwnFleetCostingControllerActiveRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OwnFleetCostProfileView"];
                };
            };
        };
    };
    quote: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OwnFleetQuoteView"];
                };
            };
        };
    };
    list_42: {
        parameters: {
            query: {
                filter: components["schemas"]["CustomerNotificationViewsNotificationFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseCustomerNotificationViewsNotificationView"];
                };
            };
        };
    };
    contact: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                orderId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CustomerNotificationViewsContactView"];
                };
            };
        };
    };
    saveContact: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                orderId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CustomerNotificationViewsContactRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CustomerNotificationViewsContactView"];
                };
            };
        };
    };
    savePolicy: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                eventType: "TRIP_DISPATCHED" | "ETA_UPDATED" | "DRIVER_NEARBY" | "DRIVER_ARRIVED" | "DELIVERED" | "PARTIALLY_DELIVERED" | "DELIVERY_FAILED";
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CustomerNotificationViewsPolicyRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CustomerNotificationViewsPolicyView"];
                };
            };
        };
    };
    settings_2: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CustomerNotificationViewsSettingsView"];
                };
            };
        };
    };
    summary_8: {
        parameters: {
            query?: {
                days?: number;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CustomerNotificationViewsSummaryView"];
                };
            };
        };
    };
    retry_2: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CustomerNotificationViewsNotificationView"];
                };
            };
        };
    };
    summary_7: {
        parameters: {
            query?: {
                from?: string;
                to?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DeliverySurveySummaryView"];
                };
            };
        };
    };
    list_41: {
        parameters: {
            query: {
                dateFrom?: string;
                dateTo?: string;
                carrierId?: string;
                status?: "PENDING" | "DELIVERED" | "REJECTED" | "NOT_DELIVERED";
                returned?: boolean;
                q?: string;
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseDocumentDeliveryRowView"];
                };
            };
        };
    };
    summary_6: {
        parameters: {
            query?: {
                dateFrom?: string;
                dateTo?: string;
                carrierId?: string;
                q?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DocumentDeliverySummaryView"];
                };
            };
        };
    };
    detail_2: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DocumentDeliveryDetailView"];
                };
            };
        };
    };
    evidence_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
                evidenceId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    confirmReturn: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["DocumentReturnRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DocumentDeliveryDetailView"];
                };
            };
        };
    };
    list_24: {
        parameters: {
            query: {
                filter: components["schemas"]["CarrierFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseCarrierView"];
                };
            };
        };
    };
    create_21: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CarrierRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CarrierView"];
                };
            };
        };
    };
    apply_7: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    file: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ImportReportCarrierImportPreview"];
                };
            };
        };
    };
    preview_6: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    file: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ImportReportCarrierImportPreview"];
                };
            };
        };
    };
    template_4: {
        parameters: {
            query?: {
                format?: "XLSX" | "CSV";
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    get_18: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CarrierView"];
                };
            };
        };
    };
    update_19: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CarrierRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CarrierView"];
                };
            };
        };
    };
    activate_10: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CarrierView"];
                };
            };
        };
    };
    deactivate_12: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CarrierView"];
                };
            };
        };
    };
    policy: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FleetComplianceViewsPolicy"];
                };
            };
        };
    };
    updatePolicy: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FleetComplianceViewsPolicyRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FleetComplianceViewsPolicy"];
                };
            };
        };
    };
    list_23: {
        parameters: {
            query: {
                filter: components["schemas"]["FleetDocumentFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseFleetDocumentView"];
                };
            };
        };
    };
    create_20: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FleetDocumentRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FleetDocumentView"];
                };
            };
        };
    };
    missing: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FleetComplianceViewsMissingDocument"][];
                };
            };
        };
    };
    subject: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                subjectType: "VEHICLE" | "DRIVER";
                subjectId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FleetComplianceViewsSubjectCompliance"];
                };
            };
        };
    };
    summary_5: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FleetComplianceViewsSummary"];
                };
            };
        };
    };
    get_17: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FleetDocumentView"];
                };
            };
        };
    };
    update_18: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FleetDocumentRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FleetDocumentView"];
                };
            };
        };
    };
    activate_9: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FleetDocumentView"];
                };
            };
        };
    };
    deactivate_11: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FleetDocumentView"];
                };
            };
        };
    };
    list_22: {
        parameters: {
            query: {
                filter: components["schemas"]["DriverFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseDriverView"];
                };
            };
        };
    };
    create_19: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["DriverRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DriverView"];
                };
            };
        };
    };
    shifts: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                driverId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DriverShiftView"][];
                };
            };
        };
    };
    setShift: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                driverId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["DriverShiftRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DriverShiftView"];
                };
            };
        };
    };
    clearShift: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                driverId: string;
                shiftId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description No Content */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
        };
    };
    driverBlocks: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                driverId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["UnavailabilityView"][];
                };
            };
        };
    };
    blockDriver: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                driverId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UnavailabilityRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["UnavailabilityView"];
                };
            };
        };
    };
    releaseDriver: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                driverId: string;
                blockId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description No Content */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
        };
    };
    get_16: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DriverView"];
                };
            };
        };
    };
    update_17: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["DriverRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DriverView"];
                };
            };
        };
    };
    activate_8: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DriverView"];
                };
            };
        };
    };
    deactivate_10: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DriverView"];
                };
            };
        };
    };
    list_21: {
        parameters: {
            query: {
                filter: components["schemas"]["VehicleTypeFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseVehicleTypeView"];
                };
            };
        };
    };
    create_18: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["VehicleTypeRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["VehicleTypeView"];
                };
            };
        };
    };
    apply_6: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    file: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ImportReportVehicleTypeImportPreview"];
                };
            };
        };
    };
    preview_5: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    file: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ImportReportVehicleTypeImportPreview"];
                };
            };
        };
    };
    template_3: {
        parameters: {
            query?: {
                format?: "XLSX" | "CSV";
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    get_15: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["VehicleTypeView"];
                };
            };
        };
    };
    update_16: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["VehicleTypeRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["VehicleTypeView"];
                };
            };
        };
    };
    activate_7: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["VehicleTypeView"];
                };
            };
        };
    };
    deactivate_9: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["VehicleTypeView"];
                };
            };
        };
    };
    list_20: {
        parameters: {
            query: {
                filter: components["schemas"]["VehicleFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseVehicleView"];
                };
            };
        };
    };
    create_17: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["VehicleRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["VehicleView"];
                };
            };
        };
    };
    apply_5: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    file: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ImportReportVehicleImportPreview"];
                };
            };
        };
    };
    preview_4: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    file: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ImportReportVehicleImportPreview"];
                };
            };
        };
    };
    template_2: {
        parameters: {
            query?: {
                format?: "XLSX" | "CSV";
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    get_14: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["VehicleView"];
                };
            };
        };
    };
    update_15: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["VehicleRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["VehicleView"];
                };
            };
        };
    };
    activate_6: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["VehicleView"];
                };
            };
        };
    };
    deactivate_8: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["VehicleView"];
                };
            };
        };
    };
    vehicleBlocks: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                vehicleId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["UnavailabilityView"][];
                };
            };
        };
    };
    blockVehicle: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                vehicleId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UnavailabilityRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["UnavailabilityView"];
                };
            };
        };
    };
    releaseVehicle: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                vehicleId: string;
                blockId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description No Content */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
        };
    };
    listForDay: {
        parameters: {
            query: {
                date: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["WorkAssignmentView"][];
                };
            };
        };
    };
    create_16: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["WorkAssignmentRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["WorkAssignmentView"];
                };
            };
        };
    };
    get_13: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["WorkAssignmentView"];
                };
            };
        };
    };
    update_14: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["WorkAssignmentRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["WorkAssignmentView"];
                };
            };
        };
    };
    cancel_4: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["WorkAssignmentView"];
                };
            };
        };
    };
    confirm_2: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["WorkAssignmentView"];
                };
            };
        };
    };
    list_19: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["GpsConnectionView"][];
                };
            };
        };
    };
    create_15: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["GpsConnectionRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["GpsConnectionSecretView"];
                };
            };
        };
    };
    get_12: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["GpsConnectionView"];
                };
            };
        };
    };
    update_13: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["GpsConnectionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["GpsConnectionView"];
                };
            };
        };
    };
    delete: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description No Content */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
        };
    };
    devices: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["GpsDevicesView"];
                };
            };
        };
    };
    replaceDevices: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["GpsDeviceMappingRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["GpsDevicesView"];
                };
            };
        };
    };
    rotateSecret_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["GpsConnectionSecretView"];
                };
            };
        };
    };
    test_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["GpsDevicesView"];
                };
            };
        };
    };
    list_40: {
        parameters: {
            query?: {
                status?: "OPEN" | "CLOSED" | "ALL";
                kind?: "EXCEPTION" | "CLAIM";
                carrierId?: string;
                type?: string;
                from?: string;
                to?: string;
                limit?: number;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["IncidentCentreServiceIncidentCentreView"];
                };
            };
        };
    };
    list_18: {
        parameters: {
            query: {
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseIntegrationClientView"];
                };
            };
        };
    };
    create_14: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["IntegrationClientRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["IntegrationClientSecretView"];
                };
            };
        };
    };
    requests: {
        parameters: {
            query: {
                clientId?: string;
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseIntegrationRequestView"];
                };
            };
        };
    };
    scopes: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["IntegrationScopeView"][];
                };
            };
        };
    };
    get_11: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["IntegrationClientView"];
                };
            };
        };
    };
    update_12: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["IntegrationClientRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["IntegrationClientView"];
                };
            };
        };
    };
    revoke_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["IntegrationClientView"];
                };
            };
        };
    };
    rotate: {
        parameters: {
            query?: {
                graceHours?: number;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["IntegrationClientSecretView"];
                };
            };
        };
    };
    geocodePreview_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["GeocodePreviewRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AiGeocodePreviewView"];
                };
            };
        };
    };
    locationGeocodePreview: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AiGeocodePreviewView"];
                };
            };
        };
    };
    normalize: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["GeocodePreviewRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AddressNormalizationView"];
                };
            };
        };
    };
    ask: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AskRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AskView"];
                };
            };
        };
    };
    briefing: {
        parameters: {
            query?: {
                date?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["BriefingView"];
                };
            };
        };
    };
    backtest: {
        parameters: {
            query: {
                from: string;
                to: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DelayRiskViewsBacktestView"];
                };
            };
        };
    };
    fit: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DelayRiskViewsFitView"];
                };
            };
        };
    };
    trips_3: {
        parameters: {
            query?: {
                date?: string;
                /** @description Only this trip (the trip workspace). Omitted: every trip of the day */
                tripId?: string;
                /** @description false leaves each trip's stops list empty - the trip-level figures are unchanged. For screens that draw one badge per trip; default true */
                stops?: boolean;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DelayRiskViewsTripsView"];
                };
            };
        };
    };
    extract: {
        parameters: {
            query: {
                documentType: string;
                tripId?: string;
                orderId?: string;
                documentDeliveryId?: string;
                carrierId?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    file: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DocumentExtractionView"];
                };
            };
        };
    };
    hub: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AiHubView"];
                };
            };
        };
    };
    insights: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AiInsightsServiceInsightsView"];
                };
            };
        };
    };
    scan: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ProactiveAiAlertServiceScanResult"];
                };
            };
        };
    };
    settings_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AiHubSettings"];
                };
            };
        };
    };
    updateSettings_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AiHubSettingsRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AiHubSettings"];
                };
            };
        };
    };
    analyze: {
        parameters: {
            query: {
                target: "LOCATIONS" | "CUSTOMERS" | "VEHICLES" | "DRIVERS" | "ORDERS";
                preset?: "AUTO" | "DRIVIN";
                useAi?: boolean;
                mapping?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    file: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["SmartImportAnalysis"];
                };
            };
        };
    };
    commit: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SmartImportCommitRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["SmartImportCommitReport"];
                };
            };
        };
    };
    validate: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SmartImportCommitRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PreviewRow"][];
                };
            };
        };
    };
    intake: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["OrderIntakeRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderIntakeView"];
                };
            };
        };
    };
    intakeFile: {
        parameters: {
            query?: {
                source?: "EMAIL" | "WHATSAPP" | "SPREADSHEET" | "TEXT";
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    file: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderIntakeView"];
                };
            };
        };
    };
    settings: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AiSettingsView"];
                };
            };
        };
    };
    updateSettings: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AiSettingsRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AiSettingsView"];
                };
            };
        };
    };
    explainDiscrepancy: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DiscrepancyExplanationView"];
                };
            };
        };
    };
    value: {
        parameters: {
            query?: {
                from?: string;
                to?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AiValueViewsValueReportView"];
                };
            };
        };
    };
    list_17: {
        parameters: {
            query: {
                filter: components["schemas"]["FrequencyFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseFrequencyView"];
                };
            };
        };
    };
    create_13: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FrequencyRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FrequencyView"];
                };
            };
        };
    };
    get_10: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FrequencyView"];
                };
            };
        };
    };
    update_11: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FrequencyRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FrequencyView"];
                };
            };
        };
    };
    activate_5: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FrequencyView"];
                };
            };
        };
    };
    deactivate_7: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FrequencyView"];
                };
            };
        };
    };
    listExceptions: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FrequencyExceptionView"][];
                };
            };
        };
    };
    createException: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FrequencyExceptionRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FrequencyExceptionView"];
                };
            };
        };
    };
    deleteException: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
                exceptionId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description No Content */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
        };
    };
    proposals_1: {
        parameters: {
            query?: {
                status?: "PENDING" | "APPROVED" | "REJECTED";
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationProposalServiceLocationProposalView"][];
                };
            };
        };
    };
    approve_2: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                proposalId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["TripDriverAppControllerReviewRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationProposalServiceLocationProposalView"];
                };
            };
        };
    };
    reject_4: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                proposalId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["TripDriverAppControllerReviewRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationProposalServiceLocationProposalView"];
                };
            };
        };
    };
    list_16: {
        parameters: {
            query: {
                filter: components["schemas"]["LocationFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseLocationView"];
                };
            };
        };
    };
    create_12: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["LocationRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationView"];
                };
            };
        };
    };
    geocodeMissing: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["GeocodeMissingRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["GeocodeMissingReport"];
                };
            };
        };
    };
    geocodePreview: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["GeocodePreviewRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["GeocodePreviewView"];
                };
            };
        };
    };
    apply_4: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    file: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ImportReportLocationImportPreview"];
                };
            };
        };
    };
    preview_3: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    file: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ImportReportLocationImportPreview"];
                };
            };
        };
    };
    template_1: {
        parameters: {
            query?: {
                format?: "XLSX" | "CSV";
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    get_9: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationView"];
                };
            };
        };
    };
    update_10: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["LocationRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationView"];
                };
            };
        };
    };
    activate_4: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationView"];
                };
            };
        };
    };
    deactivate_6: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationView"];
                };
            };
        };
    };
    eligibility: {
        parameters: {
            query: {
                date: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["EligibilityView"];
                };
            };
        };
    };
    listFrequencies: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationFrequencyView"][];
                };
            };
        };
    };
    createFrequency: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["LocationFrequencyRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationFrequencyView"];
                };
            };
        };
    };
    updateFrequency: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
                associationId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["LocationFrequencyDateRangeRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationFrequencyView"];
                };
            };
        };
    };
    deleteFrequency: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
                associationId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description No Content */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
        };
    };
    activateFrequency: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
                associationId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationFrequencyView"];
                };
            };
        };
    };
    deactivateFrequency: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
                associationId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationFrequencyView"];
                };
            };
        };
    };
    geocode: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["GeocodeApplyRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationView"];
                };
            };
        };
    };
    setGeofence: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["GeofenceRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationView"];
                };
            };
        };
    };
    list_39: {
        parameters: {
            query: {
                filter: components["schemas"]["MaterialProfileFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseMaterialProfileView"];
                };
            };
        };
    };
    get_31: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["MaterialProfileView"];
                };
            };
        };
    };
    list_15: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderTypeView"][];
                };
            };
        };
    };
    create_11: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["OrderTypeRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderTypeView"];
                };
            };
        };
    };
    update_9: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["OrderTypeRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderTypeView"];
                };
            };
        };
    };
    list_14: {
        parameters: {
            query: {
                filter: components["schemas"]["RouteFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseRouteView"];
                };
            };
        };
    };
    create_10: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RouteRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["RouteDetailView"];
                };
            };
        };
    };
    optimizeStops: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RouteStopOptimizationRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["RouteStopOptimizationView"];
                };
            };
        };
    };
    get_8: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["RouteDetailView"];
                };
            };
        };
    };
    update_8: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RouteRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["RouteDetailView"];
                };
            };
        };
    };
    activate_3: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["RouteDetailView"];
                };
            };
        };
    };
    deactivate_5: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["RouteDetailView"];
                };
            };
        };
    };
    list_13: {
        parameters: {
            query: {
                filter: components["schemas"]["ZoneFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseZoneView"];
                };
            };
        };
    };
    create_9: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ZoneRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ZoneView"];
                };
            };
        };
    };
    get_7: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ZoneView"];
                };
            };
        };
    };
    update_7: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ZoneRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ZoneView"];
                };
            };
        };
    };
    activate_2: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ZoneView"];
                };
            };
        };
    };
    deactivate_4: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ZoneView"];
                };
            };
        };
    };
    me: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["MeView"];
                };
            };
        };
    };
    overview_1: {
        parameters: {
            query: {
                filter: components["schemas"]["ControlTowerFilter"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ControlTowerView"];
                };
            };
        };
    };
    trips_2: {
        parameters: {
            query: {
                filter: components["schemas"]["ControlTowerFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseControlTowerTripView"];
                };
            };
        };
    };
    fleet: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LiveFleetView"];
                };
            };
        };
    };
    trip_2: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LiveFleetViewTripDetail"];
                };
            };
        };
    };
    list_38: {
        parameters: {
            query: {
                dateFrom?: string;
                dateTo?: string;
                carrierId?: string;
                status?: "DRAFT" | "CONFIRMED" | "READY_FOR_DISPATCH" | "IN_TRANSIT" | "COMPLETED" | "CANCELLED";
                documents?: "PENDING" | "COMPLETE";
                q?: string;
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseShipmentTrackingRowView"];
                };
            };
        };
    };
    summary_4: {
        parameters: {
            query?: {
                dateFrom?: string;
                dateTo?: string;
                carrierId?: string;
                q?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ShipmentTrackingSummaryView"];
                };
            };
        };
    };
    feed: {
        parameters: {
            query?: {
                limit?: number;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["NotificationFeedView"];
                };
            };
        };
    };
    markAllRead: {
        parameters: {
            query?: {
                limit?: number;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["NotificationFeedView"];
                };
            };
        };
    };
    markRead_2: {
        parameters: {
            query?: {
                limit?: number;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                notificationId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["NotificationFeedView"];
                };
            };
        };
    };
    list_12: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderConnectorView"][];
                };
            };
        };
    };
    create_8: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["OrderConnectorRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderConnectorView"];
                };
            };
        };
    };
    sourceOfOrder: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                orderId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderSourceView"][];
                };
            };
        };
    };
    get_6: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderConnectorView"];
                };
            };
        };
    };
    update_6: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["OrderConnectorRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderConnectorView"];
                };
            };
        };
    };
    disable: {
        parameters: {
            query?: {
                version?: number;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderConnectorView"];
                };
            };
        };
    };
    enable: {
        parameters: {
            query?: {
                version?: number;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderConnectorView"];
                };
            };
        };
    };
    events_2: {
        parameters: {
            query: {
                status?: string;
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseOrderConnectorEventView"];
                };
            };
        };
    };
    retry_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
                eventId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderConnectorEventView"];
                };
            };
        };
    };
    sync: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ConnectorPollResult"];
                };
            };
        };
    };
    test: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ConnectionTestView"];
                };
            };
        };
    };
    list_9: {
        parameters: {
            query: {
                filter: components["schemas"]["OrderFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseOrderView"];
                };
            };
        };
    };
    create_7: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["OrderRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderDetailView"];
                };
            };
        };
    };
    apply_3: {
        parameters: {
            query: {
                externalSource: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    file: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderImportReport"];
                };
            };
        };
    };
    preview_2: {
        parameters: {
            query: {
                externalSource: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    file: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderImportReport"];
                };
            };
        };
    };
    template: {
        parameters: {
            query?: {
                format?: "XLSX" | "CSV";
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    redeliveryMode: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderRedeliveryServiceRedeliveryModeView"];
                };
            };
        };
    };
    release_2: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["BulkReleaseRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["BulkReleaseResult"];
                };
            };
        };
    };
    rescheduleAll: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RescheduleRequestsBulkRescheduleRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderBulkRescheduleServiceBulkRescheduleResult"];
                };
            };
        };
    };
    search_2: {
        parameters: {
            query: {
                filter: components["schemas"]["SchedulingFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseSchedulingRowView"];
                };
            };
        };
    };
    summary_3: {
        parameters: {
            query: {
                filter: components["schemas"]["SchedulingFilter"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["SchedulingSummaryView"];
                };
            };
        };
    };
    statusCounts: {
        parameters: {
            query: {
                filter: components["schemas"]["OrderFilter"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderStatusCountsView"];
                };
            };
        };
    };
    get_5: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderDetailView"];
                };
            };
        };
    };
    update_5: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["OrderRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderDetailView"];
                };
            };
        };
    };
    cancel_3: {
        parameters: {
            query?: {
                reason?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderDetailView"];
                };
            };
        };
    };
    markReadyForPlanning: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["ReleaseRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderDetailView"];
                };
            };
        };
    };
    createRedelivery: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RescheduleRequestsRedeliveryRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderDetailView"];
                };
            };
        };
    };
    redeliveryPreview: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderRedeliveryServiceRedeliveryPreview"];
                };
            };
        };
    };
    reopenForPlanning: {
        parameters: {
            query?: {
                reason?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderDetailView"];
                };
            };
        };
    };
    reschedule: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RescheduleRequestsRescheduleRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderDetailView"];
                };
            };
        };
    };
    history: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderRescheduleServiceOrderRescheduleView"][];
                };
            };
        };
    };
    get_30: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["SchedulingRowView"];
                };
            };
        };
    };
    get_4: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                orderId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CashOnDeliveryServiceCashOnDeliveryView"];
                };
            };
        };
    };
    set_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                orderId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CashOnDeliveryServiceCashOnDeliveryRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CashOnDeliveryServiceCashOnDeliveryView"];
                };
            };
        };
    };
    remove: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                orderId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
        };
    };
    list_37: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                orderId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LogisticsDocumentPortDocument"][];
                };
            };
        };
    };
    list_11: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                orderId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderHoldView"][];
                };
            };
        };
    };
    place: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                orderId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PlaceHoldRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderHoldView"];
                };
            };
        };
    };
    release_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                orderId: string;
                holdId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReleaseHoldRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderHoldView"];
                };
            };
        };
    };
    list_10: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                orderId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TrackingLinkView"][];
                };
            };
        };
    };
    issue: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                orderId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["IssuedTrackingLinkView"];
                };
            };
        };
    };
    revoke: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                orderId: string;
                linkId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RevokeTrackingLinkRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TrackingLinkView"];
                };
            };
        };
    };
    compare: {
        parameters: {
            query?: {
                costPerKm?: number;
                co2KgPerKm?: number;
                depotLatitude?: number;
                depotLongitude?: number;
                useAi?: boolean;
                mapping?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    file: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DrivinComparisonView"];
                };
            };
        };
    };
    eligibleOrders: {
        parameters: {
            query: {
                filter: components["schemas"]["EligibleOrderFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseEligibleOrderView"];
                };
            };
        };
    };
    findings: {
        parameters: {
            query: {
                dateFrom?: string;
                dateTo?: string;
                type?: string;
                carrierId?: string;
                driverId?: string;
                locationId?: string;
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseExecutionReviewViewsFindingRow"];
                };
            };
        };
    };
    export_5: {
        parameters: {
            query?: {
                dateFrom?: string;
                dateTo?: string;
                type?: string;
                carrierId?: string;
                driverId?: string;
                locationId?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    locations: {
        parameters: {
            query?: {
                dateFrom?: string;
                dateTo?: string;
                onlyIssues?: boolean;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ExecutionReviewViewsLocationRow"][];
                };
            };
        };
    };
    summary_2: {
        parameters: {
            query?: {
                dateFrom?: string;
                dateTo?: string;
                groupBy?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ExecutionReviewViewsSummary"];
                };
            };
        };
    };
    insertionOptions: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                orderId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["InsertionOptionsView"];
                };
            };
        };
    };
    applyInsertion: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                orderId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["InsertionApplyRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    list_36: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OriginShipmentNumberingServiceOriginShipmentNumberingView"][];
                };
            };
        };
    };
    set: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                originId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["OriginShipmentNumberingServiceOriginShipmentNumberingRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OriginShipmentNumberingServiceOriginShipmentNumberingView"];
                };
            };
        };
    };
    list_8: {
        parameters: {
            query: {
                filter: components["schemas"]["PlanningRunFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponsePlanningRunView"];
                };
            };
        };
    };
    create_6: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PlanningRunRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PlanningRunDetailView"];
                };
            };
        };
    };
    get_29: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PlanningRunDetailView"];
                };
            };
        };
    };
    autoPlan: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PlanningActionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AutoPlanView"];
                };
            };
        };
    };
    compare_1: {
        parameters: {
            query?: {
                engines?: string[];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AutoPlanComparisonView"];
                };
            };
        };
    };
    previewAutoPlan: {
        parameters: {
            query?: {
                engine?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AutoPlanView"];
                };
            };
        };
    };
    cancel_2: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PlanningActionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PlanningRunDetailView"];
                };
            };
        };
    };
    confirm_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PlanningActionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PlanningRunDetailView"];
                };
            };
        };
    };
    simulate: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FleetSimulationRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FleetSimulationView"];
                };
            };
        };
    };
    createTrip: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                runId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripCreateRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    unread: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripMessageServiceUnreadTripView"][];
                };
            };
        };
    };
    list_32: {
        parameters: {
            query: {
                filter: components["schemas"]["TripFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseTripView"];
                };
            };
        };
    };
    get_28: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    assignOrder: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AssignOrderRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    removeOrder: {
        parameters: {
            query?: {
                reason?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
                orderId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    moveOrder: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
                orderId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["MoveOrderRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    cancel_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PlanningActionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    capacity: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripCapacityView"];
                };
            };
        };
    };
    complete_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripExecutionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    dispatch_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripExecutionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    updateDriver: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripDriverRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    proposeEnRoute: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["EnRouteOptimizationView"];
                };
            };
        };
    };
    applyEnRoute: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["EnRouteApplyRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    recomputeEta: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    events_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TransportEventView"][];
                };
            };
        };
    };
    reportException: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripExceptionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    resolveException: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
                exceptionId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripExceptionResolutionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    markReady: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripExecutionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    updateRoute: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripRouteRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    propose_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["SequenceOptimizationView"];
                };
            };
        };
    };
    apply_2: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SequenceApplyRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    preview_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SequencePreviewRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["SequenceOptimizationView"];
                };
            };
        };
    };
    reorderStops: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripStopOrderRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    arriveAtStop: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
                stopId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripStopExecutionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    completeStop: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
                stopId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripStopExecutionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    failStop: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
                stopId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripStopFailureRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    startStopService: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
                stopId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripStopExecutionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    skipStop: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
                stopId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripStopFailureRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    updateVehicle: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripVehicleRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    attachEvidence_1: {
        parameters: {
            query: {
                evidenceType: "SIGNATURE" | "PHOTO" | "DOCUMENT" | "VIDEO";
                capturedAt?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                deliveryId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    file: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    downloadEvidence_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                deliveryId: string;
                evidenceId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    list_35: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDocumentQueryServiceOrderDocuments"][];
                };
            };
        };
    };
    list_34: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                exceptionId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["IncidentEvidenceServiceIncidentEvidenceView"][];
                };
            };
        };
    };
    content: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                exceptionId: string;
                evidenceId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    review: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ExecutionReviewViewsTripReview"];
                };
            };
        };
    };
    recompute: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ExecutionReviewViewsTripReview"];
                };
            };
        };
    };
    loadCheck_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripLoadCheckServiceTripLoadCheckView"];
                };
            };
        };
    };
    loadCheckPhoto_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    thread_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripMessageServiceTripMessageThreadView"];
                };
            };
        };
    };
    send_2: {
        parameters: {
            query?: {
                body?: string;
            };
            header: {
                "Idempotency-Key"?: string;
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    photo?: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripMessageServiceTripMessageThreadView"];
                };
            };
        };
    };
    markRead_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripMessageServiceTripMessageThreadView"];
                };
            };
        };
    };
    messagePhoto_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                messageId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    list_33: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["StopSequenceProposalsView"];
                };
            };
        };
    };
    approve_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                proposalId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["StopSequenceDecisionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["StopSequenceProposalsView"];
                };
            };
        };
    };
    reject_3: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                proposalId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["StopSequenceDecisionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["StopSequenceProposalsView"];
                };
            };
        };
    };
    recordDelivery: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                stopId: string;
                orderId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["DeliveryResultRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripDetailView"];
                };
            };
        };
    };
    list_7: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripTenderView"][];
                };
            };
        };
    };
    create_5: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TenderRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripTenderView"][];
                };
            };
        };
    };
    waterfall: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TenderWaterfallView"];
                };
            };
        };
    };
    startWaterfall: {
        parameters: {
            query?: {
                maxAttempts?: number;
                responseMinutes?: number;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TenderWaterfallView"];
                };
            };
        };
    };
    advanceWaterfall: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TenderWaterfallView"];
                };
            };
        };
    };
    stopWaterfall: {
        parameters: {
            query?: {
                reason?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TenderWaterfallView"];
                };
            };
        };
    };
    updateTerms: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                tenderId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TenderRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripTenderView"][];
                };
            };
        };
    };
    accept: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                tenderId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TenderResponseRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripTenderView"][];
                };
            };
        };
    };
    reject_2: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                tenderId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TenderResponseRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripTenderView"][];
                };
            };
        };
    };
    send_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                tenderId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripTenderView"][];
                };
            };
        };
    };
    withdraw: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                tenderId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TenderWithdrawRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripTenderView"][];
                };
            };
        };
    };
    get_27: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripWarehouseView"];
                };
            };
        };
    };
    raw: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                documentId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "text/plain": string;
                };
            };
        };
    };
    summary_1: {
        parameters: {
            query?: {
                date?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PortalCashSummaryView"];
                };
            };
        };
    };
    register: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PortalDeviceControllerDeviceRegistrationRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PushDeviceServicePushDeviceView"];
                };
            };
        };
    };
    unregister: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                deviceId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description No Content */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
        };
    };
    list_31: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PortalInvoiceViewsSummary"][];
                };
            };
        };
    };
    detail_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                invoiceId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PortalInvoiceViewsDetail"];
                };
            };
        };
    };
    list_30: {
        parameters: {
            query?: {
                days?: number;
                pendingOnly?: boolean;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PortalTripSummaryView"][];
                };
            };
        };
    };
    detail: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PortalTripDetailView"];
                };
            };
        };
    };
    classifyProblem: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ProblemClassificationRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ProblemClassificationView"];
                };
            };
        };
    };
    evidence: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                documentId: string;
                evidenceId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    report: {
        parameters: {
            query: {
                status: "PENDING" | "DELIVERED" | "REJECTED" | "NOT_DELIVERED";
                reasonCode?: "CUSTOMER_ABSENT" | "CUSTOMER_REFUSED" | "CUSTOMER_CLOSED" | "ADDRESS_NOT_FOUND" | "DOCUMENT_ERROR" | "GOODS_REJECTED" | "OTHER";
                remark?: string;
                reportedAt?: string;
            };
            header: {
                "Idempotency-Key"?: string;
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                documentId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    photos?: string[];
                    /** Format: binary */
                    signature?: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PortalDocumentView"];
                };
            };
        };
    };
    reportIncident: {
        parameters: {
            query: {
                tripStopId?: string;
                exceptionType: "TRAFFIC_DELAY" | "VEHICLE_BREAKDOWN" | "CUSTOMER_CLOSED" | "DELIVERY_REJECTED" | "ADDRESS_NOT_FOUND" | "DELIVERY_FAILED" | "OTHER" | "LOAD_DISCREPANCY";
                occurredAt?: string;
                notes?: string;
            };
            header: {
                "Idempotency-Key"?: string;
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripExceptionRequest"];
                "multipart/form-data": {
                    /** Format: binary */
                    video?: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PortalTripDetailView"];
                };
            };
        };
    };
    loadCheck: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripLoadCheckServiceTripLoadCheckView"];
                };
            };
        };
    };
    submitLoadCheck: {
        parameters: {
            query?: {
                checkedAt?: string;
                notes?: string;
                discrepancies?: string;
            };
            header: {
                "Idempotency-Key"?: string;
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    photo?: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripLoadCheckServiceTripLoadCheckView"];
                };
            };
        };
    };
    loadCheckPhoto: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    proposals: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationProposalServiceLocationProposalView"][];
                };
            };
        };
    };
    thread: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripMessageServiceTripMessageThreadView"];
                };
            };
        };
    };
    send: {
        parameters: {
            query?: {
                body?: string;
                sentAt?: string;
            };
            header: {
                "Idempotency-Key"?: string;
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    photo?: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripMessageServiceTripMessageThreadView"];
                };
            };
        };
    };
    markRead: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripMessageServiceTripMessageThreadView"];
                };
            };
        };
    };
    messagePhoto: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                messageId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    reportPositions: {
        parameters: {
            query?: never;
            header: {
                "Idempotency-Key"?: string;
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PortalPositionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PortalPositionResult"];
                };
            };
        };
    };
    route: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PortalRouteView"];
                };
            };
        };
    };
    start: {
        parameters: {
            query?: never;
            header: {
                "Idempotency-Key"?: string;
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["PortalTripStartRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PortalTripDetailView"];
                };
            };
        };
    };
    reorder: {
        parameters: {
            query?: never;
            header: {
                "Idempotency-Key"?: string;
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["StopSequenceRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["StopReorderResultView"];
                };
            };
        };
    };
    preview: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["StopSequenceRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["StopSequencePreviewView"];
                };
            };
        };
    };
    arrive: {
        parameters: {
            query?: never;
            header: {
                "Idempotency-Key"?: string;
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                stopId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PortalArrivalRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PortalTripDetailView"];
                };
            };
        };
    };
    collectTask: {
        parameters: {
            query: {
                method: "CASH" | "TRANSFER" | "YAPE_PLIN" | "CHECK" | "CREDIT";
                amount: number;
                currency?: string;
                reference?: string;
                notes?: string;
                collectedAt?: string;
            };
            header: {
                "Idempotency-Key"?: string;
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                stopId: string;
                taskId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    voucher?: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PortalTripDetailView"];
                };
            };
        };
    };
    complete: {
        parameters: {
            query?: never;
            header: {
                "Idempotency-Key"?: string;
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                stopId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripStopExecutionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PortalTripDetailView"];
                };
            };
        };
    };
    fail: {
        parameters: {
            query: {
                exceptionType: "TRAFFIC_DELAY" | "VEHICLE_BREAKDOWN" | "CUSTOMER_CLOSED" | "DELIVERY_REJECTED" | "ADDRESS_NOT_FOUND" | "DELIVERY_FAILED" | "OTHER" | "LOAD_DISCREPANCY";
                occurredAt?: string;
                notes?: string;
            };
            header: {
                "Idempotency-Key"?: string;
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                stopId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripStopFailureRequest"];
                "multipart/form-data": {
                    /** Format: binary */
                    video?: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PortalTripDetailView"];
                };
            };
        };
    };
    propose: {
        parameters: {
            query?: never;
            header: {
                "Idempotency-Key"?: string;
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                stopId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PortalDriverAppControllerProposalRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationProposalServiceLocationProposalView"];
                };
            };
        };
    };
    collect: {
        parameters: {
            query: {
                method: "CASH" | "TRANSFER" | "YAPE_PLIN" | "CHECK" | "CREDIT";
                amount: number;
                currency?: string;
                reference?: string;
                notes?: string;
                collectedAt?: string;
            };
            header: {
                "Idempotency-Key"?: string;
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                stopId: string;
                orderId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    voucher?: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PortalTripDetailView"];
                };
            };
        };
    };
    recordDelivery_1: {
        parameters: {
            query: {
                result: "DELIVERED" | "PARTIAL" | "REJECTED" | "FAILED" | "NOT_ATTEMPTED";
                deliveredAt?: string;
                receiverName?: string;
                receiverDocument?: string;
                notes?: string;
                refusedWeightKg?: number;
                refusedVolumeM3?: number;
                refusedPallets?: number;
                refusedLines?: string;
                collectionMethod?: "CASH" | "TRANSFER" | "YAPE_PLIN" | "CHECK" | "CREDIT";
                collectionAmount?: number;
                collectionCurrency?: string;
                collectionReference?: string;
            };
            header: {
                "Idempotency-Key"?: string;
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                stopId: string;
                orderId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    photos?: string[];
                    /** Format: binary */
                    signature?: string;
                    /** Format: binary */
                    video?: string;
                    /** Format: binary */
                    voucher?: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PortalTripDetailView"];
                };
            };
        };
    };
    startService: {
        parameters: {
            query?: never;
            header: {
                "Idempotency-Key"?: string;
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                stopId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TripStopExecutionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PortalTripDetailView"];
                };
            };
        };
    };
    widgetLookup: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                widgetKey: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["PublicWidgetLookupRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PublicWidgetLookupView"];
                };
            };
        };
    };
    view_1: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                token: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PublicTrackingView"];
                };
            };
        };
    };
    proofOfDelivery: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                token: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    survey: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                token: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PublicSurveyRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PublicSurveyView"];
                };
            };
        };
    };
    list_6: {
        parameters: {
            query: {
                filter: components["schemas"]["RateCardFilter"];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseRateCardView"];
                };
            };
        };
    };
    create_4: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RateCardRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["RateCardView"];
                };
            };
        };
    };
    get_3: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["RateCardView"];
                };
            };
        };
    };
    update_4: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RateCardRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["RateCardView"];
                };
            };
        };
    };
    activate_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["RateCardView"];
                };
            };
        };
    };
    deactivate_3: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["RateCardView"];
                };
            };
        };
    };
    get_26: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripCostView"];
                };
            };
        };
    };
    recordActual: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ActualCostRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripCostView"];
                };
            };
        };
    };
    close_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripCostView"];
                };
            };
        };
    };
    estimate: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripCostView"];
                };
            };
        };
    };
    reopen: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripCostView"];
                };
            };
        };
    };
    report_5: {
        parameters: {
            query: {
                filter: components["schemas"]["KpiFilter"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CarrierScorecardView"];
                };
            };
        };
    };
    export_4: {
        parameters: {
            query: {
                filter: components["schemas"]["KpiFilter"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    trips_1: {
        parameters: {
            query: {
                filter: components["schemas"]["KpiFilter"];
                carrier: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CarrierScorecardTripsView"];
                };
            };
        };
    };
    report_4: {
        parameters: {
            query: {
                filter: components["schemas"]["KpiFilter"];
                carrierId?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DriverScorecardView"];
                };
            };
        };
    };
    trips: {
        parameters: {
            query: {
                filter: components["schemas"]["KpiFilter"];
                driverId: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DriverScorecardViewTripsView"];
                };
            };
        };
    };
    report_3: {
        parameters: {
            query: {
                filter: components["schemas"]["KpiFilter"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["KpiReportView"];
                };
            };
        };
    };
    export_3: {
        parameters: {
            query: {
                filter: components["schemas"]["KpiFilter"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    list_29: {
        parameters: {
            query: {
                period?: string;
                carrierId?: string;
                currency?: string;
                status?: "OPEN" | "PARTIALLY_SETTLED" | "SETTLED" | "REVERSED";
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseAccrualSummaryView"];
                };
            };
        };
    };
    aging_1: {
        parameters: {
            query?: {
                asOf?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AccrualAgingView"];
                };
            };
        };
    };
    journal: {
        parameters: {
            query: {
                period: string;
                format?: "JSON" | "CSV";
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The journal, in the format asked for */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AccrualJournalView"];
                    "text/csv": string;
                };
            };
        };
    };
    sweep: {
        parameters: {
            query: {
                from: string;
                to: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AccrualSweepResult"];
                };
            };
        };
    };
    unaccrued: {
        parameters: {
            query: {
                from: string;
                to: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["UnaccruedTripsView"];
                };
            };
        };
    };
    get_25: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AccrualView"];
                };
            };
        };
    };
    reverse: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AccrualReverseRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["AccrualView"];
                };
            };
        };
    };
    list_5: {
        parameters: {
            query: {
                status?: ("OPEN" | "UNDER_REVIEW" | "ACCEPTED" | "PARTIALLY_ACCEPTED" | "REJECTED" | "CLOSED" | "CANCELLED")[];
                carrierId?: string;
                claimType?: "DAMAGE" | "SHORTAGE" | "LOSS" | "DELAY" | "WRONG_DELIVERY" | "OTHER";
                tripId?: string;
                from?: string;
                to?: string;
                search?: string;
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseFreightClaimViewsClaimSummary"];
                };
            };
        };
    };
    open: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FreightClaimRequestsOpenClaim"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FreightClaimViewsClaimDetail"];
                };
            };
        };
    };
    draft: {
        parameters: {
            query?: {
                tripId?: string;
                orderDeliveryId?: string;
                tripExceptionId?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FreightClaimViewsClaimDraft"];
                };
            };
        };
    };
    overview: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FreightClaimViewsClaimsOverview"];
                };
            };
        };
    };
    penaltySuggestions: {
        parameters: {
            query: {
                carrierId: string;
                currency: string;
                tripId?: string[];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FreightClaimViewsPenaltySuggestion"][];
                };
            };
        };
    };
    get_2: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FreightClaimViewsClaimDetail"];
                };
            };
        };
    };
    update_3: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FreightClaimRequestsUpdateClaim"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FreightClaimViewsClaimDetail"];
                };
            };
        };
    };
    cancel: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FreightClaimRequestsCancel"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FreightClaimViewsClaimDetail"];
                };
            };
        };
    };
    close: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FreightClaimRequestsClose"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FreightClaimViewsClaimDetail"];
                };
            };
        };
    };
    decide: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FreightClaimRequestsDecide"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FreightClaimViewsClaimDetail"];
                };
            };
        };
    };
    attachEvidence: {
        parameters: {
            query?: {
                description?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    file: string;
                };
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FreightClaimViewsClaimDetail"];
                };
            };
        };
    };
    downloadEvidence: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
                evidenceId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    submit: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FreightClaimViewsClaimDetail"];
                };
            };
        };
    };
    trip_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CostAllocationView"];
                };
            };
        };
    };
    recalculate: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CostAllocationView"];
                };
            };
        };
    };
    version: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
                version: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CostAllocationViewRunView"];
                };
            };
        };
    };
    report_2: {
        parameters: {
            query: {
                from: string;
                to: string;
                groupBy?: "CUSTOMER" | "DESTINATION" | "ROUTE";
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CostToServeView"];
                };
            };
        };
    };
    export_2: {
        parameters: {
            query: {
                from: string;
                to: string;
                groupBy?: "CUSTOMER" | "DESTINATION" | "ROUTE";
                format?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": Record<string, never>;
                };
            };
        };
    };
    report_1: {
        parameters: {
            query: {
                from: string;
                to: string;
                groupBy?: "CUSTOMER" | "DESTINATION" | "ROUTE";
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["EmissionReportView"];
                };
            };
        };
    };
    export_1: {
        parameters: {
            query: {
                from: string;
                to: string;
                groupBy?: "CUSTOMER" | "DESTINATION" | "ROUTE";
                format?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": Record<string, never>;
                };
            };
        };
    };
    trip: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripEmissionView"];
                };
            };
        };
    };
    get_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TaxRegimeView"];
                };
            };
        };
    };
    replace: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FiscalSettingsRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TaxRegimeView"];
                };
            };
        };
    };
    list_4: {
        parameters: {
            query?: {
                includeInactive?: boolean;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["GlAccountMappingView"][];
                };
            };
        };
    };
    create_3: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["GlAccountMappingRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["GlAccountMappingView"];
                };
            };
        };
    };
    update_2: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["GlAccountMappingRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["GlAccountMappingView"];
                };
            };
        };
    };
    deactivate_2: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["GlAccountMappingView"];
                };
            };
        };
    };
    list_3: {
        parameters: {
            query: {
                carrierId?: string;
                status?: ("RECEIVED" | "MATCHING" | "MATCHED" | "DISCREPANCY" | "UNDER_REVIEW" | "APPROVED" | "REJECTED" | "EXPORTED" | "SCHEDULED" | "PARTIALLY_PAID" | "PAID" | "ON_HOLD")[];
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseCarrierInvoiceSummaryView"];
                };
            };
        };
    };
    receive_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CarrierInvoiceRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CarrierInvoiceView"];
                };
            };
        };
    };
    get_24: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CarrierInvoiceView"];
                };
            };
        };
    };
    approve: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": components["schemas"]["SettlementControllerSettlementDecisionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CarrierInvoiceView"];
                };
            };
        };
    };
    resolveDiscrepancy: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
                discrepancyId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SettlementControllerDiscrepancyDecisionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["FreightDiscrepancyView"];
                };
            };
        };
    };
    export: {
        parameters: {
            query?: {
                /** @description JSON (default) or CSV. A repeat returns the first export as it was */
                format?: "JSON" | "CSV";
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PayableExportView"];
                };
            };
        };
    };
    match: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CarrierInvoiceView"];
                };
            };
        };
    };
    reject_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SettlementControllerSettlementDecisionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CarrierInvoiceView"];
                };
            };
        };
    };
    beginReview: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CarrierInvoiceView"];
                };
            };
        };
    };
    aging: {
        parameters: {
            query?: {
                asOf?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PayableReportViewsAgingView"];
                };
            };
        };
    };
    due: {
        parameters: {
            query?: {
                within?: number;
                carrierId?: string;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PayableReportViewsDuePayableView"][];
                };
            };
        };
    };
    pendingRequests: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PayableReportViewsPendingPaymentRequestView"][];
                };
            };
        };
    };
    summary: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PayableReportViewsSummaryView"];
                };
            };
        };
    };
    get_23: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                invoiceId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PayableView"];
                };
            };
        };
    };
    hold: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                invoiceId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PayableRequestsReasonRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PayableView"];
                };
            };
        };
    };
    requestPayment: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                invoiceId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PayableRequestsManualPaymentRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PayableView"];
                };
            };
        };
    };
    confirm: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                invoiceId: string;
                requestId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PayableView"];
                };
            };
        };
    };
    reject: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                invoiceId: string;
                requestId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PayableRequestsDecisionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PayableView"];
                };
            };
        };
    };
    release: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                invoiceId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PayableRequestsReasonRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PayableView"];
                };
            };
        };
    };
    schedule: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                invoiceId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PayableRequestsScheduleRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PayableView"];
                };
            };
        };
    };
    list_2: {
        parameters: {
            query?: {
                includeInactive?: boolean;
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TolerancePolicyView"][];
                };
            };
        };
    };
    create_2: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TolerancePolicyRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TolerancePolicyView"];
                };
            };
        };
    };
    update_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TolerancePolicyRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TolerancePolicyView"];
                };
            };
        };
    };
    deactivate_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TolerancePolicyView"];
                };
            };
        };
    };
    info: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["SystemInfoResponse"];
                };
            };
        };
    };
    view: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TrackingWidgetServiceTrackingWidgetView"];
                };
            };
        };
    };
    save: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TrackingWidgetServiceTrackingWidgetRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TrackingWidgetServiceTrackingWidgetView"];
                };
            };
        };
    };
    rotateKey: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TrackingWidgetServiceTrackingWidgetView"];
                };
            };
        };
    };
    get_22: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                tripId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TripTrackingView"];
                };
            };
        };
    };
    list_1: {
        parameters: {
            query: {
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseWebhookSubscriptionView"];
                };
            };
        };
    };
    create_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["WebhookSubscriptionRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["WebhookSubscriptionSecretView"];
                };
            };
        };
    };
    deliveries: {
        parameters: {
            query: {
                subscriptionId?: string;
                status?: "PENDING" | "PROCESSED" | "FAILED";
                pageQuery: components["schemas"]["PageQuery"];
            };
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseWebhookDeliveryView"];
                };
            };
        };
    };
    delivery: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["WebhookDeliveryDetailView"];
                };
            };
        };
    };
    retry: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["WebhookDeliveryView"];
                };
            };
        };
    };
    eventTypes: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string[];
                };
            };
        };
    };
    health_1: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["IntegrationHealthView"];
                };
            };
        };
    };
    get: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["WebhookSubscriptionView"];
                };
            };
        };
    };
    update: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["WebhookSubscriptionRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["WebhookSubscriptionView"];
                };
            };
        };
    };
    activate: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["WebhookSubscriptionView"];
                };
            };
        };
    };
    deactivate: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["WebhookSubscriptionView"];
                };
            };
        };
    };
    rotateSecret: {
        parameters: {
            query?: never;
            header: {
                /** @description Id of a company the caller is a member of */
                "X-Company-Id": string;
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["WebhookSubscriptionSecretView"];
                };
            };
        };
    };
    upsert_4: {
        parameters: {
            query?: never;
            header?: {
                /** @description Recommended. Repeating it with the same payload replays the first response; with another payload it is 409. */
                "Idempotency-Key"?: string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CollectionTaskV1"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["CollectionTaskResultV1"];
                };
            };
        };
    };
    jumpseller: {
        parameters: {
            query?: never;
            header?: {
                "Jumpseller-Event"?: string;
                "Jumpseller-Hmac-Sha256"?: string;
            };
            path: {
                connectorId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": string;
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        [key: string]: unknown;
                    };
                };
            };
        };
    };
    shopify: {
        parameters: {
            query?: never;
            header?: {
                "X-Shopify-Topic"?: string;
                "X-Shopify-Hmac-Sha256"?: string;
            };
            path: {
                connectorId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": string;
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        [key: string]: unknown;
                    };
                };
            };
        };
    };
    tiendanube: {
        parameters: {
            query?: never;
            header?: {
                "x-linkedstore-hmac-sha256"?: string;
            };
            path: {
                connectorId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": string;
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        [key: string]: unknown;
                    };
                };
            };
        };
    };
    woocommerce: {
        parameters: {
            query?: never;
            header?: {
                "X-WC-Webhook-Topic"?: string;
                "X-WC-Webhook-Signature"?: string;
            };
            path: {
                connectorId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": string;
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        [key: string]: unknown;
                    };
                };
            };
        };
    };
    dispatch: {
        parameters: {
            query?: never;
            header?: {
                /** @description Recommended. Repeating it with the same payload replays the first response. */
                "Idempotency-Key"?: string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["DispatchConfirmationResponseV1"];
                };
            };
        };
    };
    positions_1: {
        parameters: {
            query?: never;
            header: {
                "X-TMS-Signature": string;
            };
            path: {
                connectionId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": string;
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["GpsRelayResult"];
                };
            };
        };
    };
    upsert_3: {
        parameters: {
            query?: never;
            header?: {
                /** @description Optional. Repeating it with the same payload replays the first response; repeating it with a different payload is refused with 409. */
                "Idempotency-Key"?: string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["LocationUpsertRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationUpsertResult"];
                };
            };
        };
    };
    batch_2: {
        parameters: {
            query?: never;
            header?: {
                /** @description Optional. */
                "Idempotency-Key"?: string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["LocationBatchRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LocationBatchResult"];
                };
            };
        };
    };
    upsert_2: {
        parameters: {
            query?: never;
            header?: {
                "Idempotency-Key"?: string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["LogisticsDocumentV1"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["LogisticsDocumentResultV1"];
                };
            };
        };
    };
    batch_1: {
        parameters: {
            query?: never;
            header?: {
                /** @description Recommended. */
                "Idempotency-Key"?: string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": Record<string, never>;
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["MaterialProfileBatchResultV1"];
                };
            };
        };
    };
    upsert: {
        parameters: {
            query?: never;
            header?: {
                /** @description Recommended. Repeating it with the same payload replays the first response; with another payload it is refused with 409. */
                "Idempotency-Key"?: string;
            };
            path: {
                materialCode: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": Record<string, never>;
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["MaterialProfileResultV1"];
                };
            };
        };
    };
    search: {
        parameters: {
            query: {
                /** @description One or more order statuses. Defaults to CANCELLED. */
                status?: string[];
                /** @description Only orders touched at or after this instant (ISO-8601). */
                updatedSince?: string;
                pageQuery: components["schemas"]["PageQuery"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseOrderStatusV1"];
                };
            };
        };
    };
    upsert_1: {
        parameters: {
            query?: never;
            header?: {
                /** @description Optional. Repeating it with the same payload replays the first response; repeating it with a different payload is refused with 409. */
                "Idempotency-Key"?: string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["OrderUpsertRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderUpsertResult"];
                };
            };
        };
    };
    batch: {
        parameters: {
            query?: never;
            header?: {
                /** @description Optional. */
                "Idempotency-Key"?: string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["OrderBatchRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderBatchResult"];
                };
            };
        };
    };
    find_1: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                orderNumber: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["OrderStatusV1"];
                };
            };
        };
    };
    record: {
        parameters: {
            query?: never;
            header?: {
                /** @description Recommended. Repeating it with the same payload replays the first response; with another payload it is 409. */
                "Idempotency-Key"?: string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PayablePaymentV1"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PayablePaymentResultV1"];
                };
            };
        };
    };
    ping: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["IntegrationIdentityControllerIntegrationIdentity"];
                };
            };
        };
    };
    search_1: {
        parameters: {
            query: {
                /** @description One or more of CONFIRMED, CANCELLED. Defaults to CONFIRMED. */
                status?: string[];
                /** @description Only shipments touched at or after this instant (ISO-8601). */
                updatedSince?: string;
                pageQuery: components["schemas"]["PageQuery"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseShipmentPlanHeaderV1"];
                };
            };
        };
    };
    events: {
        parameters: {
            query: {
                /** @description Only events at or after this instant (ISO-8601). */
                since?: string;
                pageQuery: components["schemas"]["PageQuery"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PageResponseShipmentEventV1"];
                };
            };
        };
    };
    find: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                shipmentNumber: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ShipmentPlanV1"];
                };
            };
        };
    };
    openOffers: {
        parameters: {
            query?: {
                /** @description Optional. Fetch the offer on one shipment instead of the whole queue. */
                shipmentNumber?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TenderOfferV1"][];
                };
            };
        };
    };
    respond: {
        parameters: {
            query?: never;
            header?: {
                /** @description Optional. Repeating it with the same payload replays the first response; repeating it with a different payload is refused with 409. Not needed for ordinary retries - re-sending the same decision is already a no-op. */
                "Idempotency-Key"?: string;
            };
            path: {
                shipmentNumber: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TenderResponseV1"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TenderOfferV1"];
                };
            };
        };
    };
    positions: {
        parameters: {
            query?: never;
            header?: {
                /** @description Optional. Repeating it with the same payload replays the first response; repeating it with a different payload is refused with 409. Not needed for ordinary retries - a redelivered position is already a no-op. */
                "Idempotency-Key"?: string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["TrackingBatchRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["TrackingBatchResult"];
                };
            };
        };
    };
    milestones: {
        parameters: {
            query?: never;
            header?: {
                "Idempotency-Key"?: string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["WarehouseMilestoneBatchV1"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["WarehouseMilestoneBatchResultV1"];
                };
            };
        };
    };
    receive: {
        parameters: {
            query?: never;
            header?: {
                /** @description Recommended. Repeating it with the same payload replays the first response; with another payload it is 409. */
                "Idempotency-Key"?: string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["WarehouseOrderEventBatchV1"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["WarehouseOrderEventBatchResultV1"];
                };
            };
        };
    };
    manifest: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": string;
                };
            };
        };
    };
    health: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": {
                        [key: string]: string;
                    };
                };
            };
        };
    };
    list: {
        parameters: {
            query?: {
                limit?: string;
                cursor?: string;
            };
            header?: {
                "X-MasterAdmin-Contract"?: string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": {
                        [key: string]: unknown;
                    };
                };
            };
        };
    };
    create: {
        parameters: {
            query?: never;
            header?: {
                "Idempotency-Key"?: string;
                "X-MasterAdmin-Contract"?: string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["GenericProvisioningRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ProvisionedTenantView"];
                };
            };
        };
    };
    status: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                controlPlaneTenantId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ProvisionedTenantView"];
                };
            };
        };
    };
    applied_1: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                controlPlaneTenantId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": {
                        [key: string]: unknown;
                    };
                };
            };
        };
    };
    apply_1: {
        parameters: {
            query?: never;
            header?: {
                "Content-Type"?: string;
                "X-MasterAdmin-Contract"?: string;
            };
            path: {
                controlPlaneTenantId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": string;
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": {
                        [key: string]: unknown;
                    };
                };
            };
        };
    };
    applied: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                controlPlaneTenantId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": {
                        [key: string]: unknown;
                    };
                };
            };
        };
    };
    apply: {
        parameters: {
            query?: never;
            header?: {
                "Content-Type"?: string;
                "X-MasterAdmin-Contract"?: string;
            };
            path: {
                controlPlaneTenantId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": string;
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": {
                        [key: string]: unknown;
                    };
                };
            };
        };
    };
    link: {
        parameters: {
            query?: never;
            header?: {
                "Content-Type"?: string;
                "X-MasterAdmin-Contract"?: string;
            };
            path: {
                controlPlaneTenantId: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": string;
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": {
                        [key: string]: unknown;
                    };
                };
            };
        };
    };
}
