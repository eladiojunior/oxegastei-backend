package br.com.oxegastei.backend.helper;

import java.text.Normalizer;
import java.util.Set;

/**
 * Quem está do outro lado do lançamento, extraído do texto livre de cada banco. A chave agrupa pendências e
 * guarda o que o usuário ensinou; lançamentos genéricos não dizem quem é e não podem ser agrupados.
 */
public record Contraparte(String nome, String chave, boolean generica) {

    private static final Set<String> GENERICAS = Set.of("DEBITO EM CONTA", "CREDITO EM CONTA");
    /** No Mercado Pago, estes nomes só têm sentido junto da descrição. */
    private static final Set<String> COMPLETADAS_PELA_DESCRICAO = Set.of("MERCADO PAGO", "CARTAO DE CREDITO",
            "COMPRA GARANTIDA");

    public static Contraparte de(String nomeBanco, String descricao) {
        String nome = limpar(nomeBanco);
        String texto = limpar(descricao);
        String escolhido;
        if (nome.isEmpty()) {
            // Nubank: "Operação - Contraparte - documento - banco ...".
            String[] partes = texto.split(" - ");
            escolhido = partes.length > 1 ? partes[1] : texto;
        } else if (normalizar(nome).startsWith("PIX") && !texto.isEmpty()) {
            // Banco do Brasil: "dd/MM HH:mm Contraparte".
            escolhido = texto.replaceFirst("^\\d{2}/\\d{2} \\d{2}:\\d{2} +", "");
        } else if (COMPLETADAS_PELA_DESCRICAO.contains(normalizar(nome)) && !texto.isEmpty()) {
            escolhido = nome + " - " + texto;
        } else {
            escolhido = nome;
        }
        escolhido = escolhido.strip();
        String chave = normalizar(escolhido);
        return new Contraparte(escolhido, chave, chave.isEmpty() || GENERICAS.contains(chave));
    }

    private static String limpar(String texto) {
        return texto == null ? "" : texto.replaceAll("\\s+", " ").strip();
    }

    /** Sem acentos, pontuação e numeração de filial ao final. */
    private static String normalizar(String texto) {
        return Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toUpperCase()
                .replaceAll("[^A-Z0-9]+", " ").strip().replaceAll("( \\d{3,})+$", "");
    }
}
