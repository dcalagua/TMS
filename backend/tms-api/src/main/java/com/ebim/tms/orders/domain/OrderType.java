package com.ebim.tms.orders.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/**
 * An order document type as the company's ERP knows it - PV sales order, TR transfer, DV return
 * (V94, ADR-042). Its prefix formats the TMS number of every order that names it; the digits stay
 * the installation-wide sequence, so two types never collide.
 */
@Entity
@Table(name = "order_type")
public class OrderType {

    @Id
    @GeneratedValue
    @UuidGenerator
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "company_id", updatable = false, nullable = false)
    private UUID companyId;

    @Column(name = "code", nullable = false)
    private String code;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "number_prefix", nullable = false)
    private String numberPrefix;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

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

    protected OrderType() {
        // JPA
    }

    public OrderType(UUID companyId, String code, String name, String numberPrefix, boolean active, UUID actorId) {
        this.companyId = companyId;
        this.code = code;
        this.name = name;
        this.numberPrefix = numberPrefix;
        this.active = active;
        this.createdBy = actorId;
        this.updatedBy = actorId;
    }

    public UUID id() {
        return id;
    }

    public UUID companyId() {
        return companyId;
    }

    public String code() {
        return code;
    }

    public String name() {
        return name;
    }

    public String numberPrefix() {
        return numberPrefix;
    }

    public boolean active() {
        return active;
    }

    public long version() {
        return version;
    }

    public OffsetDateTime createdAt() {
        return createdAt;
    }

    public OffsetDateTime updatedAt() {
        return updatedAt;
    }

    public void applyChanges(String code, String name, String numberPrefix, boolean active, UUID actorId) {
        this.code = code;
        this.name = name;
        this.numberPrefix = numberPrefix;
        this.active = active;
        this.updatedBy = actorId;
    }
}
