package dev.mcoder.base.permission;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import dev.mcoder.base.common.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * A menu entry and the right to use it. Parents group children in the menu; a leaf's
 * `path` is both the page URL and the role checked by its API.
 */
@Entity
@Table(name = "app_permission")
public class AppPermission extends AuditedEntity {

    @Column(nullable = false)
    public String name;
    public int position;
    @ManyToOne(fetch = FetchType.LAZY)
    @JsonIgnore
    public AppPermission parent;
    public String icon;
    @Column(unique = true)
    public String path;

    @JsonProperty("parentId")
    public UUID parentId() {
        return parent == null ? null : parent.id;
    }

    public boolean isDescendantOf(AppPermission ancestor) {
        for (var p = this; p != null; p = p.parent) {
            if (p == ancestor) return true;
        }
        return false;
    }

    public static boolean hasChildren(AppPermission permission) {
        return count("parent", permission) > 0;
    }

    public static boolean pathTaken(String path, UUID exceptId) {
        return count("path = ?1 and id <> ?2", path, exceptId == null ? new UUID(0, 0) : exceptId) > 0;
    }

    public static List<AppPermission> findAllById(Collection<UUID> ids) {
        return ids == null || ids.isEmpty() ? List.of() : list("id in ?1", ids);
    }
}
