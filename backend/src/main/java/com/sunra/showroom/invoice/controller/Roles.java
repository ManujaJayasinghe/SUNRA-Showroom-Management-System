package com.sunra.showroom.invoice.controller;

import org.springframework.security.core.Authentication;

final class Roles {

    private Roles() {}

    static boolean isAdmin(Authentication auth) {
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    /** page >= 0, 1 <= size <= 100 */
    static int page(int page) {
        if (page < 0) throw new IllegalArgumentException("page must be 0 or more");
        return page;
    }

    static int size(int size) {
        if (size < 1 || size > 100) throw new IllegalArgumentException("size must be between 1 and 100");
        return size;
    }
}
