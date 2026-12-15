package dev.mcoder.lean.user;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import dev.mcoder.lean.common.AuditedEntity;
import dev.mcoder.lean.group.AppGroup;
import dev.mcoder.lean.permission.AppPermission;
import dev.mcoder.lean.role.AppRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Entity
@Table(name = "app_user")
public class AppUser extends AuditedEntity {

    @Column(nullable = false, unique = true)
    public String username;
    @Column(nullable = false)
    public String name;
    @Column(unique = true)
    public String email;
    public String position;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public Status status = Status.ACTIVE;
    @JsonIgnore
    public String passwordHash;

    @ManyToMany
    @JoinTable(name = "app_user_role",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id"))
    @JsonIgnore
    public Set<AppRole> roles = new HashSet<>();

    @ManyToMany
    @JoinTable(name = "app_user_group",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "group_id"))
    @JsonIgnore
    public Set<AppGroup> groups = new HashSet<>();

    public enum Status { ACTIVE, INACTIVE }

    public record Ref(UUID id, String name) {}

    @JsonProperty("roles")
    public List<Ref> roleRefs() {
        return roles.stream().map(r -> new Ref(r.id, r.name)).sorted(Comparator.comparing(Ref::name)).toList();
    }

    @JsonProperty("groups")
    public List<Ref> groupRefs() {
        return groups.stream().map(g -> new Ref(g.id, g.name)).sorted(Comparator.comparing(Ref::name)).toList();
    }

    /** Permissions granted through roles, plus their parents so the menu tree stays whole. */
    public List<AppPermission> menu() {
        var result = new HashSet<AppPermission>();
        for (var role : roles) {
            for (var permission : role.permissions) {
                for (var p = permission; p != null; p = p.parent) result.add(p);
            }
        }
        return result.stream().sorted(Comparator.comparingInt((AppPermission p) -> p.position)
                .thenComparing(p -> p.name)).toList();
    }

    /** Granted paths double as security roles: a page's API checks its own path. */
    public Set<String> grantedPaths() {
        return roles.stream()
                .flatMap(r -> r.permissions.stream())
                .map(p -> p.path)
                .filter(path -> path != null)
                .collect(Collectors.toSet());
    }

    public static Optional<AppUser> findByLogin(String login) {
        return find("lower(username) = lower(?1) or lower(email) = lower(?1)", login.trim()).firstResultOptional();
    }

    public static boolean usernameTaken(String username, UUID exceptId) {
        return count("lower(username) = lower(?1) and id <> ?2", username, orNone(exceptId)) > 0;
    }

    public static boolean emailTaken(String email, UUID exceptId) {
        return count("lower(email) = lower(?1) and id <> ?2", email, orNone(exceptId)) > 0;
    }

    private static UUID orNone(UUID id) {
        return id == null ? new UUID(0, 0) : id;
    }
}
