package dev.mcoder.base.permission;

import dev.mcoder.base.common.PageResult;
import dev.mcoder.base.common.Where;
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

@Path("/permissions")
@RolesAllowed("/permissions")
public class PermissionResource {

    private static final Set<String> SORTABLE = Set.of("name", "position", "path");

    record SavePermission(UUID id, String name, Integer position, UUID parentId, String icon, String path) {
        SavePermission {
            if (name == null || name.isBlank()) throw new IllegalArgumentException("Name is required.");
            if (position == null) position = 0;
            if (path != null && path.isBlank()) path = null;
            if (path != null && !path.startsWith("/")) throw new IllegalArgumentException("Path must start with /.");
        }
    }

    @GET
    public PageResult<AppPermission> page(
            @RestQuery @DefaultValue("0") int page,
            @RestQuery @DefaultValue("50") int size,
            @RestQuery String sort,
            @RestQuery String name,
            @RestQuery String path) {
        var where = new Where().contains(name, "name").contains(path, "path");
        var query = AppPermission.<AppPermission>find(where.query(), PageResult.sort(sort, "position", SORTABLE), where.params());
        return PageResult.of(query, page, size);
    }

    @GET
    @Path("/{id}")
    public AppPermission get(UUID id) {
        return AppPermission.<AppPermission>findByIdOptional(id).orElseThrow(NotFoundException::new);
    }

    @POST
    @Transactional
    public AppPermission save(SavePermission req) {
        var permission = req.id() == null ? new AppPermission() : get(req.id());
        if (req.path() != null && AppPermission.pathTaken(req.path(), req.id())) {
            throw new ClientErrorException("Path " + req.path() + " is already used.", Response.Status.CONFLICT);
        }
        var parent = req.parentId() == null ? null : get(req.parentId());
        if (parent != null && parent.isDescendantOf(permission)) {
            throw new BadRequestException("A permission cannot be placed under itself.");
        }
        permission.name = req.name().trim();
        permission.position = req.position();
        permission.parent = parent;
        permission.icon = req.icon();
        permission.path = req.path();
        permission.persist();
        return permission;
    }

    @DELETE
    @Path("/{id}")
    @Transactional
    public void delete(UUID id) {
        var permission = get(id);
        if (AppPermission.hasChildren(permission)) {
            throw new ClientErrorException("Delete or move its children first.", Response.Status.CONFLICT);
        }
        // Grants live in the roles' join table, which JPQL cannot address
        AppPermission.getEntityManager()
                .createNativeQuery("delete from app_role_permission where permission_id = ?1")
                .setParameter(1, id)
                .executeUpdate();
        permission.delete();
    }
}
