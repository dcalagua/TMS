package com.ebim.tms.tracking.application.port;

import com.ebim.tms.tracking.domain.GpsProvider;

/**
 * Which vendor URLs TMS will call (V85, ADR-007 addendum): an administrator types a server name and
 * TMS fetches it, so the address is held to the rules that keep that from becoming a request forgery
 * hole - https, a plain host with no credentials, query or fragment, no host resolving into the
 * deployment's own network, and Geotab servers only under the allowed hosts (the development
 * switches {@code tms.gps.allow-insecure-endpoints} and {@code tms.gps.allow-private-network-endpoints}
 * relax the first and third). Implemented in {@code infrastructure}, because deciding it means
 * resolving the host name.
 */
public interface GpsEndpointPolicyPort {

    /**
     * The endpoint to store for a connection of this provider: {@code url}, or the provider's default
     * when blank, normalised and checked.
     *
     * @throws com.ebim.tms.shared.api.InvalidRequestException when the endpoint is not allowed
     */
    String require(String url, GpsProvider provider);
}
