package com.ebim.tms.shared.io;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * An outbound call to a server a tenant chose (security review 2026-11-30, NS-08): the answer is read up to a
 * size and within a deadline, both covering the body.
 *
 * <p>{@code HttpRequest.timeout} stops at the response headers and {@code BodyHandlers.ofString} reads
 * whatever follows into memory. A server a tenant points TMS at (a Wialon reseller host, an Odoo instance)
 * could otherwise answer gigabytes onto the heap every tenant shares, or drip a body slowly enough to hold
 * the poller that serves every tenant.
 */
public final class BoundedHttp {

    private BoundedHttp() {
    }

    /**
     * Sends {@code request} and reads its body as UTF-8 text of at most {@code maxBytes}, all within
     * {@code deadline}.
     *
     * @throws IOException past the size (the connection is abandoned), on a transport failure, or as an
     *     {@link HttpTimeoutException} past the deadline
     */
    public static HttpResponse<String> sendForString(HttpClient client, HttpRequest request, long maxBytes,
            Duration deadline) throws IOException, InterruptedException {
        CompletableFuture<HttpResponse<String>> pending = client.sendAsync(request, info -> limited(maxBytes));
        try {
            return pending.get(deadline.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException late) {
            pending.cancel(true);
            throw new HttpTimeoutException("The server did not answer within " + deadline.toSeconds() + " s.");
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof IOException io) {
                throw io;
            }
            throw new IOException(cause == null ? "request failed" : cause.getClass().getSimpleName(), cause);
        } catch (InterruptedException interrupted) {
            pending.cancel(true);
            throw interrupted;
        }
    }

    /** A body subscriber that refuses past {@code maxBytes} instead of buffering it. */
    static HttpResponse.BodySubscriber<String> limited(long maxBytes) {
        return new Limited(maxBytes);
    }

    private static final class Limited implements HttpResponse.BodySubscriber<String> {

        private final long maxBytes;
        private final CompletableFuture<String> result = new CompletableFuture<>();
        private final java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        private Flow.Subscription subscription;
        private long received;

        Limited(long maxBytes) {
            this.maxBytes = maxBytes;
        }

        @Override
        public CompletionStage<String> getBody() {
            return result;
        }

        @Override
        public void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            subscription.request(Long.MAX_VALUE);
        }

        @Override
        public void onNext(List<ByteBuffer> items) {
            if (result.isDone()) {
                return;
            }
            for (ByteBuffer item : items) {
                received += item.remaining();
                if (received > maxBytes) {
                    subscription.cancel();
                    result.completeExceptionally(new IOException("The response exceeds " + maxBytes + " bytes."));
                    return;
                }
                byte[] chunk = new byte[item.remaining()];
                item.get(chunk);
                buffer.write(chunk, 0, chunk.length);
            }
        }

        @Override
        public void onError(Throwable failure) {
            result.completeExceptionally(failure);
        }

        @Override
        public void onComplete() {
            result.complete(buffer.toString(StandardCharsets.UTF_8));
        }
    }
}
