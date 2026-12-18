package br.com.oxegastei.backend.services;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class CodigoEmailService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    @ConfigProperty(name = "oxegastei.auth.code-hmac-secret")
    String secret;

    @ConfigProperty(name = "oxegastei.auth.code-expiration-seconds", defaultValue = "600")
    long expirationSeconds;

    public String gerarCodigo() {
        return "%06d".formatted(RANDOM.nextInt(1_000_000));
    }

    public String gerarHash(String email, String codigo, String finalidade) {
        try {
            byte[] chave = secret.getBytes(StandardCharsets.UTF_8);
            if (chave.length < 32) {
                throw new IllegalStateException("GASTEI_AUTH_CODE_HMAC_SECRET deve ter pelo menos 32 bytes.");
            }
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(chave, HMAC_ALGORITHM));
            byte[] hash = mac.doFinal((email + ":" + finalidade + ":" + codigo).getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException | InvalidKeyException erro) {
            throw new IllegalStateException("Não foi possível proteger o código enviado por e-mail.", erro);
        }
    }

    public boolean validar(String email, String codigo, String finalidade, String hashArmazenado,
                           LocalDateTime expiracao) {
        if (codigo == null || !codigo.matches("\\d{6}") || hashArmazenado == null
                || expiracao == null || !expiracao.isAfter(LocalDateTime.now())) {
            return false;
        }
        byte[] esperado = hashArmazenado.getBytes(StandardCharsets.UTF_8);
        byte[] informado = gerarHash(email, codigo, finalidade).getBytes(StandardCharsets.UTF_8);
        return java.security.MessageDigest.isEqual(esperado, informado);
    }

    public LocalDateTime calcularExpiracao() {
        return LocalDateTime.now().plusSeconds(expirationSeconds);
    }
}
