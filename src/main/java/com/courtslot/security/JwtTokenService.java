package com.courtslot.security;

import com.courtslot.domain.AppUser;
import com.courtslot.repository.AppUserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

@Service
public class JwtTokenService {
    private static final String ALGORITHM = "HmacSHA256";
    private static final long TOKEN_LIFETIME_SECONDS = 12 * 60 * 60;

    private final ObjectMapper objectMapper;
    private final AppUserRepository users;
    private final byte[] secret;

    public JwtTokenService(ObjectMapper objectMapper, AppUserRepository users,
                           @Value("${app.jwt.secret:}") String secret) {
        this.objectMapper = objectMapper;
        this.users = users;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public String issueToken(AppUser user) {
        validateConfiguration();
        try {
            String header = encode(objectMapper.writeValueAsBytes(Map.of("alg", "HS256", "typ", "JWT")));
            String payload = encode(objectMapper.writeValueAsBytes(Map.of(
                    "sub", user.getUsername(),
                    "role", "ROLE_" + user.getRole().name(),
                    "exp", Instant.now().getEpochSecond() + TOKEN_LIFETIME_SECONDS)));
            String unsignedToken = header + "." + payload;
            return unsignedToken + "." + encode(sign(unsignedToken));
        } catch (Exception exception) {
            throw new IllegalStateException("Could not issue an access token.", exception);
        }
    }

    public ApiPrincipal authenticate(String token) {
        if (secret.length < 32 || token == null) {
            return null;
        }
        try {
            String[] parts = token.split("\\.", -1);
            if (parts.length != 3 || !MessageDigestSupport.constantTimeEquals(
                    sign(parts[0] + "." + parts[1]), Base64.getUrlDecoder().decode(parts[2]))) {
                return null;
            }
            JsonNode header = objectMapper.readTree(Base64.getUrlDecoder().decode(parts[0]));
            JsonNode claims = objectMapper.readTree(Base64.getUrlDecoder().decode(parts[1]));
            if (!"HS256".equals(header.path("alg").asText())
                    || claims.path("exp").asLong(0) <= Instant.now().getEpochSecond()) {
                return null;
            }
            String username = claims.path("sub").asText();
            String role = claims.path("role").asText();
            AppUser user = users.findById(username).orElse(null);
            if (user == null || !role.equals("ROLE_" + user.getRole().name())) {
                return null;
            }
            return new ApiPrincipal(user.getUsername(), role);
        } catch (Exception exception) {
            return null;
        }
    }

    private byte[] sign(String value) throws Exception {
        Mac mac = Mac.getInstance(ALGORITHM);
        mac.init(new SecretKeySpec(secret, ALGORITHM));
        return mac.doFinal(value.getBytes(StandardCharsets.US_ASCII));
    }

    private String encode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public void validateConfiguration() {
        if (secret.length < 32) {
            throw new JwtConfigurationException("Set APP_JWT_SECRET to a secret of at least 32 characters.");
        }
    }

    public static final class JwtConfigurationException extends RuntimeException {
        public JwtConfigurationException(String message) {
            super(message);
        }
    }

    public record ApiPrincipal(String username, String role) {
    }

    private static final class MessageDigestSupport {
        private static boolean constantTimeEquals(byte[] left, byte[] right) {
            return java.security.MessageDigest.isEqual(left, right);
        }
    }
}
