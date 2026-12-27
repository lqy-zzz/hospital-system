package com.smarthis.common;

import org.springframework.security.core.context.SecurityContextHolder;

public final class Actor {
    private Actor() {}

    public static long id() {
        return Long.parseLong(SecurityContextHolder.getContext().getAuthentication().getName());
    }

    public static boolean is(String role) {
        return SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }

    public static String number(String prefix) {
        return prefix + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 28);
    }
}
