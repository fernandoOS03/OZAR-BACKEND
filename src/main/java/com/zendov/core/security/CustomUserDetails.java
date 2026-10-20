package com.zendov.core.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.Collections;
import java.util.UUID;

/**
 * Principal de seguridad sin roles (Owner-Only Model).
 * Solo diferencia autoridades técnicas: SCOPE_USER vs SCOPE_STAFF.
 */
public class CustomUserDetails implements UserDetails {
    public static final String TOKEN_TYPE_USER = "USER";
    public static final String TOKEN_TYPE_STAFF = "STAFF";
    public static final String AUTHORITY_USER = "SCOPE_USER";
    public static final String AUTHORITY_STAFF = "SCOPE_STAFF";

    private final UUID userId;
    private final String email;
    private final String tokenType;
    private final UUID eventoId;
    private final String tenantId;

    public CustomUserDetails(UUID userId, String email) {
        this(userId, email, TOKEN_TYPE_USER, null, null);
    }

    public CustomUserDetails(UUID userId, String email, String tokenType) {
        this(userId, email, tokenType, null, null);
    }

    public CustomUserDetails(UUID userId, String email, String tokenType, UUID eventoId, String tenantId) {
        this.userId = userId;
        this.email = email;
        this.tokenType = (tokenType != null && TOKEN_TYPE_STAFF.equalsIgnoreCase(tokenType.trim()))
                ? TOKEN_TYPE_STAFF
                : TOKEN_TYPE_USER;
        this.eventoId = eventoId;
        this.tenantId = tenantId;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        if (TOKEN_TYPE_STAFF.equalsIgnoreCase(this.tokenType)) {
            return Collections.singletonList(new SimpleGrantedAuthority(AUTHORITY_STAFF));
        }
        return Collections.singletonList(new SimpleGrantedAuthority(AUTHORITY_USER));
    }

    @Override
    public String getPassword() {
        return null;
    }

    @Override
    public String getUsername() {
        return email;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getTokenType() {
        return tokenType;
    }

    public UUID getEventoId() {
        return eventoId;
    }

    public String getTenantId() {
        return tenantId;
    }

    public boolean isStaff() {
        return TOKEN_TYPE_STAFF.equalsIgnoreCase(tokenType);
    }

    public boolean isUser() {
        return TOKEN_TYPE_USER.equalsIgnoreCase(tokenType);
    }

    public boolean isSuperAdmin() {
        return false;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }
}
