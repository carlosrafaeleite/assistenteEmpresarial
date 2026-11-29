package com.assistente.empresarial.repository;

import com.assistente.empresarial.model.AgendamentoAuditoria;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface AgendamentoAuditoriaRepository extends JpaRepository<AgendamentoAuditoria, UUID> {

    List<AgendamentoAuditoria> findByEmpresaIdAndAssistenteIdOrderByRegistradoEmDesc(UUID empresaId, UUID assistenteId);
}
