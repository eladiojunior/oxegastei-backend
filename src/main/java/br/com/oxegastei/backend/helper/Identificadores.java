package br.com.oxegastei.backend.helper;
import org.bson.types.ObjectId;
import jakarta.ws.rs.BadRequestException;
public final class Identificadores {
    private Identificadores() {}
    public static ObjectId oid(String id) {
        if (id == null || !ObjectId.isValid(id)) throw new BadRequestException("Identificador invalido");
        return new ObjectId(id);
    }

    /** Gera sempre o mesmo ID para as mesmas partes, evitando duplicidade entre execuções concorrentes. */
    public static ObjectId deterministico(String... partes) {
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(String.join(":", partes).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return new ObjectId(java.util.Arrays.copyOf(hash, 12));
        } catch (java.security.NoSuchAlgorithmException erro) {
            throw new IllegalStateException(erro);
        }
    }
}
