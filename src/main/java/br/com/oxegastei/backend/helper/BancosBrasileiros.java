package br.com.oxegastei.backend.helper;

import java.util.Map;

/** Nomes pelos códigos de compensação; o nome informado no arquivo varia entre os bancos. */
public final class BancosBrasileiros {

    private static final Map<Integer, String> NOMES = Map.ofEntries(
            Map.entry(1, "Banco do Brasil"), Map.entry(33, "Santander"), Map.entry(70, "BRB"),
            Map.entry(77, "Inter"), Map.entry(104, "Caixa"), Map.entry(237, "Bradesco"),
            Map.entry(260, "Nubank"), Map.entry(323, "Mercado Pago"), Map.entry(336, "C6 Bank"),
            Map.entry(341, "Itaú"), Map.entry(380, "PicPay"), Map.entry(748, "Sicredi"),
            Map.entry(756, "Sicoob"));

    private BancosBrasileiros() {
    }

    public static String nome(int numeroBanco, String instituicao) {
        String nome = NOMES.get(numeroBanco);
        if (nome != null) {
            return nome;
        }
        return instituicao == null || instituicao.isBlank() ? "Banco " + numeroBanco : instituicao;
    }
}
