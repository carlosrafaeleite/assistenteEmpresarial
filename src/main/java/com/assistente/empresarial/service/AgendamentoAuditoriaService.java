package com.assistente.empresarial.service;

import com.assistente.empresarial.enuns.AcaoAuditoriaAgendamento;
import com.assistente.empresarial.enuns.OrigemAgendamento;
import com.assistente.empresarial.model.AgendamentoAuditoria;
import com.assistente.empresarial.repository.AgendamentoAuditoriaRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

@Service
public class AgendamentoAuditoriaService {

    private static final Logger log = LoggerFactory.getLogger(AgendamentoAuditoriaService.class);

    private final AgendamentoAuditoriaRepository auditoriaRepository;
    private final ObjectMapper objectMapper;

    public AgendamentoAuditoriaService(AgendamentoAuditoriaRepository auditoriaRepository, ObjectMapper objectMapper) {
        this.auditoriaRepository = auditoriaRepository;
        this.objectMapper = objectMapper;
    }

    /**
     * Persiste a trilha de auditoria em transação independente (REQUIRES_NEW) para garantir que
     * registros de ERRO_INTEGRACAO não sejam perdidos em caso de rollback da transação principal.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AgendamentoAuditoria registrar(
            UUID empresaId,
            UUID assistenteId,
            UUID agendamentoId,
            UUID profissionalId,
            String profissionalNome,
            String protocolo,
            String sessaoChatId,
            OrigemAgendamento origem,
            AcaoAuditoriaAgendamento acao,
            String googleEventId,
            LocalDateTime anteriorInicio,
            LocalDateTime anteriorFim,
            LocalDateTime novaInicio,
            LocalDateTime novaFim,
            Map<String, Object> detalhes) {

        AgendamentoAuditoria audit = new AgendamentoAuditoria();
        audit.setEmpresaId(empresaId);
        audit.setAssistenteId(assistenteId);
        audit.setAgendamentoId(agendamentoId);
        audit.setProfissionalId(profissionalId);
        audit.setProfissionalNome(profissionalNome);
        audit.setProtocolo(protocolo);
        audit.setSessaoChatId(sessaoChatId);
        audit.setOrigem(origem != null ? origem : OrigemAgendamento.SISTEMA);
        audit.setAcao(acao);
        audit.setGoogleEventId(googleEventId);
        audit.setDataHoraAnteriorInicio(anteriorInicio);
        audit.setDataHoraAnteriorFim(anteriorFim);
        audit.setDataHoraNovaInicio(novaInicio);
        audit.setDataHoraNovaFim(novaFim);
        audit.setDetalhesJson(serializarDetalhes(detalhes));
        audit.setRegistradoEm(LocalDateTime.now());

        return auditoriaRepository.save(audit);
    }

    private String serializarDetalhes(Map<String, Object> detalhes) {
        if (detalhes == null || detalhes.isEmpty()) {
            return "{}";
        }
        try {
            return objectMapper.writeValueAsString(detalhes);
        } catch (Exception e) {
            log.warn("Falha ao serializar detalhesJson de auditoria de agendamento: {}", e.getMessage());
            return "{\"erroSerializacao\":true}";
        }
    }
}
