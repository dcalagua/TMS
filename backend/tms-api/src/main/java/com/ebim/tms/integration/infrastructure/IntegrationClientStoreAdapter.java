package com.ebim.tms.integration.infrastructure;

import com.ebim.tms.integration.application.port.IntegrationClientStorePort;
import com.ebim.tms.integration.domain.IntegrationClient;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link IntegrationClientStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class IntegrationClientStoreAdapter implements IntegrationClientStorePort {

    private final IntegrationClientRepository clients;

    public IntegrationClientStoreAdapter(IntegrationClientRepository clients) {
        this.clients = clients;
    }

    @Override
    public Optional<IntegrationClient> findByClientId(String clientId) {
        return clients.findByClientId(clientId);
    }

    @Override
    public Optional<IntegrationClient> findByIdAndCompanyId(UUID id, UUID companyId) {
        return clients.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public boolean existsByCompanyIdAndName(UUID companyId, String name) {
        return clients.existsByCompanyIdAndName(companyId, name);
    }

    @Override
    public boolean existsByCompanyIdAndNameAndIdNot(UUID companyId, String name, UUID id) {
        return clients.existsByCompanyIdAndNameAndIdNot(companyId, name, id);
    }

    @Override
    public IntegrationClient saveAndFlush(IntegrationClient client) {
        return clients.saveAndFlush(client);
    }

    @Override
    public PageResponse<IntegrationClient> findPage(UUID companyId, List<SortTerm> order, int page, int size) {
        return SpringDataPages.response(
                clients.findByCompanyId(companyId, SpringDataPages.request(page, size, order)), page, size);
    }
}
