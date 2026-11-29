package com.assistente.empresarial.repository;

import com.assistente.empresarial.enuns.StatusAgendamento;
import com.assistente.empresarial.model.Agendamento;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AgendamentoRepository extends JpaRepository<Agendamento, UUID> {

    List<Agendamento> findByEmpresaIdAndAssistenteIdOrderByDataHoraInicioDesc(UUID empresaId, UUID assistenteId);

    List<Agendamento> findByEmpresaIdAndAssistenteIdAndStatusNotOrderByDataHoraInicioAsc(
            UUID empresaId,
            UUID assistenteId,
            StatusAgendamento status
    );

    Optional<Agendamento> findByIdAndEmpresaIdAndAssistenteId(UUID id, UUID empresaId, UUID assistenteId);

    Optional<Agendamento> findByProtocoloIgnoreCaseAndEmpresaIdAndAssistenteId(String protocolo, UUID empresaId, UUID assistenteId);

    Optional<Agendamento> findByProtocoloAndEmpresaIdAndAssistenteId(String protocolo, UUID empresaId, UUID assistenteId);

    boolean existsByProtocolo(String protocolo);

    @Query("""
            SELECT a FROM Agendamento a
            WHERE a.empresaId = :empresaId
              AND a.profissional.id = :profissionalId
              AND a.status <> :statusCancelado
              AND a.dataHoraInicio < :fim
              AND a.dataHoraFim > :inicio
              AND (:ignorarId IS NULL OR a.id <> :ignorarId)
            """)
    List<Agendamento> findConflitosHorario(
            @Param("empresaId") UUID empresaId,
            @Param("profissionalId") UUID profissionalId,
            @Param("inicio") LocalDateTime inicio,
            @Param("fim") LocalDateTime fim,
            @Param("statusCancelado") StatusAgendamento statusCancelado,
            @Param("ignorarId") UUID ignorarId
    );

    void deleteByEmpresaIdAndAssistenteId(UUID empresaId, UUID assistenteId);
}
