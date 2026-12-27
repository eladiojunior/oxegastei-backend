package br.com.oxegastei.backend.entites;

public class PreferenciaAlertaEntity {

    public Integer diasAntecedencia;

    public Integer horaAviso;

    public PreferenciaAlertaEntity() {
    }

    public PreferenciaAlertaEntity(Integer diasAntecedencia, Integer horaAviso) {
        this.diasAntecedencia = diasAntecedencia;
        this.horaAviso = horaAviso;
    }
}
