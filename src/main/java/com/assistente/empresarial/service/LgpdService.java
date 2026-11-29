package com.assistente.empresarial.service;

import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.exception.ResourceNotFoundException;
import com.assistente.empresarial.model.*;
import com.assistente.empresarial.repository.*;
import com.assistente.empresarial.security.TenantContext;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.filter.MetadataFilterBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Serviço de Conformidade com a LGPD (Lei nº 13.709/2018):
 * - Art. 18, II e V: Exportação/Portabilidade de dados pessoais de um titular.
 * - Art. 18, IV e VI: Direito ao esquecimento (anonimização de conversas + exclusão de mensagens).
 * - Política de retenção de dados: expurgo de conversas antigas.
 * - Encerramento completo de conta da empresa (remove vetores pgvector, arquivos S3/disco, documentos, assistentes e usuários).
 */
@Service
public class LgpdService {

    private static final Logger log = LoggerFactory.getLogger(LgpdService.class);

    private final EmpresaRepository empresaRepository;
    private final UsuarioRepository usuarioRepository;
    private final AssistenteRepository assistenteRepository;
    private final DocumentoRepository documentoRepository;
    private final ConversaRepository conversaRepository;
    private final MensagemRepository mensagemRepository;
    private final FileStorageService fileStorageService;
    private final PromptCacheService promptCacheService;
    private final EmbeddingStore<TextSegment> embeddingStore;
    private final LgpdSolicitacaoLogRepository lgpdLogRepository;

    @Autowired
    public LgpdService(EmpresaRepository empresaRepository,
                       UsuarioRepository usuarioRepository,
                       AssistenteRepository assistenteRepository,
                       DocumentoRepository documentoRepository,
                       ConversaRepository conversaRepository,
                       MensagemRepository mensagemRepository,
                       FileStorageService fileStorageService,
                       PromptCacheService promptCacheService,
                       @Autowired(required = false) EmbeddingStore<TextSegment> embeddingStore,
                       @Autowired(required = false) LgpdSolicitacaoLogRepository lgpdLogRepository) {
        this.empresaRepository = empresaRepository;
        this.usuarioRepository = usuarioRepository;
        this.assistenteRepository = assistenteRepository;
        this.documentoRepository = documentoRepository;
        this.conversaRepository = conversaRepository;
        this.mensagemRepository = mensagemRepository;
        this.fileStorageService = fileStorageService;
        this.promptCacheService = promptCacheService;
        this.embeddingStore = embeddingStore;
        this.lgpdLogRepository = lgpdLogRepository;
    }

