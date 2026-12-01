package com.ebim.tms.shared.security;

import com.ebim.tms.shared.api.ApiExceptionResponder;
import com.ebim.tms.shared.api.PayloadTooLargeException;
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
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Caps the body an anonymous caller can make the server hold (security review 2026-11-30, NS-01).
 *
 * <p>Tomcat bounds form posts only; a JSON or raw {@code byte[]} body is read whole by the message converter,
 * so on a chain that answers before any credential is checked - the public tracking area, the shop webhooks -
 * a caller with no secret at all could make the server buffer as much as it cared to send. This filter reads
 * at most {@code maxBytes + 1} bytes (without trusting a {@code Content-Length} the sender may not have set),
 * answers {@code 413} past the limit, and otherwise lets the request continue with exactly those bytes.
 *
 * <p>Methods without a body pass untouched.
 */
public class BoundedBodyFilter extends OncePerRequestFilter {

    private static final Set<String> BODY_METHODS = Set.of("POST", "PUT", "PATCH");

    private final ApiExceptionResponder responder;
    private final int maxBytes;

    public BoundedBodyFilter(ApiExceptionResponder responder, int maxBytes) {
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("maxBytes must be positive");
        }
        this.responder = responder;
        this.maxBytes = maxBytes;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!BODY_METHODS.contains(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }
        if (request.getContentLengthLong() > maxBytes) {
            responder.respond(request, response, tooLarge());
            return;
        }
        byte[] body = request.getInputStream().readNBytes(maxBytes + 1);
        if (body.length > maxBytes) {
            responder.respond(request, response, tooLarge());
            return;
        }
        chain.doFilter(new CachedBodyRequest(request, body), response);
    }

    private PayloadTooLargeException tooLarge() {
        return new PayloadTooLargeException("The request body may be at most " + maxBytes + " bytes.");
    }

    /** Replays the bytes that were read - the handler reads exactly those. */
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
            Charset charset = StandardCharsets.UTF_8;
            String encoding = getCharacterEncoding();
            if (encoding != null) {
                try {
                    charset = Charset.forName(encoding);
                } catch (IllegalArgumentException unknownCharset) {
                    // keep UTF-8
                }
            }
            return new BufferedReader(new InputStreamReader(new ByteArrayInputStream(body), charset));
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
