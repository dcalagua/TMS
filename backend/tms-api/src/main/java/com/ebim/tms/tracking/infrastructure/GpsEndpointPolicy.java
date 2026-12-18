package com.ebim.tms.tracking.infrastructure;

import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.tracking.application.GpsProperties;
import com.ebim.tms.tracking.application.port.GpsEndpointPolicyPort;
import com.ebim.tms.tracking.domain.GpsProvider;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Which vendor endpoints TMS will call (V85). An administrator types a server name and TMS fetches it,
 * which is the shape of a server-side request forgery hole - the reason {@code WebhookTargetPolicy}
 * exists for outbound webhooks, applied here to the GPS adapters:
 *
 * <ul>
 *   <li>https only (unless {@code tms.gps.allow-insecure-endpoints}, development only);</li>
 *   <li>no credentials, query or fragment in the URL;</li>
 *   <li>no host that resolves into the deployment's own network - loopback, private, link-local,
 *       CGNAT, unique-local - unless {@code tms.gps.allow-private-network-endpoints};</li>
 *   <li>a Geotab server, and every federation redirect a Geotab server answers with, must be a host
 *       under {@code tms.gps.geotab.allowed-hosts}: the redirect is data from the network, and an
 *       adapter that followed any host it was told to would forward the account's session to it.</li>
 * </ul>
 */
@Component
public class GpsEndpointPolicy implements GpsEndpointPolicyPort {

    private static final Logger log = LoggerFactory.getLogger(GpsEndpointPolicy.class);

    private final GpsProperties properties;

    public GpsEndpointPolicy(GpsProperties properties) {
        this.properties = properties;
        if (properties.allowInsecureEndpoints() || properties.allowPrivateNetworkEndpoints()) {
            log.warn("GPS endpoint policy relaxed (insecure={}, private network={}). DEVELOPMENT ONLY.",
                    properties.allowInsecureEndpoints(), properties.allowPrivateNetworkEndpoints());
        }
    }

    /** The default endpoint of a polled vendor, before any administrator input. */
    public String defaultEndpoint(GpsProvider provider) {
        return switch (provider) {
            case GEOTAB -> properties.geotab().defaultServer();
            case WIALON -> properties.wialon().defaultUrl();
            case GENERIC_WEBHOOK -> null;
        };
    }

    /**
     * The normalised base URL ({@code scheme://host[:port][/path]}, no trailing slash), or an
     * {@link InvalidRequestException} saying what is wrong with it.
     */
    @Override
    public String require(String url, GpsProvider provider) {
        String candidate = url == null || url.isBlank() ? defaultEndpoint(provider) : url.trim();
        if (candidate == null) {
            throw new InvalidRequestException("This provider takes no endpoint.");
        }
        if (!candidate.contains("://")) {
            candidate = "https://" + candidate;
        }
        URI uri;
        try {
            uri = new URI(candidate);
        } catch (URISyntaxException malformed) {
            throw new InvalidRequestException("The server address is not a valid URL.");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"https".equals(scheme) && !("http".equals(scheme) && properties.allowInsecureEndpoints())) {
            throw new InvalidRequestException("The server address must use https.");
        }
        if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null
                || uri.getFragment() != null) {
            throw new InvalidRequestException("The server address must be a plain host name, without "
                    + "credentials, query or fragment.");
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (provider == GpsProvider.GEOTAB && !geotabHostAllowed(host)) {
            throw new InvalidRequestException("A Geotab server must be a geotab.com host (for example "
                    + "my.geotab.com).");
        }
        requirePublic(host);
        String path = uri.getRawPath() == null ? "" : uri.getRawPath();
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return scheme + "://" + host + (uri.getPort() > 0 ? ":" + uri.getPort() : "") + path;
    }

    /**
     * A Geotab federation redirect ({@code path} in the Authenticate result) resolved against the
     * server that sent it: same scheme, the new host, held to the same rules.
     */
    public String geotabRedirect(String currentBase, String path) {
        URI current = URI.create(currentBase);
        String target = path.contains("://") ? path : current.getScheme() + "://" + path;
        return require(target, GpsProvider.GEOTAB);
    }

    private boolean geotabHostAllowed(String host) {
        return properties.geotab().allowedHosts().stream()
                .anyMatch(allowed -> host.equals(allowed) || host.endsWith("." + allowed));
    }

    private void requirePublic(String host) {
        if (properties.allowPrivateNetworkEndpoints()) {
            return;
        }
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException unknown) {
            throw new InvalidRequestException("The server '" + host + "' cannot be resolved.");
        }
        for (InetAddress address : addresses) {
            if (isInternal(address)) {
                throw new InvalidRequestException("The server address points inside this deployment's own "
                        + "network, which is not allowed.");
            }
        }
    }

    static boolean isInternal(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        byte[] raw = address.getAddress();
        if (raw.length == 4) {
            int first = raw[0] & 0xFF;
            int second = raw[1] & 0xFF;
            // 100.64.0.0/10 (carrier-grade NAT) and 0.0.0.0/8.
            return (first == 100 && second >= 64 && second <= 127) || first == 0;
        }
        // fc00::/7, unique local.
        return (raw[0] & 0xFE) == 0xFC;
    }
}
