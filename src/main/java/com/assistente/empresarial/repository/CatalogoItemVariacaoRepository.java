package com.assistente.empresarial.repository;

import com.assistente.empresarial.model.CatalogoItemVariacao;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CatalogoItemVariacaoRepository extends JpaRepository<CatalogoItemVariacao, UUID> {

    List<CatalogoItemVariacao> findByItemIdOrderByNomeAsc(UUID itemId);

    List<CatalogoItemVariacao> findByItemIdInOrderByNomeAsc(Collection<UUID> itemIds);

    Optional<CatalogoItemVariacao> findByIdAndEmpresaId(UUID id, UUID empresaId);

    Optional<CatalogoItemVariacao> findByIdAndItemIdAndEmpresaId(UUID id, UUID itemId, UUID empresaId);
}
