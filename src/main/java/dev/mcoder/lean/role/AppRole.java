package dev.mcoder.lean.role;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import dev.mcoder.lean.common.AuditedEntity;
import dev.mcoder.lean.permission.AppPermission;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "app_role")
public class AppRole extends AuditedEntity {

    @Column(nullable = false, unique = true)
    public String name;
    public String description;

    @ManyToMany
    @JoinTable(name = "app_role_permission",
            joinColumns = @JoinColumn(name = "role_id"),
            inverseJoinColumns = @JoinColumn(name = "permission_id"))
    @JsonIgnore
    public Set<AppPermission> permissions = new HashSet<>();

    @JsonProperty("permissionIds")
    public List<UUID> permissionIds() {
        return permissions.stream().map(p -> p.id).toList();
    }

    public static boolean nameTaken(String name, UUID exceptId) {
        return count("lower(name) = lower(?1) and id <> ?2", name, exceptId == null ? new UUID(0, 0) : exceptId) > 0;
    }

    public static List<AppRole> findAllById(Collection<UUID> ids) {
        return ids == null || ids.isEmpty() ? List.of() : list("id in ?1", ids);
    }
}
