package com.ebim.tms.masterdata.domain;

import com.ebim.tms.shared.geocoding.GeoPrecision;
import com.ebim.tms.shared.geocoding.GeoSource;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/**
 * The canonical physical place (migration V14): an origin, a store, a customer delivery point,
 * a distribution centre, a plant or a hub. What it <em>is</em> is {@link LocationType}; what it
 * may <em>do</em> is the set of {@link LocationRole}s it holds.
 *
 * <p>This is the only physical-place record. {@code tms.origin} and {@code tms.destination}
 * were retired by V23, which repointed {@code route}, {@code route_stop},
 * {@code transport_order}, {@code planning_run} and {@code trip_stop} at this table. See
 * {@code docs/domain/LOCATIONS.md}.
 *
 * <p>One store holds both roles: it is the destination of the delivery and the origin of the
 * return, with one address, one pair of coordinates and one {@code active} flag.
 *
 * <p>{@code roles} is owned here: every mutation goes through {@link #replaceRoles}, which diffs
 * the incoming set against what is persisted and lets {@code orphanRemoval} delete the rest -
 * the same pattern {@link Frequency#replaceWeeklyRules} uses.
 */
@Entity
@Table(name = "location")
public class Location {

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

    @Enumerated(EnumType.STRING)
    @Column(name = "location_type", nullable = false)
    private LocationType type;

    @Column(name = "address")
    private String address;

    @Column(name = "address_reference")
    private String addressReference;

    @Column(name = "district")
    private String district;

    @Column(name = "province")
    private String province;

    @Column(name = "department")
    private String department;

    @Column(name = "country", nullable = false)
    private String country;

    @Column(name = "time_zone", nullable = false)
    private String timeZone;

    @Column(name = "latitude", precision = 9, scale = 6)
    private BigDecimal latitude;

    @Column(name = "longitude", precision = 9, scale = 6)
    private BigDecimal longitude;

    /**
     * Plain UUID rather than a JPA association: a zone is a filter dimension a location carries,
     * not a parent whose graph should be walked, and a lazy association here would put a proxy on
     * every row of every list page.
     */
    @Column(name = "zone_id")
    private UUID zoneId;

    @Column(name = "service_time_minutes", nullable = false)
    private int serviceTimeMinutes;

    /**
     * The radius, in metres, of a circle around this place (migration V43, ADR-011).
     *
     * <p>Null is <b>no geofence</b>, not a geofence of zero - the same distinction V22 drew for
     * capacity overrides. A circle of zero metres would be a geofence nothing can ever be inside,
     * which is a different statement from "this site does not use one".
     *
     * <p><b>ADR-007 still holds.</b> A position inside this circle informs a person and moves no
     * lifecycle. Nothing on {@code tms.trip_stop} is written from it, no transition is enabled by
     * it, and {@code actual_arrival_at} goes on being entered by whoever arrived.
     */
    @Column(name = "geofence_radius_m")
    private Integer geofenceRadiusM;

    /**
     * How the coordinates were obtained (migration V79), or null when not recorded - every point
     * older than V79. Kept in step with the coordinates by this class: a point that moves without
     * saying how becomes {@link GeoSource#MANUAL}, a point that is cleared loses its provenance.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "geo_source")
    private GeoSource geoSource;

    /** How fine a geocoded or field-captured point is (V79); null for a manual one. */
    @Enumerated(EnumType.STRING)
    @Column(name = "geo_precision")
    private GeoPrecision geoPrecision;

    /** When a geocoded point was applied (V79); null for every other source. */
    @Column(name = "geocoded_at")
    private OffsetDateTime geocodedAt;

    /**
     * Who receives at this place, how to reach them and what the driver must know on arrival
     * (migration V75): "ask for Rosa at the warehouse", "unload at the back gate, no trucks over 8
     * tonnes before 10:00". Shown to the carrier on the portal's stop. Office-maintained; the
     * integration API carries none of the three and leaves them as they are.
     */
    @Column(name = "contact_name")
    private String contactName;

    @Column(name = "contact_phone")
    private String contactPhone;

    @Column(name = "delivery_instructions")
    private String deliveryInstructions;

    /** Where the receiver gets customer notices by email (V86, ADR-032 addendum). Office-maintained. */
    @Column(name = "contact_email")
    private String contactEmail;

    @Column(name = "external_system")
    private String externalSystem;

    @Column(name = "external_reference")
    private String externalReference;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @OneToMany(mappedBy = "location", cascade = CascadeType.ALL, orphanRemoval = true)
    private Set<LocationRoleAssignment> roles = new LinkedHashSet<>();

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

    protected Location() {
        // JPA
    }

