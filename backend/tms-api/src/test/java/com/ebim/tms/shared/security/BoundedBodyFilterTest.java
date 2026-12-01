package com.ebim.tms.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.ebim.tms.shared.api.ApiExceptionResponder;
import com.ebim.tms.shared.api.PayloadTooLargeException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletRequest;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Security review 2026-11-30, NS-01: an anonymous chain never buffers more than its limit. */
class BoundedBodyFilterTest {

    private final ApiExceptionResponder responder = mock(ApiExceptionResponder.class);
    private final BoundedBodyFilter filter = new BoundedBodyFilter(responder, 16);

    @Test
    @DisplayName("a body within the limit reaches the handler byte for byte")
    void withinLimitPassesTheSameBytes() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/x");
        request.setContent("{\"rating\":5}".getBytes());
        AtomicReference<byte[]> seen = new AtomicReference<>();
        FilterChain chain = (req, res) -> seen.set(((ServletRequest) req).getInputStream().readAllBytes());

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(seen.get()).isEqualTo("{\"rating\":5}".getBytes());
        verify(responder, never()).respond(any(), any(), any());
    }

    @Test
    @DisplayName("a declared Content-Length over the limit is 413 and the chain is not called")
    void declaredOversizeIsRefused() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/x");
        request.setContent(new byte[17]);
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        verify(chain, never()).doFilter(any(), any());
        verify(responder).respond(eq(request), any(), ArgumentMatchers.isA(PayloadTooLargeException.class));
    }

    @Test
    @DisplayName("a body with no Content-Length (chunked) is still cut at the limit")
    void undeclaredOversizeIsRefused() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/x") {
            @Override
            public long getContentLengthLong() {
                return -1;
            }

            @Override
            public int getContentLength() {
                return -1;
            }
        };
        request.setContent(new byte[1024]);
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        verify(chain, never()).doFilter(any(), any());
        verify(responder).respond(any(), any(), ArgumentMatchers.isA(PayloadTooLargeException.class));
    }

    @Test
    @DisplayName("a GET is not read at all")
    void bodylessMethodsPassUntouched() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/x");
        request.setContent(new byte[1024]);
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        verify(chain).doFilter(eq(request), any());
    }
}