    /**
     * Portabilidade/Acesso (Art. 18, II e V LGPD): exporta conversas e mensagens associadas ao titular na empresa atual.
     */
    @Transactional
    public Map<String, Object> exportarDadosTitular(String emailTitular, String identificadorTitular) {
        UUID empresaId = exigirTenantAtual();
        List<Conversa> conversas = localizarConversasTitular(empresaId, emailTitular, identificadorTitular);

        List<Map<String, Object>> conversasExportadas = new ArrayList<>();
        for (Conversa conversa : conversas) {
            List<Mensagem> mensagens = mensagemRepository.findByConversaIdOrderByCreatedAtAsc(conversa.getId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("conversaId", conversa.getId());
            item.put("canal", conversa.getCanal());
            item.put("clienteNome", conversa.getClienteNome());
            item.put("clienteEmail", conversa.getClienteEmail());
            item.put("clienteIdentificador", conversa.getClienteIdentificador());
            item.put("createdAt", conversa.getCreatedAt());
            item.put("updatedAt", conversa.getUpdatedAt());
            item.put("mensagens", mensagens.stream().map(m -> Map.of(
                    "remetente", m.getRemetente() != null ? m.getRemetente() : "",
                    "conteudo", m.getConteudo() != null ? m.getConteudo() : "",
                    "createdAt", String.valueOf(m.getCreatedAt())
            )).collect(Collectors.toList()));
            conversasExportadas.add(item);
        }

        String ref = referenciaTitular(emailTitular, identificadorTitular);
        registrarAuditoria(empresaId, "EXPORTACAO_TITULAR", ref, conversasExportadas.size(),
                "Exportação de dados pessoais concluída conforme Art. 18 da LGPD.");

        Map<String, Object> resposta = new LinkedHashMap<>();
        resposta.put("empresaId", empresaId);
        resposta.put("titular", ref);
        resposta.put("exportadoEm", LocalDateTime.now());
        resposta.put("totalConversas", conversasExportadas.size());
        resposta.put("conversas", conversasExportadas);
        return resposta;
    }

    /**
     * Direito ao esquecimento (Art. 18, IV e VI LGPD): anonimiza dados pessoais do titular e apaga histórico de mensagens.
     */
    @Transactional
    public Map<String, Object> executarDireitoEsquecimento(String emailTitular, String identificadorTitular) {
        UUID empresaId = exigirTenantAtual();
        List<Conversa> conversas = localizarConversasTitular(empresaId, emailTitular, identificadorTitular);

        if (!conversas.isEmpty()) {
            List<UUID> conversaIds = conversas.stream().map(Conversa::getId).collect(Collectors.toList());
            mensagemRepository.deleteByConversaIdIn(conversaIds);

            for (Conversa c : conversas) {
                c.setClienteNome("[ANONIMIZADO LGPD]");
                c.setClienteEmail(null);
                c.setClienteIdentificador("anon-" + UUID.randomUUID().toString().substring(0, 8));
                c.setUpdatedAt(LocalDateTime.now());
            }
            conversaRepository.saveAll(conversas);
        }

        String ref = referenciaTitular(emailTitular, identificadorTitular);
        registrarAuditoria(empresaId, "ESQUECIMENTO_TITULAR", ref, conversas.size(),
                "Dados pessoais anonimizados e mensagens removidas conforme Art. 18 da LGPD.");

        return Map.of(
                "sucesso", true,
                "conversasAnonimizadas", conversas.size(),
                "mensagem", "Dados pessoais do titular anonimizados e mensagens excluídas com sucesso."
        );
    }

    /**
     * Política de retenção: remove conversas e mensagens inativas há mais de N dias da empresa logada.
     */
    @Transactional
    public Map<String, Object> expurgarConversasAntigas(int diasRetencao) {
        if (diasRetencao < 7) {
            throw new BusinessException("O prazo mínimo de retenção para expurgo em lote é de 7 dias.");
        }
        UUID empresaId = exigirTenantAtual();
        LocalDateTime limite = LocalDateTime.now().minusDays(diasRetencao);
        List<Conversa> antigas = conversaRepository.findByEmpresaIdAndUpdatedAtBefore(empresaId, limite);

        if (!antigas.isEmpty()) {
            List<UUID> ids = antigas.stream().map(Conversa::getId).collect(Collectors.toList());
            mensagemRepository.deleteByConversaIdIn(ids);
            conversaRepository.deleteAll(antigas);
        }

        registrarAuditoria(empresaId, "EXPURGO_RETENCAO", "inativas>" + diasRetencao + "d", antigas.size(),
                "Expurgo por política de retenção concluído.");

        return Map.of(
                "sucesso", true,
                "diasRetencao", diasRetencao,
                "conversasRemovidas", antigas.size()
        );
    }

    /**
     * Encerramento definitivo de conta da empresa:
     * apaga vetores pgvector, arquivos no Object Storage/disco, documentos, conversas, mensagens, cache e desativa conta/usuários.
     */
    @Transactional
    public Map<String, Object> encerrarContaEmpresa(String confirmacao) {
        if (!"EXCLUIR CONTA".equals(confirmacao)) {
            throw new BusinessException("Para confirmar o encerramento definitivo, envie confirmacao = 'EXCLUIR CONTA'.");
        }
        UUID empresaId = exigirTenantAtual();
        Empresa empresa = empresaRepository.findById(empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada."));

        // 1. Remover arquivos físicos (S3/R2/disco) e registros de documentos
        List<Documento> documentos = documentoRepository.findByEmpresaId(empresaId);
        for (Documento doc : documentos) {
            if (fileStorageService != null && doc.getCaminhoArquivo() != null) {
                fileStorageService.excluir(doc.getCaminhoArquivo());
            }
        }
        documentoRepository.deleteAll(documentos);

        // 2. Remover vetores no pgvector do tenant
        if (embeddingStore != null) {
            try {
                embeddingStore.removeAll(MetadataFilterBuilder.metadataKey("empresa_id").isEqualTo(empresaId.toString()));
            } catch (Exception e) {
                log.warn("Falha ao remover vetores no encerramento de conta da empresa {}: {}", empresaId, e.getMessage());
            }
        }

        // 3. Limpar Prompt Cache da empresa
        if (promptCacheService != null) {
            promptCacheService.invalidate(empresaId, null);
        }

        // 4. Excluir conversas e mensagens
        List<Conversa> conversas = conversaRepository.findByEmpresaIdOrderByUpdatedAtDesc(empresaId);
        if (!conversas.isEmpty()) {
            List<UUID> conversaIds = conversas.stream().map(Conversa::getId).collect(Collectors.toList());
            mensagemRepository.deleteByConversaIdIn(conversaIds);
            conversaRepository.deleteAll(conversas);
        }

        // 5. Excluir assistentes
        List<Assistente> assistentes = assistenteRepository.findByEmpresaId(empresaId);
        assistenteRepository.deleteAll(assistentes);

        // 6. Desativar e anonimizar usuários da empresa
        List<Usuario> usuarios = usuarioRepository.findByEmpresaId(empresaId);
        for (Usuario u : usuarios) {
            u.setStatus(false);
            u.setNome("[CONTA ENCERRADA]");
            u.setEmail("deleted-" + u.getId() + "@anon.local");
            u.setUpdatedAt(LocalDateTime.now());
        }
        usuarioRepository.saveAll(usuarios);

        // 7. Desativar e anonimizar empresa (mantendo ID para integridade fiscal/auditoria)
        empresa.setStatus(false);
        empresa.setNome("[CONTA ENCERRADA]");
        empresa.setRazaoSocial(null);
        empresa.setDominiosPermitidos(null);
        empresa.setTelegramBotToken(null);
        empresa.setTelegramChatId(null);
        empresa.setTelegramAtivo(false);
        empresa.setWhatsappTransbordo(null);
        empresa.setWhatsappAtivo(false);
        empresa.setEmail("deleted-" + empresa.getId() + "@anon.local");
        empresa.setSlug("deleted-" + empresa.getId().toString().substring(0, 8));
        empresa.setUpdatedAt(LocalDateTime.now());
        empresaRepository.save(empresa);

        registrarAuditoria(empresaId, "ENCERRAMENTO_CONTA_EMPRESA", empresaId.toString(),
                documentos.size() + conversas.size() + usuarios.size(),
                "Conta encerrada: arquivos, vetores, conversas e dados pessoais removidos/anonimizados.");

        return Map.of(
                "sucesso", true,
                "documentosRemovidos", documentos.size(),
                "conversasRemovidas", conversas.size(),
                "usuariosDesativados", usuarios.size(),
                "mensagem", "Conta encerrada e dados removidos/anonimizados conforme LGPD."
        );
    }

    public List<LgpdSolicitacaoLog> listarAuditoriaEmpresa() {
        if (lgpdLogRepository == null) {
            return Collections.emptyList();
        }
        return lgpdLogRepository.findByEmpresaIdOrderByCreatedAtDesc(exigirTenantAtual());
    }

    private List<Conversa> localizarConversasTitular(UUID empresaId, String emailTitular, String identificadorTitular) {
        boolean temEmail = emailTitular != null && !emailTitular.isBlank();
        boolean temId = identificadorTitular != null && !identificadorTitular.isBlank();
        if (!temEmail && !temId) {
            throw new BusinessException("Informe o e-mail ou o identificador do titular para a operação LGPD.");
        }

        Map<UUID, Conversa> unicas = new LinkedHashMap<>();
        if (temEmail) {
            for (Conversa c : conversaRepository.findByEmpresaIdAndClienteEmailIgnoreCase(empresaId, emailTitular.trim())) {
                unicas.put(c.getId(), c);
            }
        }
        if (temId) {
            for (Conversa c : conversaRepository.findByEmpresaIdAndClienteIdentificador(empresaId, identificadorTitular.trim())) {
                unicas.put(c.getId(), c);
            }
        }
        return new ArrayList<>(unicas.values());
    }

    private void registrarAuditoria(UUID empresaId, String tipo, String ref, long qtd, String detalhes) {
        if (lgpdLogRepository == null) {
            return;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String autor = (auth != null && auth.isAuthenticated() && auth.getName() != null) ? auth.getName() : "sistema";
        lgpdLogRepository.save(new LgpdSolicitacaoLog(empresaId, tipo, ref, autor, qtd, detalhes));
    }

    private String referenciaTitular(String email, String id) {
        if (email != null && !email.isBlank()) return email.trim().toLowerCase();
        return id != null ? id.trim() : "";
    }

    private UUID exigirTenantAtual() {
        UUID tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            throw new BusinessException("Contexto da empresa não identificado.");
        }
        return tenantId;
    }
}
