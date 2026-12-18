package com.ebim.tms.audit.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ebim.tms.audit.application.AuditFilter;
import com.ebim.tms.audit.domain.AuditEvent;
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

/** The audit store turns the service's page and order into Spring Data's, unchanged. */
class AuditEventStoreAdapterTest {

    private final AuditEventRepository repository = mock(AuditEventRepository.class);
    private final AuditEventStoreAdapter adapter = new AuditEventStoreAdapter(repository);

    @Test
    void asksForThePageAndOrderItWasGivenAndReportsTheTotal() {
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(2, 10), 57));

        PageResponse<AuditEvent> page = adapter.findPage(UUID.randomUUID(), AuditFilter.none(),
                List.of(new SortTerm("action", false), new SortTerm("id", true)), 2, 10);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(any(Specification.class), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(2);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(10);
        assertThat(pageable.getValue().getSort()).containsExactly(Sort.Order.asc("action"), Sort.Order.desc("id"));
        assertThat(page.page()).isEqualTo(2);
        assertThat(page.size()).isEqualTo(10);
        assertThat(page.totalElements()).isEqualTo(57);
    }
}
