package dev.mcoder.base.session;

import dev.mcoder.base.common.PageResult;
import dev.mcoder.base.common.Where;
import jakarta.annotation.security.RolesAllowed;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import java.util.Set;
import org.jboss.resteasy.reactive.RestQuery;
import java.util.UUID;

/** Sessions are created only by login, so there is no save: deleting one signs its user out. */
@Path("/sessions")
@RolesAllowed("/sessions")
public class SessionResource {

    private static final Set<String> SORTABLE =
            Set.of("createdDate", "expiresDate", "ipAddress");

    @GET
    public PageResult<AppSession> page(
            @RestQuery @DefaultValue("0") int page,
            @RestQuery @DefaultValue("50") int size,
            @RestQuery String sort,
            @RestQuery String username,
            @RestQuery String ipAddress) {
        var where = new Where().contains(username, "user.username", "user.name").contains(ipAddress, "ipAddress");
        var query = AppSession.<AppSession>find(where.query(), PageResult.sort(sort, "-createdDate", SORTABLE), where.params());
        return PageResult.of(query, page, size);
    }

    @GET
    @Path("/{id}")
    public AppSession get(UUID id) {
        return AppSession.<AppSession>findByIdOptional(id).orElseThrow(NotFoundException::new);
    }

    @DELETE
    @Path("/{id}")
    @Transactional
    public void delete(UUID id) {
        get(id).delete();
    }
}
