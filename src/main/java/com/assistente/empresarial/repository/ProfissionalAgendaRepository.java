package com.assistente.empresarial.repository;

import com.assistente.empresarial.model.ProfissionalAgenda;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ProfissionalAgendaRepository extends JpaRepository<ProfissionalAgenda, UUID> {

    List<ProfissionalAgenda> findByEmpresaIdAndAssistenteIdOrderByNomeAsc(UUID empresaId, UUID assistenteId);

    List<ProfissionalAgenda> findByEmpresaIdAndAssistenteIdAndAtivoTrueOrderByNomeAsc(UUID empresaId, UUID assistenteId);

    Optional<ProfissionalAgenda> findByIdAndEmpresaIdAndAssistenteId(UUID id, UUID empresaId, UUID assistenteId);

    void deleteByEmpresaIdAndAssistenteId(UUID empresaId, UUID assistenteId);
}
