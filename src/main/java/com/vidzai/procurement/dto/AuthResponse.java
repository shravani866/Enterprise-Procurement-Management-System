package com.vidzai.procurement.dto;

import java.util.List;

public record AuthResponse(
        String token,
        String tokenType,
        long expiresInSeconds,
        Long userId,
        String username,
        String fullName,
        List<String> roles
) {
}
