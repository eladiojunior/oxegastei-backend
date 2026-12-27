package br.com.oxegastei.backend.services;

import static br.com.oxegastei.backend.helper.Identificadores.oid;

import br.com.oxegastei.backend.entites.PreferenciaAlertaEntity;
import br.com.oxegastei.backend.entites.PreferenciaNotificacaoEntity;
import br.com.oxegastei.backend.helper.CatalogoMensagensApi;
import br.com.oxegastei.backend.infra.ServiceException;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class PreferenciaNotificacaoService {

    public static final int DIAS_ANTECEDENCIA_PADRAO = 1;
    public static final int DIAS_ANTECEDENCIA_MAXIMO = 3;
    public static final int HORA_AVISO_PADRAO = 9;
    public static final int HORA_AVISO_MAXIMA = 12;

    /** Retorna as preferências do usuário, com o padrão no lugar do que ele não configurou. */
    public PreferenciaNotificacaoEntity obter(String idUsuario) {
        PreferenciaNotificacaoEntity preferencia = PreferenciaNotificacaoEntity.findById(oid(idUsuario));
        if (preferencia == null) {
            preferencia = new PreferenciaNotificacaoEntity();
            preferencia.id = oid(idUsuario);
        }
        preferencia.despesa = completarComPadrao(preferencia.despesa);
        preferencia.receita = completarComPadrao(preferencia.receita);
        return preferencia;
    }

    /** Altera somente os valores informados; os nulos mantêm a configuração atual. */
    public PreferenciaNotificacaoEntity alterar(String idUsuario, PreferenciaAlertaEntity despesa,
            PreferenciaAlertaEntity receita) throws ServiceException {
        PreferenciaNotificacaoEntity preferencia = obter(idUsuario);
        aplicar(preferencia.despesa, despesa);
        aplicar(preferencia.receita, receita);
        preferencia.persistOrUpdate();
        return preferencia;
    }

    private PreferenciaAlertaEntity completarComPadrao(PreferenciaAlertaEntity alerta) {
        if (alerta == null) {
            return new PreferenciaAlertaEntity(DIAS_ANTECEDENCIA_PADRAO, HORA_AVISO_PADRAO);
        }
        if (alerta.diasAntecedencia == null) {
            alerta.diasAntecedencia = DIAS_ANTECEDENCIA_PADRAO;
        }
        if (alerta.horaAviso == null) {
            alerta.horaAviso = HORA_AVISO_PADRAO;
        }
        return alerta;
    }

    private void aplicar(PreferenciaAlertaEntity atual, PreferenciaAlertaEntity nova) throws ServiceException {
        if (nova == null) {
            return;
        }
        if (nova.diasAntecedencia != null) {
            if (nova.diasAntecedencia < 1 || nova.diasAntecedencia > DIAS_ANTECEDENCIA_MAXIMO) {
                throw new ServiceException(CatalogoMensagensApi.ERR_0107, nova.diasAntecedencia);
            }
            atual.diasAntecedencia = nova.diasAntecedencia;
        }
        if (nova.horaAviso != null) {
            if (nova.horaAviso < HORA_AVISO_PADRAO || nova.horaAviso > HORA_AVISO_MAXIMA) {
                throw new ServiceException(CatalogoMensagensApi.ERR_0108, nova.horaAviso);
            }
            atual.horaAviso = nova.horaAviso;
        }
    }
}
