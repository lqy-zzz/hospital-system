package com.smarthis.common;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.smarthis.module.auth.SysUser;

import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;

import java.time.Instant;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

@Component
public class JwtService {
    private final SecretKey key;
    private final JwtEncoder encoder;

    public JwtService() throws java.security.NoSuchAlgorithmException {
        key = KeyGenerator.getInstance("HmacSHA256").generateKey();
        encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    @Bean
    JwtDecoder decoder() {
        return NimbusJwtDecoder.withSecretKey(key).build();
    }

    public String issue(SysUser user) {
        var now = Instant.now();
        var claims =
                JwtClaimsSet.builder()
                        .subject(user.id.toString())
                        .issuedAt(now)
                        .expiresAt(now.plusSeconds(7200))
                        .claim("role", user.role)
                        .claim("cv", user.credentialVersion)
                        .build();
        return encoder.encode(
                        JwtEncoderParameters.from(
                                JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
