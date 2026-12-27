package com.smarthis.module.auth;

import com.smarthis.module.patient.*;

import jakarta.validation.constraints.*;

import java.util.*;

public interface AuthService {
    record Credentials(@NotBlank String username, @NotBlank String password) {}

    record Account(
            @NotBlank @Size(max = 50) String username,
            @NotBlank @Size(min = 6, max = 72) String password,
            @NotBlank String realName,
            String phone,
            String role,
            Long deptId) {}

    record Login(String token, SysUser user, Long patientId) {}

    record Page(long total, List<SysUser> records) {}

    Login login(Credentials input);

    SysUser me();

    SysUser register(Account input);

    SysUser add(Account input);

    Page list(int page, int size);
}
