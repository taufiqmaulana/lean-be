package dev.mcoder.base.group;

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

@Entity
@Table(name = "app_group")
public class AppGroup extends AuditedEntity {

    @Column(nullable = false, unique = true)
    public String name;
    public String description;
    @ManyToOne(fetch = FetchType.LAZY)
    @JsonIgnore
    public AppGroup parentGroup;

    @JsonProperty("parentGroupId")
    public UUID parentGroupId() {
        return parentGroup == null ? null : parentGroup.id;
    }

    @JsonProperty("parentGroupName")
    public String parentGroupName() {
        return parentGroup == null ? null : parentGroup.name;
    }

    public boolean isDescendantOf(AppGroup ancestor) {
        for (var g = this; g != null; g = g.parentGroup) {
            if (g == ancestor) return true;
        }
        return false;
    }

    public static boolean hasChildren(AppGroup group) {
        return count("parentGroup", group) > 0;
    }

    public static boolean nameTaken(String name, UUID exceptId) {
        return count("lower(name) = lower(?1) and id <> ?2", name, exceptId == null ? new UUID(0, 0) : exceptId) > 0;
    }

    public static List<AppGroup> findAllById(Collection<UUID> ids) {
        return ids == null || ids.isEmpty() ? List.of() : list("id in ?1", ids);
    }
}
