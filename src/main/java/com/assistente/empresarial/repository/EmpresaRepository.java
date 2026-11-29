package com.assistente.empresarial.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.assistente.empresarial.model.Empresa;

@Repository
public interface EmpresaRepository extends JpaRepository<Empresa, UUID> {
    Optional<Empresa> findBySlug(String slug);
    Optional<Empresa> findByEmail(String email);

    /**
     * Débito atômico de 1 interação no chat + registro dos tokens reais para telemetria interna de custo.
     */
    @Modifying
    @Query("UPDATE Empresa e " +
            "SET e.interacoesDisponiveis = CASE WHEN COALESCE(e.interacoesDisponiveis, 0) >= 1 THEN COALESCE(e.interacoesDisponiveis, 0) - 1 ELSE 0 END, " +
            "    e.creditosTokens = CASE WHEN COALESCE(e.interacoesDisponiveis, 0) >= 1 THEN COALESCE(e.interacoesDisponiveis, 0) - 1 ELSE 0 END, " +
            "    e.interacoesConsumidasCiclo = COALESCE(e.interacoesConsumidasCiclo, 0) + 1, " +
            "    e.interacoesConsumidasTotal = COALESCE(e.interacoesConsumidasTotal, 0) + 1, " +
            "    e.tokensConsumidos = COALESCE(e.tokensConsumidos, 0) + :tokensReais, " +
            "    e.updatedAt = CURRENT_TIMESTAMP " +
            "WHERE e.id = :empresaId AND COALESCE(e.interacoesDisponiveis, 0) > 0")
    int consumirInteracaoAtomicamente(@Param("empresaId") UUID empresaId, @Param("tokensReais") long tokensReais);

    /**
     * Registra tokens reais na telemetria interna sem descontar interação extra (ex.: atualização pós-streaming).
     */
    @Modifying
    @Query("UPDATE Empresa e " +
            "SET e.tokensConsumidos = COALESCE(e.tokensConsumidos, 0) + :tokensReais, " +
            "    e.updatedAt = CURRENT_TIMESTAMP " +
            "WHERE e.id = :empresaId")
    int registrarTokensTelemetria(@Param("empresaId") UUID empresaId, @Param("tokensReais") long tokensReais);
}
