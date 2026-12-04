package com.vidzai.procurement.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Externalized JWT signing and expiration configuration bound from {@code procurement.security.jwt}.
 */
@Validated
@ConfigurationProperties(prefix = "procurement.security.jwt")
public class JwtProperties {

    @NotBlank(message = "JWT secret must be configured via JWT_SECRET")
    private String secret;

    @Positive(message = "JWT expiration-ms must be positive")
    private long expirationMs = 86_400_000L;

    private String cookieName = "PROCUREMENT_JWT";

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
    }

    public long getExpirationMs() {
        return expirationMs;
    }

    public void setExpirationMs(long expirationMs) {
        this.expirationMs = expirationMs;
    }

    public String getCookieName() {
        return cookieName;
    }

    public void setCookieName(String cookieName) {
        this.cookieName = cookieName;
    }
}
