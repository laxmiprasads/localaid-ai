package com.localaid.api.dto.auth;

import com.localaid.api.domain.enums.Role;

public record UserProfileResponse(
        Long id,
        String name,
        String email,
        Role role,
        String phone
) {
}
