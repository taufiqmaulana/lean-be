package dev.mcoder.lean.role;

import dev.mcoder.lean.common.PageResult;
import dev.mcoder.lean.common.Where;
import dev.mcoder.lean.permission.AppPermission;
import jakarta.annotation.security.RolesAllowed;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.RestQuery;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Path("/roles")
@RolesAllowed("/roles")
public class RoleResource {

    private static final Set<String> SORTABLE = Set.of("name", "description", "createdDate", "updatedDate");

    record SaveRole(UUID id, String name, String description, Set<UUID> permissionIds) {
        SaveRole {
            if (name == null || name.isBlank()) throw new IllegalArgumentException("Name is required.");
        }
    }

    @GET
    public PageResult<AppRole> page(
            @RestQuery @DefaultValue("0") int page,
            @RestQuery @DefaultValue("50") int size,
            @RestQuery String sort,
            @RestQuery String name,
            @RestQuery String description) {
        var where = new Where().contains(name, "name").contains(description, "description");
        var query = AppRole.<AppRole>find(where.query(), PageResult.sort(sort, "name", SORTABLE), where.params());
        return PageResult.of(query, page, size);
    }

    @GET
    @Path("/{id}")
    public AppRole get(UUID id) {
        return AppRole.<AppRole>findByIdOptional(id).orElseThrow(NotFoundException::new);
    }

    @POST
    @Transactional
    public AppRole save(SaveRole req) {
        var role = req.id() == null ? new AppRole() : get(req.id());
        if (AppRole.nameTaken(req.name().trim(), req.id())) {
            throw new ClientErrorException("Role " + req.name() + " already exists.", Response.Status.CONFLICT);
        }
        role.name = req.name().trim();
        role.description = req.description();
        role.permissions = new HashSet<>(AppPermission.findAllById(req.permissionIds()));
        role.persist();
        return role;
    }

    @DELETE
    @Path("/{id}")
    @Transactional
    public void delete(UUID id) {
        var role = get(id);
        // Assignments live in the users' join table, which JPQL cannot address
        AppRole.getEntityManager()
                .createNativeQuery("delete from app_user_role where role_id = ?1")
                .setParameter(1, id)
                .executeUpdate();
        role.delete();
    }
}
