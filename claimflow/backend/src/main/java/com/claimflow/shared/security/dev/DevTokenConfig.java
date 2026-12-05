package com.claimflow.shared.security.dev;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;

/**
 * Local/test only: an in-memory RSA key pair signs and verifies demo tokens. No key material is
 * committed; tokens become invalid on restart (acceptable for local use). In any other environment
 * this is off and Spring Boot builds the decoder from
 * {@code spring.security.oauth2.resourceserver.jwt.issuer-uri} (Keycloak / Entra ID).
 */
@Configuration
@ConditionalOnProperty(name = "claimflow.security.dev-tokens.enabled", havingValue = "true")
public class DevTokenConfig {

    @Bean
    RSAKey devSigningKey() throws NoSuchAlgorithmException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        return new RSAKey.Builder((RSAPublicKey) pair.getPublic())
                .privateKey((RSAPrivateKey) pair.getPrivate())
                .keyID("claimflow-dev")
                .build();
    }

    @Bean
    JwtEncoder devJwtEncoder(RSAKey key) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
    }

    @Bean
    JwtDecoder devJwtDecoder(RSAKey key) throws com.nimbusds.jose.JOSEException {
        return NimbusJwtDecoder.withPublicKey(key.toRSAPublicKey()).build();
    }
}
