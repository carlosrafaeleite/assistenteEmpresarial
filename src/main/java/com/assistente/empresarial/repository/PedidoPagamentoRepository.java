package com.assistente.empresarial.repository;

import com.assistente.empresarial.model.PedidoPagamento;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PedidoPagamentoRepository extends JpaRepository<PedidoPagamento, UUID> {

    List<PedidoPagamento> findByEmpresaIdOrderByCreatedAtDesc(UUID empresaId);

    Optional<PedidoPagamento> findByReferenciaExterna(String referenciaExterna);

    Optional<PedidoPagamento> findByMercadoPagoPaymentId(String mercadoPagoPaymentId);
}
