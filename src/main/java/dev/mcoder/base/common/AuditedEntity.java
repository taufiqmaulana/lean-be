package dev.mcoder.base.common;

import io.quarkus.arc.Arc;
import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.persistence.Column;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import java.time.Instant;
import java.util.UUID;

/** UUID id plus who/when created and last updated, filled in on every write. */
@MappedSuperclass
public abstract class AuditedEntity extends PanacheEntityBase {

    @Id
    @GeneratedValue
    public UUID id;

    @Column(updatable = false)
    public Instant createdDate;
    @Column(updatable = false)
    public String createdBy;
    public Instant updatedDate;
    public String updatedBy;

    @PrePersist
    void onCreate() {
        createdDate = Instant.now();
        // Login creates a session before anyone is signed in, so it names the user itself
        if (createdBy == null) createdBy = currentUsername();
        updatedDate = createdDate;
        updatedBy = createdBy;
    }

    @PreUpdate
    void onUpdate() {
        updatedDate = Instant.now();
        updatedBy = currentUsername();
    }

    // Entity callbacks can't take injection; startup seeding runs with no request at all
    private static String currentUsername() {
        if (!Arc.container().requestContext().isActive()) return "system";
        var identity = Arc.container().instance(SecurityIdentity.class).get();
        return identity.isAnonymous() ? "system" : identity.getPrincipal().getName();
    }
}
