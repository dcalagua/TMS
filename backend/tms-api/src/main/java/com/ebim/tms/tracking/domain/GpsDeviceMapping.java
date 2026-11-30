package com.ebim.tms.tracking.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/**
 * A vendor device and the TMS vehicle it rides in, for one GPS connection (V85).
 *
 * <p>{@code vehicleId} null is a device the generic webhook has reported and nobody has mapped yet:
 * it is listed so an administrator can map it, and its positions are dropped until then.
 */
@Entity
@Table(name = "gps_device_mapping")
public class GpsDeviceMapping {

    @Id
    @GeneratedValue
    @UuidGenerator
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "company_id", updatable = false, nullable = false)
    private UUID companyId;

    @Column(name = "connection_id", updatable = false, nullable = false)
    private UUID connectionId;

    @Column(name = "external_device_id", updatable = false, nullable = false)
    private String externalDeviceId;

    @Column(name = "external_device_name")
    private String externalDeviceName;

    @Column(name = "vehicle_id")
    private UUID vehicleId;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false, nullable = false)
    private OffsetDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "updated_by")
    private UUID updatedBy;

    protected GpsDeviceMapping() {
        // JPA
    }

    public GpsDeviceMapping(UUID companyId, UUID connectionId, String externalDeviceId, String externalDeviceName,
            UUID vehicleId, UUID actorId) {
        this.companyId = companyId;
        this.connectionId = connectionId;
        this.externalDeviceId = externalDeviceId;
        this.externalDeviceName = externalDeviceName;
        this.vehicleId = vehicleId;
        this.createdBy = actorId;
        this.updatedBy = actorId;
    }

    public void assign(String externalDeviceName, UUID vehicleId, UUID actorId) {
        if (externalDeviceName != null) {
            this.externalDeviceName = externalDeviceName;
        }
        this.vehicleId = vehicleId;
        this.updatedBy = actorId;
    }

    public UUID id() {
        return id;
    }

    public UUID companyId() {
        return companyId;
    }

    public UUID connectionId() {
        return connectionId;
    }

    public String externalDeviceId() {
        return externalDeviceId;
    }

    public String externalDeviceName() {
        return externalDeviceName;
    }

    public UUID vehicleId() {
        return vehicleId;
    }

    public OffsetDateTime createdAt() {
        return createdAt;
    }
}
