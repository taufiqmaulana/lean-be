package dev.mcoder.lean.session;

import dev.mcoder.lean.permission.AppPermission;
import dev.mcoder.lean.user.AppUser;
import io.quarkus.elytron.security.common.BcryptUtil;
import io.quarkus.security.Authenticated;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.core.http.HttpServerRequest;
import jakarta.annotation.security.PermitAll;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotAuthorizedException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.NewCookie;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.resteasy.reactive.RestResponse;

@Path("/auth")
@RequiredArgsConstructor
public class AuthResource {

    private final SecurityIdentity identity;
    @ConfigProperty(name = "app.session.timeout")
    Duration timeout;
    @ConfigProperty(name = "app.session.secure-cookie")
    boolean secureCookie;

    /** `login` is a username or an email address. */
    record Login(String login, String password) {}

    /** The signed-in user and the menu they may see. */
    record Me(String username, String name, String email, String position, List<AppPermission> menu) {
        static Me from(AppUser user) {
            return new Me(user.username, user.name, user.email, user.position, user.menu());
        }
    }

    @POST
    @Path("/login")
    @PermitAll
    @Transactional
    public RestResponse<Me> login(Login req, @Context HttpServerRequest request) {
        var user = req.login() == null || req.password() == null ? null
                : AppUser.findByLogin(req.login()).orElse(null);
        // One message for every failure, so it doesn't reveal which usernames exist
        if (user == null || user.passwordHash == null || user.status != AppUser.Status.ACTIVE
                || !BcryptUtil.matches(req.password(), user.passwordHash)) {
            throw new NotAuthorizedException("Invalid username or password.", "Session");
        }
        AppSession.deleteExpired();
        var token = AppSession.newToken();
        var session = new AppSession();
        session.user = user;
        session.tokenHash = AppSession.hash(token);
        session.expiresDate = Instant.now().plus(timeout);
        session.ipAddress = request.remoteAddress() == null ? null : request.remoteAddress().host();
        session.userAgent = request.getHeader("User-Agent");
        session.createdBy = user.username;
        session.persist();
        return RestResponse.ResponseBuilder.ok(Me.from(user)).cookie(cookie(token, timeout)).build();
    }

    @POST
    @Path("/logout")
    @PermitAll
    @Transactional
    public RestResponse<Void> logout(@Context HttpServerRequest request) {
        var cookie = request.getCookie(SessionAuthentication.COOKIE);
        if (cookie != null) AppSession.delete("tokenHash", AppSession.hash(cookie.getValue()));
        return RestResponse.ResponseBuilder.<Void>noContent().cookie(cookie("", Duration.ZERO)).build();
    }

    @GET
    @Path("/me")
    @Authenticated
    public Me me() {
        return AppUser.findByLogin(identity.getPrincipal().getName()).map(Me::from).orElseThrow(() -> new NotAuthorizedException("Session"));
    }

    private NewCookie cookie(String value, Duration maxAge) {
        return new NewCookie.Builder(SessionAuthentication.COOKIE)
                .value(value)
                .path("/")
                .httpOnly(true)
                .secure(secureCookie)
                // Lax keeps cross-site POST/DELETE from carrying the cookie (CSRF)
                .sameSite(NewCookie.SameSite.LAX)
                .maxAge((int) maxAge.toSeconds())
                .build();
    }
}
