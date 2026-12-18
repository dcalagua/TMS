package com.ebim.tms.rates.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ebim.tms.rates.application.RateCardFilter;
import com.ebim.tms.rates.domain.RateCard;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/** The rate card store turns the service's page and order into Spring Data's, unchanged. */
class RateCardStoreAdapterTest {

    private final RateCardRepository repository = mock(RateCardRepository.class);
    private final RateCardStoreAdapter adapter = new RateCardStoreAdapter(repository);

    @Test
    void asksForThePageAndOrderItWasGivenAndReportsTheTotal() {
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(1, 20), 33));

        PageResponse<RateCard> page = adapter.findPage(UUID.randomUUID(),
                new RateCardFilter(null, null, null, null, null, null, null, null),
                List.of(new SortTerm("name", true)), 1, 20);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(any(Specification.class), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(1);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
        assertThat(pageable.getValue().getSort()).containsExactly(Sort.Order.desc("name"));
        assertThat(page.totalElements()).isEqualTo(33);
    }
}