    public Location(UUID companyId, String code, String name, LocationType type, String address,
            String addressReference, String district, String province, String department, String country,
            String timeZone, BigDecimal latitude, BigDecimal longitude, UUID zoneId, int serviceTimeMinutes,
            String externalSystem, String externalReference, UUID actorId) {
        this.companyId = companyId;
        this.code = code;
        this.name = name;
        this.type = type;
        this.address = address;
        this.addressReference = addressReference;
        this.district = district;
        this.province = province;
        this.department = department;
        this.country = country;
        this.timeZone = timeZone;
        this.latitude = latitude;
        this.longitude = longitude;
        this.zoneId = zoneId;
        this.serviceTimeMinutes = serviceTimeMinutes;
        this.externalSystem = externalSystem;
        this.externalReference = externalReference;
        this.createdBy = actorId;
        this.updatedBy = actorId;
        if (hasCoordinates()) {
            this.geoSource = GeoSource.MANUAL;
        }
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

    public LocationType type() {
        return type;
    }

    public String address() {
        return address;
    }

    public String addressReference() {
        return addressReference;
    }

    public String district() {
        return district;
    }

    public String province() {
        return province;
    }

    public String department() {
        return department;
    }

    public String country() {
        return country;
    }

    public String timeZone() {
        return timeZone;
    }

    public BigDecimal latitude() {
        return latitude;
    }

    public BigDecimal longitude() {
        return longitude;
    }

    public UUID zoneId() {
        return zoneId;
    }

    /**
     * Sets or clears this place's circle (migration V43).
     *
     * <p>Its own method, and its own endpoint, rather than another parameter on the seventeen-place
     * constructor: a geofence is configured once by whoever set the site up, not edited every time
     * somebody corrects an address. Null clears it, which is how a site stops using one.
     */
    public void setGeofence(Integer radiusMetres, UUID actorId) {
        if (radiusMetres != null && (radiusMetres < 25 || radiusMetres > 20_000)) {
            // The same bounds ck_location_geofence_radius states, refused here with a sentence:
            // consumer GPS is not accurate below 25m, and a circle over 20km stops distinguishing
            // this site from the next town.
            throw new IllegalArgumentException("a geofence radius must be between 25 and 20000 metres");
        }
        this.geofenceRadiusM = radiusMetres;
        this.updatedBy = actorId;
    }

    public Integer geofenceRadiusM() {
        return geofenceRadiusM;
    }

    /**
     * Sets or clears who receives at this place and what the driver must know there (V75). Its own
     * method rather than three more parameters on the constructor and {@code applyChanges}, which
     * the CSV import and the integration intake share: neither carries these, and both must leave
     * them alone. Blank values are the caller's to turn into null.
     */
    public void setDeliveryContact(String contactName, String contactPhone, String deliveryInstructions,
            UUID actorId) {
        this.contactName = contactName;
        this.contactPhone = contactPhone;
        this.deliveryInstructions = deliveryInstructions;
        this.updatedBy = actorId;
    }

    /**
     * Sets or clears the receiver's email for customer notices (V86). Separate from
     * {@link #setDeliveryContact} for the same reason that one is separate from the constructor: the
     * integration intake carries none of it and must leave it alone.
     */
    public void setContactEmail(String contactEmail, UUID actorId) {
        this.contactEmail = contactEmail;
        this.updatedBy = actorId;
    }

    public String contactEmail() {
        return contactEmail;
    }

    public String contactName() {
        return contactName;
    }

    public String contactPhone() {
        return contactPhone;
    }

    public String deliveryInstructions() {
        return deliveryInstructions;
    }

    /** Whether this place has a circle at all. Coordinates are needed too - a radius around nothing is nothing. */
    public boolean hasGeofence() {
        return geofenceRadiusM != null && hasCoordinates();
    }

    public boolean hasCoordinates() {
        return latitude != null && longitude != null;
    }

    public int serviceTimeMinutes() {
        return serviceTimeMinutes;
    }

    public String externalSystem() {
        return externalSystem;
    }

    public String externalReference() {
        return externalReference;
    }

    public boolean active() {
        return active;
    }

    public OffsetDateTime createdAt() {
        return createdAt;
    }

    public OffsetDateTime updatedAt() {
        return updatedAt;
    }

    public UUID createdBy() {
        return createdBy;
    }

    public UUID updatedBy() {
        return updatedBy;
    }

    /** The roles as a value set, ordered by the enum's own declaration order for a stable API response. */
    public Set<LocationRole> roles() {
        Set<LocationRole> held = EnumSet.noneOf(LocationRole.class);
        roles.forEach(assignment -> held.add(assignment.role()));
        return held;
    }

    /**
     * The assignment rows themselves rather than their values. Package-private and used only by
     * {@code LocationModelTest}, which pins {@link #replaceRoles} as a diff: an unchanged role has
     * to keep its own row so its {@code created_at} keeps saying when the location first took it.
     */
    Set<LocationRoleAssignment> roleAssignments() {
        return Set.copyOf(roles);
    }

    public boolean hasRole(LocationRole role) {
        return roles.stream().anyMatch(assignment -> assignment.role() == role);
    }

    public void applyChanges(String code, String name, LocationType type, String address, String addressReference,
            String district, String province, String department, String country, String timeZone,
            BigDecimal latitude, BigDecimal longitude, UUID zoneId, int serviceTimeMinutes,
            String externalSystem, String externalReference, UUID actorId) {
        this.code = code;
        this.name = name;
        this.type = type;
        this.address = address;
        this.addressReference = addressReference;
        this.district = district;
        this.province = province;
        this.department = department;
        this.country = country;
        this.timeZone = timeZone;
        boolean moved = !sameCoordinate(this.latitude, latitude) || !sameCoordinate(this.longitude, longitude);
        this.latitude = latitude;
        this.longitude = longitude;
        if (moved) {
            // A point that moved without saying how was typed, clicked or sent (V79). The caller
            // that knows better - a chosen geocoder candidate - says so afterwards through
            // recordCoordinateProvenance. A cleared point has nothing left to describe.
            resetProvenanceForNewPoint();
        }
        this.zoneId = zoneId;
        this.serviceTimeMinutes = serviceTimeMinutes;
        this.externalSystem = externalSystem;
        this.externalReference = externalReference;
        this.updatedBy = actorId;
    }

    /**
     * Applies a geocoded point (V79): the coordinates, {@link GeoSource#GEOCODED}, the match's
     * precision and when. The one write path the geocoding endpoints use.
     */
    public void applyGeocodedPoint(BigDecimal latitude, BigDecimal longitude, GeoPrecision precision,
            OffsetDateTime at, UUID actorId) {
        if (latitude == null || longitude == null || precision == null || at == null) {
            throw new IllegalArgumentException("a geocoded point needs both coordinates, a precision and a time");
        }
        this.latitude = latitude;
        this.longitude = longitude;
        this.geoSource = GeoSource.GEOCODED;
        this.geoPrecision = precision;
        this.geocodedAt = at;
        this.updatedBy = actorId;
    }

    /**
     * Says how the current point was obtained, when the caller knows (V79). Ignored when the
     * location has no point - provenance of nothing is nothing - and when {@code source} is null.
     * {@link GeoSource#MANUAL} carries no precision; {@code geocodedAt} belongs to a geocoded point.
     */
    public void recordCoordinateProvenance(GeoSource source, GeoPrecision precision, OffsetDateTime at) {
        if (source == null || !hasCoordinates()) {
            return;
        }
        this.geoSource = source;
        this.geoPrecision = source == GeoSource.MANUAL ? null : precision;
        this.geocodedAt = source == GeoSource.GEOCODED ? at : null;
    }

    private void resetProvenanceForNewPoint() {
        this.geoSource = hasCoordinates() ? GeoSource.MANUAL : null;
        this.geoPrecision = null;
        this.geocodedAt = null;
    }

    /** Scale-insensitive: -12.0463 and -12.046300 are the same latitude. */
    private static boolean sameCoordinate(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    public GeoSource geoSource() {
        return geoSource;
    }

    public GeoPrecision geoPrecision() {
        return geoPrecision;
    }

    public OffsetDateTime geocodedAt() {
        return geocodedAt;
    }

    /**
     * Diffs the requested roles against the persisted ones: roles already held are left alone
     * (so their {@code created_at} keeps saying when the location first took that role), new
     * ones are added, and the rest are removed through {@code orphanRemoval}.
     */
    public void replaceRoles(Collection<LocationRole> requested) {
        // Built by addAll rather than EnumSet.copyOf, which throws on an empty non-EnumSet.
        Set<LocationRole> target = EnumSet.noneOf(LocationRole.class);
        target.addAll(requested);
        roles.removeIf(assignment -> !target.contains(assignment.role()));
        Set<LocationRole> held = roles();
        for (LocationRole role : target) {
            if (!held.contains(role)) {
                roles.add(new LocationRoleAssignment(this, role));
            }
        }
    }

    public void activate(UUID actorId) {
        this.active = true;
        this.updatedBy = actorId;
    }

    public void deactivate(UUID actorId) {
        this.active = false;
        this.updatedBy = actorId;
    }
}
