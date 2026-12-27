package br.com.oxegastei.backend.models;

import java.util.List;

public class PreferenciaNotificacaoModel {
    public PreferenciaAlertaModel despesa;
    public PreferenciaAlertaModel receita;
    public List<Integer> opcoesDiasAntecedencia;
    public List<Integer> opcoesHoraAviso;
}
