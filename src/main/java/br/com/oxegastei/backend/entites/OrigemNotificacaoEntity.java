package br.com.oxegastei.backend.entites;

import br.com.oxegastei.backend.enums.TipoOrigemNotificacaoEnum;

public class OrigemNotificacaoEntity {

    public TipoOrigemNotificacaoEnum tipo;

    // Não usar o nome "id": o driver do MongoDB o gravaria como "_id".
    public String idOrigem;
}
