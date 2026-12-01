package com.assistente.empresarial.repository;

import com.assistente.empresarial.model.CatalogoItemImagem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CatalogoItemImagemRepository extends JpaRepository<CatalogoItemImagem, UUID> {

    List<CatalogoItemImagem> findByItemIdOrderByPrincipalDescOrdemAscCreatedAtAsc(UUID itemId);

    List<CatalogoItemImagem> findByItemIdInOrderByPrincipalDescOrdemAscCreatedAtAsc(Collection<UUID> itemIds);

    Optional<CatalogoItemImagem> findByIdAndItemIdAndEmpresaId(UUID id, UUID itemId, UUID empresaId);

    List<CatalogoItemImagem> findByEmpresaIdAndItemAssistenteId(UUID empresaId, UUID assistenteId);
}
