package com.ebim.tms.orders.application.port;

import com.ebim.tms.orders.domain.OrderImportBatch;

/**
 * Where order import batches are kept ({@code tms.order_import_batch}). Implemented in
 * {@code infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface OrderImportBatchStorePort {

    OrderImportBatch save(OrderImportBatch entity);
}
