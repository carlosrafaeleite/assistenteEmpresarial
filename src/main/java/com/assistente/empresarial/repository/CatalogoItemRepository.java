package com.assistente.empresarial.repository;

import com.assistente.empresarial.enuns.DisponibilidadeCatalogo;
import com.assistente.empresarial.model.CatalogoItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CatalogoItemRepository extends JpaRepository<CatalogoItem, UUID> {

    List<CatalogoItem> findByEmpresaIdAndAssistenteIdOrderByDestaqueDescNomeAsc(UUID empresaId, UUID assistenteId);

    List<CatalogoItem> findByEmpresaIdAndAssistenteIdAndDisponibilidadeOrderByDestaqueDescNomeAsc(
            UUID empresaId, UUID assistenteId, DisponibilidadeCatalogo disponibilidade);

    Optional<CatalogoItem> findByIdAndEmpresaIdAndAssistenteId(UUID id, UUID empresaId, UUID assistenteId);

    Optional<CatalogoItem> findByEmpresaIdAndAssistenteIdAndSkuIgnoreCase(UUID empresaId, UUID assistenteId, String sku);

    boolean existsByEmpresaIdAndAssistenteIdAndDisponibilidade(
            UUID empresaId, UUID assistenteId, DisponibilidadeCatalogo disponibilidade);

    void deleteByEmpresaIdAndAssistenteId(UUID empresaId, UUID assistenteId);
}
