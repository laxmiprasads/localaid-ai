package com.localaid.api.dto.auth;

public record AuthResponse(
        String token,
        String tokenType,
        UserProfileResponse user
) {
}
