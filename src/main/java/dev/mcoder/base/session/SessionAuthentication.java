package dev.mcoder.base.session;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.AuthenticationFailedException;
import io.quarkus.security.identity.AuthenticationRequestContext;
import io.quarkus.security.identity.IdentityProvider;
import io.quarkus.security.identity.IdentityProviderManager;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.request.AuthenticationRequest;
import io.quarkus.security.identity.request.BaseAuthenticationRequest;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.vertx.http.runtime.security.ChallengeData;
import io.quarkus.vertx.http.runtime.security.HttpAuthenticationMechanism;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Set;

/**
 * Cookie authentication backed by {@link AppSession}: every request looks its session up,
 * so deleting the row ends access on the next call.
 */
class SessionAuthentication {

    static final String COOKIE = "SESSION";

    static final class SessionRequest extends BaseAuthenticationRequest {
        final String token;

        SessionRequest(String token) {
            this.token = token;
        }
    }

    @ApplicationScoped
    static class Mechanism implements HttpAuthenticationMechanism {

        @Override
        public Uni<SecurityIdentity> authenticate(RoutingContext context, IdentityProviderManager identityProviderManager) {
            var cookie = context.request().getCookie(COOKIE);
            // No cookie: carry on as anonymous so public endpoints such as login still work
            if (cookie == null || cookie.getValue().isBlank()) return Uni.createFrom().nullItem();
            // Unknown or expired session: anonymous too, so a stale cookie cannot block login;
            // protected endpoints then answer 401
            return identityProviderManager.authenticate(new SessionRequest(cookie.getValue()))
                    .onFailure(AuthenticationFailedException.class).recoverWithNull();
        }

        @Override
        public Uni<ChallengeData> getChallenge(RoutingContext context) {
            return Uni.createFrom().item(new ChallengeData(401));
        }

        @Override
        public Set<Class<? extends AuthenticationRequest>> getCredentialTypes() {
            return Set.of(SessionRequest.class);
        }
    }

    @ApplicationScoped
    static class Provider implements IdentityProvider<SessionRequest> {

        @Override
        public Class<SessionRequest> getRequestType() {
            return SessionRequest.class;
        }

        @Override
        public Uni<SecurityIdentity> authenticate(SessionRequest request, AuthenticationRequestContext context) {
            return context.runBlocking(() -> QuarkusTransaction.requiringNew().call(() -> identityFor(request.token)));
        }

        private static SecurityIdentity identityFor(String token) {
            var session = AppSession.findByToken(token)
                    .filter(s -> !s.isExpired())
                    .orElseThrow(() -> new AuthenticationFailedException("Unknown or expired session"));
            return QuarkusSecurityIdentity.builder()
                    .setPrincipal(new QuarkusPrincipal(session.user.username))
                    .addRoles(session.user.grantedPaths())
                    .build();
        }
    }
}
