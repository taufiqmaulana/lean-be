package dev.mcoder.lean.group;

import dev.mcoder.lean.common.PageResult;
import dev.mcoder.lean.common.Where;
import jakarta.annotation.security.RolesAllowed;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.RestQuery;
import java.util.Set;
import java.util.UUID;

@Path("/groups")
@RolesAllowed("/groups")
public class GroupResource {

    private static final Set<String> SORTABLE = Set.of("name", "description", "createdDate", "updatedDate");

    record SaveGroup(UUID id, String name, String description, UUID parentGroupId) {
        SaveGroup {
            if (name == null || name.isBlank()) throw new IllegalArgumentException("Name is required.");
        }
    }

    @GET
    public PageResult<AppGroup> page(
            @RestQuery @DefaultValue("0") int page,
            @RestQuery @DefaultValue("50") int size,
            @RestQuery String sort,
            @RestQuery String name,
            @RestQuery String description) {
        var where = new Where().contains(name, "name").contains(description, "description");
        var query = AppGroup.<AppGroup>find(where.query(), PageResult.sort(sort, "name", SORTABLE), where.params());
        return PageResult.of(query, page, size);
    }

    @GET
    @Path("/{id}")
    public AppGroup get(UUID id) {
        return AppGroup.<AppGroup>findByIdOptional(id).orElseThrow(NotFoundException::new);
    }

    @POST
    @Transactional
    public AppGroup save(SaveGroup req) {
        var group = req.id() == null ? new AppGroup() : get(req.id());
        if (AppGroup.nameTaken(req.name().trim(), req.id())) {
            throw new ClientErrorException("Group " + req.name() + " already exists.", Response.Status.CONFLICT);
        }
        var parent = req.parentGroupId() == null ? null : get(req.parentGroupId());
        if (parent != null && parent.isDescendantOf(group)) {
            throw new BadRequestException("A group cannot be placed under itself.");
        }
        group.name = req.name().trim();
        group.description = req.description();
        group.parentGroup = parent;
        group.persist();
        return group;
    }

    @DELETE
    @Path("/{id}")
    @Transactional
    public void delete(UUID id) {
        var group = get(id);
        if (AppGroup.hasChildren(group)) {
            throw new ClientErrorException("Delete or move its subgroups first.", Response.Status.CONFLICT);
        }
        // Memberships live in the users' join table, which JPQL cannot address
        AppGroup.getEntityManager()
                .createNativeQuery("delete from app_user_group where group_id = ?1")
                .setParameter(1, id)
                .executeUpdate();
        group.delete();
    }
}
