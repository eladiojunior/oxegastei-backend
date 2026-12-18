package br.com.oxegastei.backend.enums;

import java.util.Locale;

public enum CanalAcessoEnum {
    WEB,
    MOBILE,
    NAO_INFORMADO;

    public static CanalAcessoEnum parse(String valor) {
        if (valor == null || valor.isBlank()) {
            return NAO_INFORMADO;
        }
        return valueOf(valor.trim().toUpperCase(Locale.ROOT));
    }
}
