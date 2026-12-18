package com.ebim.tms.tracking.api.security;

import com.ebim.tms.shared.api.ApiExceptionResponder;
import com.ebim.tms.shared.api.PayloadTooLargeException;
import com.ebim.tms.shared.security.MachineCredentialException;
import com.ebim.tms.tracking.application.GpsWebhookService;
import com.ebim.tms.tracking.domain.GpsWebhookSignature;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates a GPS vendor's push from its signature (V85). The analogue of
 * {@code IntegrationAuthenticationFilter} for a caller whose credential is a per-connection HMAC secret
 * rather than a bearer token: the URL names the connection, the body is read once (bounded), the
 * {@code X-TMS-Signature} over it is verified, and the request continues - with the same bytes - bound to
 * the connection's company. Every failure is the same 401.
 *
 * <p>The security context is restored in a {@code finally}: container threads are pooled.
 */
public class GpsWebhookAuthenticationFilter extends OncePerRequestFilter {

    static final Pattern PATH = Pattern.compile("^/integration/v1/gps/([^/]+)/positions/?$");

    private final GpsWebhookService service;
    private final ApiExceptionResponder responder;
    private final int maxBodyBytes;

    public GpsWebhookAuthenticationFilter(GpsWebhookService service, ApiExceptionResponder responder,
            int maxBodyBytes) {
        this.service = service;
        this.responder = responder;
        this.maxBodyBytes = maxBodyBytes;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        Matcher matcher = PATH.matcher(path);
        UUID connectionId = matcher.matches() ? uuid(matcher.group(1)) : null;
        if (connectionId == null || !"POST".equals(request.getMethod())) {
            responder.respond(request, response, new MachineCredentialException(
                    "The GPS webhook signature is missing or invalid."));
            return;
        }
        byte[] body = request.getInputStream().readNBytes(maxBodyBytes + 1);
        if (body.length > maxBodyBytes) {
            responder.respond(request, response, new PayloadTooLargeException(
                    "A GPS push may carry at most " + maxBodyBytes + " bytes."));
            return;
        }

        GpsWebhookService.Caller caller;
        try {
            caller = service.authenticate(connectionId, request.getHeader(GpsWebhookSignature.HEADER), body);
        } catch (MachineCredentialException refused) {
            responder.respond(request, response, refused);
            return;
        }

        SecurityContext previous = SecurityContextHolder.getContext();
        SecurityContext scoped = SecurityContextHolder.createEmptyContext();
        scoped.setAuthentication(new GpsWebhookAuthentication(caller));
        SecurityContextHolder.setContext(scoped);
        try {
            chain.doFilter(new CachedBodyRequest(request, body), response);
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }

    private static UUID uuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException notAUuid) {
            return null;
        }
    }

    /** Replays the bytes the signature was checked against - the handler reads exactly those. */
    static final class CachedBodyRequest extends HttpServletRequestWrapper {

        private final byte[] body;

        CachedBodyRequest(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        @Override
        public ServletInputStream getInputStream() {
            InputStream source = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public boolean isFinished() {
                    try {
                        return source.available() == 0;
                    } catch (IOException impossible) {
                        return true;
                    }
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new UnsupportedOperationException("synchronous only");
                }

                @Override
                public int read() throws IOException {
                    return source.read();
                }

                @Override
                public int read(byte[] buffer, int offset, int length) throws IOException {
                    return source.read(buffer, offset, length);
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(new ByteArrayInputStream(body), StandardCharsets.UTF_8));
        }

        @Override
        public int getContentLength() {
            return body.length;
        }

        @Override
        public long getContentLengthLong() {
            return body.length;
        }
    }
}
