package com.ebim.tms.integration.application;

import com.ebim.tms.shared.reference.CollectionTaskIntakePort;
import org.springframework.stereotype.Service;

/**
 * The collection-task half of the inbound API (V98, ADR-046): the ERP sends the debts a driver collects at a
 * stop without a delivery, and {@code planning}, which owns the tasks, records them through
 * {@link CollectionTaskIntakePort}. Attributed to the credential, never to a person.
 */
@Service
public class IntegrationCollectionTaskService {

    private final CollectionTaskIntakePort intake;

    public IntegrationCollectionTaskService(CollectionTaskIntakePort intake) {
        this.intake = intake;
    }

    public IntegrationOutcome<CollectionTaskResultV1> upsert(IntegrationPrincipal principal, CollectionTaskV1 task) {
        CollectionTaskIntakePort.Result result = intake.upsert(principal.companyScope(),
                new CollectionTaskIntakePort.Command(principal.id(), task.externalSource(), task.externalReference(),
                        task.destinationCode(), task.customerName(), task.documentType(), task.documentNumber(),
                        task.currency(), task.amount(), task.acceptedMethods(), task.dueDate(), task.collectFrom(),
                        task.notes(), Boolean.TRUE.equals(task.cancelled()), task.cancelReason()));
        CollectionTaskResultV1 body = new CollectionTaskResultV1(result.id(), result.outcome().name(), result.status(),
                result.tripId());
        int httpStatus = result.outcome() == CollectionTaskIntakePort.Outcome.CREATED ? 201 : 200;
        return IntegrationOutcome.single(body, httpStatus, result.id(), task.externalSource(),
                task.externalReference());
    }
}
