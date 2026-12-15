package dev.mcoder.lean.session;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import dev.mcoder.lean.common.AuditedEntity;
import dev.mcoder.lean.user.AppUser;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

/**
 * A signed-in browser. The cookie holds a random token and only its hash is stored, so
 * whoever can list sessions cannot reuse one. Deleting the row signs that browser out.
 */
@Entity
@Table(name = "app_session")
public class AppSession extends AuditedEntity {

    private static final SecureRandom RANDOM = new SecureRandom();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    @JsonIgnore
    public AppUser user;
    @Column(nullable = false, unique = true)
    @JsonIgnore
    public String tokenHash;
    @Column(nullable = false)
    public Instant expiresDate;
    public String ipAddress;
    public String userAgent;

    @JsonProperty("username")
    public String username() {
        return user.username;
    }

    @JsonProperty("name")
    public String name() {
        return user.name;
    }

    public boolean isExpired() {
        return Instant.now().isAfter(expiresDate);
    }

    public static String newToken() {
        var bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String hash(String token) {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }

    public static Optional<AppSession> findByToken(String token) {
        return find("tokenHash", hash(token)).firstResultOptional();
    }

    public static long deleteExpired() {
        return delete("expiresDate < ?1", Instant.now());
    }
}
