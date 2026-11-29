package com.assistente.empresarial.repository;

import com.assistente.empresarial.model.LgpdSolicitacaoLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface LgpdSolicitacaoLogRepository extends JpaRepository<LgpdSolicitacaoLog, UUID> {

    List<LgpdSolicitacaoLog> findByEmpresaIdOrderByCreatedAtDesc(UUID empresaId);
}
