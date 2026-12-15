package dev.mcoder.lean.user;

import dev.mcoder.lean.common.PageResult;
import dev.mcoder.lean.common.Where;
import dev.mcoder.lean.group.AppGroup;
import dev.mcoder.lean.role.AppRole;
import io.quarkus.elytron.security.common.BcryptUtil;
import io.quarkus.security.identity.SecurityIdentity;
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
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;

@Path("/users")
@RolesAllowed("/users")
@RequiredArgsConstructor
public class UserResource {

    private static final Set<String> SORTABLE =
            Set.of("username", "name", "email", "position", "status", "createdDate", "updatedDate");

    private final SecurityIdentity identity;

    /** `password` is required for a new user; blank on an existing one keeps the current password. */
    record SaveUser(UUID id, String username, String name, String email, String position,
                    AppUser.Status status, String password, Set<UUID> roleIds, Set<UUID> groupIds) {
        SaveUser {
            if (username == null || !username.matches("[A-Za-z0-9._-]{3,50}")) {
                throw new IllegalArgumentException("Username must be 3-50 letters, digits, dots, dashes or underscores.");
            }
            if (name == null || name.isBlank()) throw new IllegalArgumentException("Name is required.");
            if (email != null && email.isBlank()) email = null;
            if (email != null && !email.matches("[^@\\s]+@[^@\\s]+")) throw new IllegalArgumentException("Email is not valid.");
            if (password != null && password.isBlank()) password = null;
            if (password != null && password.length() < 8) throw new IllegalArgumentException("Password must be at least 8 characters.");
            if (id == null && password == null) throw new IllegalArgumentException("Password is required for a new user.");
            if (status == null) status = AppUser.Status.ACTIVE;
        }
    }

    @GET
    public PageResult<AppUser> page(
            @RestQuery @DefaultValue("0") int page,
            @RestQuery @DefaultValue("50") int size,
            @RestQuery String sort,
            @RestQuery String username,
            @RestQuery String name,
            @RestQuery String email,
            @RestQuery String position,
            @RestQuery AppUser.Status status) {
        var where = new Where()
                .contains(username, "username")
                .contains(name, "name")
                .contains(email, "email")
                .contains(position, "position")
                .equal("status", status);
        var query = AppUser.<AppUser>find(where.query(), PageResult.sort(sort, "username", SORTABLE), where.params());
        return PageResult.of(query, page, size);
    }

    @GET
    @Path("/{id}")
    public AppUser get(UUID id) {
        return AppUser.<AppUser>findByIdOptional(id).orElseThrow(NotFoundException::new);
    }

    @POST
    @Transactional
    public AppUser save(SaveUser req) {
        var user = req.id() == null ? new AppUser() : get(req.id());
        if (AppUser.usernameTaken(req.username(), req.id())) {
            throw new ClientErrorException("Username " + req.username() + " is already taken.", Response.Status.CONFLICT);
        }
        if (req.email() != null && AppUser.emailTaken(req.email(), req.id())) {
            throw new ClientErrorException("Email " + req.email() + " is already used.", Response.Status.CONFLICT);
        }
        if (isSelf(user) && req.status() == AppUser.Status.INACTIVE) {
            throw new BadRequestException("You cannot deactivate your own account.");
        }
        user.username = req.username();
        user.name = req.name().trim();
        user.email = req.email();
        user.position = req.position();
        user.status = req.status();
        if (req.password() != null) user.passwordHash = BcryptUtil.bcryptHash(req.password());
        user.roles = new HashSet<>(AppRole.findAllById(req.roleIds()));
        user.groups = new HashSet<>(AppGroup.findAllById(req.groupIds()));
        user.persist();
        if (user.status == AppUser.Status.INACTIVE) endSessions(user.id);
        return user;
    }

    @DELETE
    @Path("/{id}")
    @Transactional
    public void delete(UUID id) {
        var user = get(id);
        if (isSelf(user)) throw new BadRequestException("You cannot delete your own account.");
        endSessions(id);
        user.delete();
    }

    private boolean isSelf(AppUser user) {
        return user.username != null && user.username.equals(identity.getPrincipal().getName());
    }

    // Native: the session feature depends on users, not the other way round
    private static void endSessions(UUID userId) {
        AppUser.getEntityManager()
                .createNativeQuery("delete from app_session where user_id = ?1")
                .setParameter(1, userId)
                .executeUpdate();
    }
}
