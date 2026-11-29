package com.assistente.empresarial.repository;

import com.assistente.empresarial.enuns.TipoAuthToken;
import com.assistente.empresarial.model.AuthToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface AuthTokenRepository extends JpaRepository<AuthToken, UUID> {

    Optional<AuthToken> findByTokenHashAndTipo(String tokenHash, TipoAuthToken tipo);

    @Modifying
    @Query("UPDATE AuthToken t SET t.revogado = true WHERE t.usuarioId = :usuarioId AND t.tipo = :tipo AND t.revogado = false")
    int revogarTodosPorUsuarioETipo(@Param("usuarioId") UUID usuarioId, @Param("tipo") TipoAuthToken tipo);
}
