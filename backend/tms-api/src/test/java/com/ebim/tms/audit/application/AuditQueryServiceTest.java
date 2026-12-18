package com.ebim.tms.audit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ebim.tms.audit.application.port.AuditEventStorePort;
import com.ebim.tms.audit.domain.AuditEvent;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.security.CompanyScope;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

/**
 * The read side of the audit trail: what a compliance screen is allowed to ask for, what it gets
 * back, and - the part worth a suite of its own - what it can never be talked into.
 *
 * <p>No database. The store is a mock, so the tenancy assertions check what leaves the service
 * (which company it asked for, what page and order) rather than the rows a query would return; the
 * query itself is covered by the Testcontainers suite, which is skipped where Docker is unavailable,
 * and the translation into Spring Data by {@code AuditEventStoreAdapterTest}. That split is the
 * point: "the company predicate was applied" is provable without a database and is the assertion
 * that matters most.
 */
class AuditQueryServiceTest {

    private static final UUID COMPANY = id("company");
    private static final UUID OTHER_COMPANY = id("other-company");
    private static final OffsetDateTime NOW = OffsetDateTime.of(2026, 8, 21, 9, 0, 0, 0, ZoneOffset.UTC);

    private AuditEventStorePort store;
    private AuditQueryService service;

    @BeforeEach
    void setUp() {
        store = mock(AuditEventStorePort.class);
        // A real mapper: half of what this service does on the way out is parse stored metadata,
        // and a stubbed parser would test nothing.
        service = new AuditQueryService(store, JsonMapper.builder().build());
        when(store.findPage(any(), any(), anyList(), anyInt(), anyInt()))
                .thenReturn(new PageResponse<>(List.of(), 0, PageQuery.DEFAULT_SIZE, 0));
    }

    private static UUID id(String label) {
        return UUID.nameUUIDFromBytes(label.getBytes(StandardCharsets.UTF_8));
    }

    private static CompanyScope scope(UUID companyId) {
        return new CompanyScope(companyId, "CO", "Company", "America/Lima",
                id("organization"), "ORG", "Organization", Set.of());
    }

    private static AuditEvent event(String metadata) {
        return new AuditEvent(COMPANY, id("actor"), "ana@ebim.test", null, AuditAggregateType.TRIP,
                id("trip"), AuditAction.CREATE, "corr-1", metadata);
    }

    private void returns(AuditEvent... events) {
        when(store.findPage(any(), any(), anyList(), anyInt(), anyInt()))
                .thenReturn(new PageResponse<>(List.of(events), 0, PageQuery.DEFAULT_SIZE, events.length));
    }

    private List<SortTerm> capturedOrder() {
        ArgumentCaptor<List<SortTerm>> order = ArgumentCaptor.captor();
        verify(store).findPage(any(), any(), order.capture(), anyInt(), anyInt());
        return order.getValue();
    }

    private int capturedSize() {
        ArgumentCaptor<Integer> size = ArgumentCaptor.forClass(Integer.class);
        verify(store).findPage(any(), any(), anyList(), anyInt(), size.capture());
        return size.getValue();
    }

    // --- tenancy ------------------------------------------------------------------------------

    @Nested
    @DisplayName("the company is the caller's, never the request's")
    class Tenancy {

        @Test
        @DisplayName("a filter cannot name a company: there is no field for one")
        void filterHasNoCompanyField() {
            // Asserted structurally rather than behaviourally, because the protection is
            // structural: if somebody adds `companyId` to AuditFilter, that is the moment the
            // tenant becomes something a caller can send, and this test is what says so.
            assertThat(AuditFilter.class.getRecordComponents())
                    .extracting(java.lang.reflect.RecordComponent::getName)
                    .doesNotContain("companyId", "company", "tenantId");
        }

        @Test
        @DisplayName("each query is asked for the scope's company")
        void queriesTheScopesCompany() {
            service.list(scope(COMPANY), AuditFilter.none(), PageQuery.unpaged());
            service.list(scope(OTHER_COMPANY), AuditFilter.none(), PageQuery.unpaged());

            ArgumentCaptor<UUID> companies = ArgumentCaptor.forClass(UUID.class);
            verify(store, times(2)).findPage(companies.capture(), any(), anyList(), anyInt(), anyInt());
            assertThat(companies.getAllValues()).containsExactly(COMPANY, OTHER_COMPANY);
        }
    }

    // --- ordering and paging -------------------------------------------------------------------

    @Nested
    @DisplayName("what a page looks like")
    class Paging {

        @Test
        @DisplayName("newest first by default, with a tie-breaker so paging is stable")
        void defaultsToNewestFirst() {
            service.list(scope(COMPANY), AuditFilter.none(), PageQuery.unpaged());

            assertThat(capturedOrder())
                    .containsExactly(new SortTerm("occurredAt", true), new SortTerm("id", true));
        }

        @Test
        @DisplayName("an explicit sort still ends with the tie-breaker")
        void keepsTheTieBreakerUnderAnExplicitSort() {
            service.list(scope(COMPANY), AuditFilter.none(), new PageQuery(0, 25, "action,asc"));

            assertThat(capturedOrder())
                    .containsExactly(new SortTerm("action", false), new SortTerm("id", true));
        }

