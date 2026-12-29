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
            Long deptId,
            String code) {}

    record Signup(
            @NotBlank @Pattern(regexp = "1[3-9][0-9]{9}") String phone,
            @NotBlank @Size(max = 50) String realName,
            @NotBlank String role,
            @NotBlank @Size(min = 8, max = 72) String password,
            String code) {}

    record Review(@NotNull Boolean approve, Long deptId) {}

    record DeleteAccount(@NotBlank @Size(max = 50) String username) {}

    record Reset(
            @NotBlank @Size(max = 50) String username,
            @NotBlank @Size(max = 64) String code,
            @NotBlank @Size(min = 8, max = 72) String password) {}

    record ResetCode(String code, int expiresInMinutes) {}

    record Login(String token, SysUser user, Long patientId) {}

    record Page(long total, List<SysUser> records) {}

    Login login(Credentials input);

    SysUser me();

    SysUser register(Account input);

    SysUser signup(Signup input);

    void review(long id, Review input);

    void deleteAccount(long id, DeleteAccount input);

    ResetCode issueReset(long id);

    void reset(Reset input);

    SysUser add(Account input);

    Page list(int page, int size);
}
