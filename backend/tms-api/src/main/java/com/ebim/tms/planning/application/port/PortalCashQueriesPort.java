package com.ebim.tms.planning.application.port;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The carrier portal's cash summary reads (ADR-046). Implemented in {@code infrastructure} over JDBC. */
public interface PortalCashQueriesPort {

    List<UUID> tripsOfDay(UUID companyId, UUID carrierId, UUID driverId, LocalDate day, String timeZone);
}