        @Test
        @DisplayName("a sort over a column the trail is not indexed on is refused, not ignored")
        void refusesAnUnknownSort() {
            assertThatExceptionOfType(InvalidRequestException.class).isThrownBy(() ->
                    service.list(scope(COMPANY), AuditFilter.none(), new PageQuery(0, 25, "metadata,asc")));
        }

        @Test
        @DisplayName("the page size is the server's, however large the request was")
        void clampsThePageSize() {
            service.list(scope(COMPANY), AuditFilter.none(), new PageQuery(0, 10_000, null));

            assertThat(capturedSize()).isEqualTo(PageQuery.MAX_SIZE);
        }

        @Test
        @DisplayName("the total is the store's count, not the page's length")
        void reportsTheRealTotal() {
            when(store.findPage(any(), any(), anyList(), anyInt(), anyInt()))
                    .thenReturn(new PageResponse<>(List.of(event(null)), 0, PageQuery.DEFAULT_SIZE, 4_231));

            PageResponse<AuditEventView> response =
                    service.list(scope(COMPANY), AuditFilter.none(), PageQuery.unpaged());

            assertThat(response.content()).hasSize(1);
            assertThat(response.totalElements()).isEqualTo(4_231);
        }
    }

    // --- filters --------------------------------------------------------------------------------

    @Nested
    @DisplayName("filters")
    class Filters {

        @Test
        @DisplayName("a window that ends before it starts is refused, not answered with nothing")
        void refusesAnInvertedRange() {
            AuditFilter inverted = new AuditFilter(null, null, null, null, NOW, NOW.minusDays(1), null);

            assertThatExceptionOfType(InvalidRequestException.class)
                    .isThrownBy(() -> service.list(scope(COMPANY), inverted, PageQuery.unpaged()))
                    .withMessageContaining("'to' must not be earlier than 'from'");
        }

        @Test
        @DisplayName("a window with only one bound is accepted")
        void acceptsAnOpenEndedRange() {
            service.list(scope(COMPANY), new AuditFilter(null, null, null, null, NOW, null, null),
                    PageQuery.unpaged());
            service.list(scope(COMPANY), new AuditFilter(null, null, null, null, null, NOW, null),
                    PageQuery.unpaged());

            verify(store, times(2)).findPage(any(), any(), anyList(), anyInt(), anyInt());
        }

        @Test
        @DisplayName("the same instant at both ends is a valid window")
        void acceptsAZeroWidthRange() {
            service.list(scope(COMPANY), new AuditFilter(null, null, null, null, NOW, NOW, null),
                    PageQuery.unpaged());

            verify(store).findPage(any(), any(), anyList(), anyInt(), anyInt());
        }
    }

    // --- what an entry looks like on the way out --------------------------------------------------

    @Nested
    @DisplayName("rendering an entry")
    class Rendering {

        @Test
        @DisplayName("metadata is handed over as data, not as a string for the client to parse")
        void parsesMetadata() {
            returns(event("{\"shipmentNumber\":\"SH-00000042\",\"reason\":\"customer refused\"}"));

            AuditEventView view = service.list(scope(COMPANY), AuditFilter.none(), PageQuery.unpaged())
                    .content()
                    .getFirst();

            assertThat(view.metadata())
                    .containsEntry("shipmentNumber", "SH-00000042")
                    .containsEntry("reason", "customer refused");
            assertThat(view.action()).isEqualTo(AuditAction.CREATE);
            assertThat(view.actorEmail()).isEqualTo("ana@ebim.test");
            assertThat(view.correlationId()).isEqualTo("corr-1");
        }

        @Test
        @DisplayName("an entry whose metadata was truncated is still served, without it")
        void degradesOnUnreadableMetadata() {
            // What AuditEventRecorder's 4000-character cap produces. The action still happened,
            // and dropping the row would lose the trail to protect its footnote.
            returns(event("{\"shipmentNumber\":\"SH-000000"));

            AuditEventView view = service.list(scope(COMPANY), AuditFilter.none(), PageQuery.unpaged())
                    .content()
                    .getFirst();

            assertThat(view.metadata()).isEmpty();
            assertThat(view.action()).isEqualTo(AuditAction.CREATE);
        }

        @Test
        @DisplayName("an entry with no metadata at all is an empty map, never a null")
        void hasNoNullMetadata() {
            returns(event(null));

            assertThat(service.list(scope(COMPANY), AuditFilter.none(), PageQuery.unpaged())
                    .content()
                    .getFirst()
                    .metadata())
                    .isEmpty();
        }
    }

    // --- what this service does not offer ----------------------------------------------------------

    @Test
    @DisplayName("there is no way to write, correct or delete an entry through this service")
    void isReadOnly() {
        // The trail is evidence. A method here that could change it would make it evidence of
        // nothing, and the database agrees: migration V22 revokes UPDATE and DELETE from tms_app.
        assertThat(AuditQueryService.class.getDeclaredMethods())
                .filteredOn(method -> java.lang.reflect.Modifier.isPublic(method.getModifiers()))
                .extracting(java.lang.reflect.Method::getName)
                .containsExactly("list");
    }
}
