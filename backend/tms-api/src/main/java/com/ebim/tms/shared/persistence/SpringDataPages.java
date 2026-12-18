package com.ebim.tms.shared.persistence;

import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/**
 * The translation between a store port's page ({@code page}, {@code size}, an order of
 * {@link SortTerm}s, a {@link PageResponse}) and Spring Data's ({@link PageRequest}, {@link Sort},
 * {@link Page}). For the {@code infrastructure} adapters only: the application decides the order and
 * never sees Spring Data's types (ADR-048, J-02).
 */
public final class SpringDataPages {

    private SpringDataPages() {
    }

    /** The page asked for, sorted by the terms in the order given. */
    public static PageRequest request(int page, int size, List<SortTerm> order) {
        return PageRequest.of(page, size, sort(order));
    }

    public static Sort sort(List<SortTerm> order) {
        return Sort.by(order.stream()
                .map(term -> term.descending() ? Sort.Order.desc(term.property()) : Sort.Order.asc(term.property()))
                .toList());
    }

    /** What was found, as the page that was asked for, with the store's total. */
    public static <T> PageResponse<T> response(Page<T> found, int page, int size) {
        return new PageResponse<>(found.getContent(), page, size, found.getTotalElements());
    }
}
