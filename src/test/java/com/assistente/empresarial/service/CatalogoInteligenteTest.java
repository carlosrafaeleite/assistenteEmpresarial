package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.*;
import com.assistente.empresarial.enuns.DisponibilidadeCatalogo;
import com.assistente.empresarial.enuns.TipoItemCatalogo;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.exception.ConflictException;
import com.assistente.empresarial.model.*;
import com.assistente.empresarial.repository.*;
import com.assistente.empresarial.security.TenantContext;
import com.assistente.empresarial.service.tool.EnterpriseTool;
import com.assistente.empresarial.service.tool.EnterpriseToolRegistry;
import com.assistente.empresarial.service.tool.ToolExecutionEngine;
import com.assistente.empresarial.service.tool.catalogo.CatalogoToolsFactory;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CatalogoInteligenteTest {

    @TempDir
    Path tempDir;

    private UUID empresaId;
    private UUID assistenteId;

    private CatalogoItemRepository itemRepository;
    private CatalogoItemVariacaoRepository variacaoRepository;
    private CatalogoItemImagemRepository imagemRepository;
    private AssistenteRepository assistenteRepository;
    private EmpresaRepository empresaRepository;
    private FileStorageService fileStorageService;
    private CatalogoService catalogoService;
    private CatalogoToolsFactory catalogoToolsFactory;
    private ObjectMapper objectMapper;

    private Assistente assistente;
    private final Map<UUID, CatalogoItem> itensEmMemoria = new LinkedHashMap<>();
    private final Map<UUID, CatalogoItemVariacao> variacoesEmMemoria = new LinkedHashMap<>();
    private final Map<UUID, CatalogoItemImagem> imagensEmMemoria = new LinkedHashMap<>();

    @BeforeEach
    void setUp() {
        empresaId = UUID.randomUUID();
        assistenteId = UUID.randomUUID();
        TenantContext.setTenantId(empresaId);

        assistente = new Assistente();
        assistente.setId(assistenteId);
        assistente.setEmpresaId(empresaId);
        assistente.setNome("Assistente Estética & Loja");
        assistente.setSlug("estetica-loja");
        assistente.setAtivo(true);
        assistente.setCatalogoAtivo(true);

        itemRepository = mock(CatalogoItemRepository.class);
        variacaoRepository = mock(CatalogoItemVariacaoRepository.class);
        imagemRepository = mock(CatalogoItemImagemRepository.class);
        assistenteRepository = mock(AssistenteRepository.class);
        empresaRepository = mock(EmpresaRepository.class);
        fileStorageService = new FileStorageService(tempDir.toString());

        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        configurarRepositoriosEmMemoria();

        catalogoService = new CatalogoService(
                itemRepository,
                variacaoRepository,
                imagemRepository,
                assistenteRepository,
                empresaRepository,
                fileStorageService
        );
        catalogoToolsFactory = new CatalogoToolsFactory(catalogoService, objectMapper);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private void configurarRepositoriosEmMemoria() {
        when(assistenteRepository.findByIdAndEmpresaId(assistenteId, empresaId))
                .thenReturn(Optional.of(assistente));

        when(itemRepository.save(any(CatalogoItem.class))).thenAnswer(inv -> {
            CatalogoItem item = inv.getArgument(0);
            if (item.getId() == null) {
                item.setId(UUID.randomUUID());
            }
            itensEmMemoria.put(item.getId(), item);
            return item;
        });

        when(itemRepository.findByIdAndEmpresaIdAndAssistenteId(any(), eq(empresaId), eq(assistenteId)))
                .thenAnswer(inv -> {
                    UUID id = inv.getArgument(0);
                    return Optional.ofNullable(itensEmMemoria.get(id));
                });

        when(itemRepository.findByEmpresaIdAndAssistenteIdOrderByDestaqueDescNomeAsc(empresaId, assistenteId))
                .thenAnswer(inv -> new ArrayList<>(itensEmMemoria.values()));

        when(itemRepository.findByEmpresaIdAndAssistenteIdAndDisponibilidadeOrderByDestaqueDescNomeAsc(
                eq(empresaId), eq(assistenteId), any(DisponibilidadeCatalogo.class)))
                .thenAnswer(inv -> {
                    DisponibilidadeCatalogo disp = inv.getArgument(2);
                    List<CatalogoItem> filtrados = new ArrayList<>();
                    for (CatalogoItem it : itensEmMemoria.values()) {
                        if (it.getDisponibilidade() == disp) {
                            filtrados.add(it);
                        }
                    }
                    return filtrados;
                });

        when(itemRepository.findByEmpresaIdAndAssistenteIdAndSkuIgnoreCase(eq(empresaId), eq(assistenteId), anyString()))
                .thenAnswer(inv -> {
                    String sku = inv.getArgument(2);
                    return itensEmMemoria.values().stream()
                            .filter(i -> i.getSku() != null && i.getSku().equalsIgnoreCase(sku))
                            .findFirst();
                });

        doAnswer(inv -> {
            CatalogoItem item = inv.getArgument(0);
            itensEmMemoria.remove(item.getId());
            return null;
        }).when(itemRepository).delete(any(CatalogoItem.class));

        when(variacaoRepository.save(any(CatalogoItemVariacao.class))).thenAnswer(inv -> {
            CatalogoItemVariacao v = inv.getArgument(0);
            if (v.getId() == null) {
                v.setId(UUID.randomUUID());
            }
            variacoesEmMemoria.put(v.getId(), v);
            return v;
        });

        when(variacaoRepository.findByItemIdOrderByNomeAsc(any())).thenAnswer(inv -> {
            UUID itemId = inv.getArgument(0);
            List<CatalogoItemVariacao> list = new ArrayList<>();
            for (CatalogoItemVariacao v : variacoesEmMemoria.values()) {
                if (v.getItem() != null && itemId.equals(v.getItem().getId())) {
                    list.add(v);
                }
            }
            return list;
        });

        when(variacaoRepository.findByItemIdInOrderByNomeAsc(anyCollection())).thenAnswer(inv -> {
            Collection<UUID> ids = inv.getArgument(0);
            List<CatalogoItemVariacao> list = new ArrayList<>();
            for (CatalogoItemVariacao v : variacoesEmMemoria.values()) {
                if (v.getItem() != null && ids.contains(v.getItem().getId())) {
                    list.add(v);
                }
            }
            return list;
        });

        when(variacaoRepository.findByIdAndItemIdAndEmpresaId(any(), any(), eq(empresaId))).thenAnswer(inv -> {
            UUID vid = inv.getArgument(0);
            UUID itemId = inv.getArgument(1);
            CatalogoItemVariacao v = variacoesEmMemoria.get(vid);
            if (v != null && v.getItem() != null && itemId.equals(v.getItem().getId())) {
                return Optional.of(v);
            }
            return Optional.empty();
        });

        when(imagemRepository.save(any(CatalogoItemImagem.class))).thenAnswer(inv -> {
            CatalogoItemImagem img = inv.getArgument(0);
            if (img.getId() == null) {
                img.setId(UUID.randomUUID());
            }
            imagensEmMemoria.put(img.getId(), img);
            return img;
        });

        when(imagemRepository.findById(any())).thenAnswer(inv -> {
            UUID id = inv.getArgument(0);
            return Optional.ofNullable(imagensEmMemoria.get(id));
        });

        when(imagemRepository.findByItemIdOrderByPrincipalDescOrdemAscCreatedAtAsc(any())).thenAnswer(inv -> {
            UUID itemId = inv.getArgument(0);
            List<CatalogoItemImagem> list = new ArrayList<>();
            for (CatalogoItemImagem img : imagensEmMemoria.values()) {
                if (img.getItem() != null && itemId.equals(img.getItem().getId())) {
                    list.add(img);
                }
            }
            list.sort((a, b) -> {
                int p = Boolean.compare(b.getPrincipal(), a.getPrincipal());
                return p != 0 ? p : Integer.compare(a.getOrdem(), b.getOrdem());
            });
            return list;
        });

        when(imagemRepository.findByItemIdInOrderByPrincipalDescOrdemAscCreatedAtAsc(anyCollection())).thenAnswer(inv -> {
            Collection<UUID> ids = inv.getArgument(0);
            List<CatalogoItemImagem> list = new ArrayList<>();
            for (CatalogoItemImagem img : imagensEmMemoria.values()) {
                if (img.getItem() != null && ids.contains(img.getItem().getId())) {
                    list.add(img);
                }
            }
            return list;
        });

        when(imagemRepository.findByIdAndItemIdAndEmpresaId(any(), any(), eq(empresaId))).thenAnswer(inv -> {
            UUID imgId = inv.getArgument(0);
            UUID itemId = inv.getArgument(1);
            CatalogoItemImagem img = imagensEmMemoria.get(imgId);
            if (img != null && img.getItem() != null && itemId.equals(img.getItem().getId())) {
                return Optional.of(img);
            }
            return Optional.empty();
        });

        doAnswer(inv -> {
            CatalogoItemImagem img = inv.getArgument(0);
            imagensEmMemoria.remove(img.getId());
            return null;
        }).when(imagemRepository).delete(any(CatalogoItemImagem.class));
    }

    @Test
    void deveCriarServicoEProdutoFisicoComVariacoesPromocaoEEstoque() {
        // 1. Serviço: Limpeza de pele (Estética, R$ 180, 60 min)
        CatalogoItemRequestDTO reqServico = new CatalogoItemRequestDTO();
        reqServico.setTipo(TipoItemCatalogo.SERVICO);
        reqServico.setNome("Limpeza de pele");
        reqServico.setDescricao("Procedimento facial profundo com extração e máscara calmante");
        reqServico.setPreco(new BigDecimal("180.00"));
        reqServico.setCategoria("Estética");
        reqServico.setDisponibilidade(DisponibilidadeCatalogo.ATIVO);
        reqServico.setDuracaoMinutos(60);
        reqServico.setRegrasObservacoes("Chegar 10 minutos antes e evitar exposição solar por 24h.");
        reqServico.setImagensExternas(List.of("https://cdn.exemplo.com/limpeza-pele.jpg"));

        CatalogoItemResponseDTO servico = catalogoService.criar(assistenteId, reqServico);
        assertNotNull(servico.getId());
        assertEquals(TipoItemCatalogo.SERVICO, servico.getTipo());
        assertEquals(new BigDecimal("180.00"), servico.getPrecoVigente());
        assertEquals(60, servico.getDuracaoMinutos());
        assertTrue(servico.isDisponivelParaVenda());
        assertEquals("https://cdn.exemplo.com/limpeza-pele.jpg", servico.getImagemPrincipalUrl());

        // 2. Produto físico com SKU, preço promocional, fornecedor e variações
        CatalogoItemRequestDTO reqProduto = new CatalogoItemRequestDTO();
        reqProduto.setTipo(TipoItemCatalogo.PRODUTO);
        reqProduto.setNome("Sérum Facial Vitamina C");
        reqProduto.setDescricao("Sérum antioxidante 30ml para pele luminosa");
        reqProduto.setCategoria("Skincare");
        reqProduto.setPreco(new BigDecimal("149.90"));
        reqProduto.setPrecoPromocional(new BigDecimal("119.90"));
        reqProduto.setPromocaoInicio(LocalDateTime.now().minusDays(1));
        reqProduto.setPromocaoFim(LocalDateTime.now().plusDays(10));
        reqProduto.setSku("SER-VITC-30");
        reqProduto.setControlarEstoque(true);
        reqProduto.setFornecedor("DermaLab Brasil");

        CatalogoVariacaoRequestDTO v1 = new CatalogoVariacaoRequestDTO();
        v1.setNome("30ml - Pele Oleosa");
        v1.setSku("SER-VITC-30-OL");
        v1.setEstoqueAtual(8);

        CatalogoVariacaoRequestDTO v2 = new CatalogoVariacaoRequestDTO();
        v2.setNome("30ml - Pele Seca");
        v2.setSku("SER-VITC-30-SE");
        v2.setEstoqueAtual(4);
        reqProduto.setVariacoes(List.of(v1, v2));

        CatalogoItemResponseDTO produto = catalogoService.criar(assistenteId, reqProduto);
        assertTrue(produto.isEmPromocao());
        assertEquals(new BigDecimal("119.90"), produto.getPrecoVigente());
        assertEquals(12, produto.getEstoqueTotal());
        assertEquals("DermaLab Brasil", produto.getFornecedor());
        assertEquals(2, produto.getVariacoes().size());

        // 3. Ajuste de estoque por delta na variação
        CatalogoEstoqueRequestDTO ajuste = new CatalogoEstoqueRequestDTO();
        ajuste.setVariacaoId(produto.getVariacoes().get(0).getId());
        ajuste.setDelta(-3);
        CatalogoItemResponseDTO aposVenda = catalogoService.atualizarEstoque(assistenteId, produto.getId(), ajuste);
        assertEquals(9, aposVenda.getEstoqueTotal());
    }

    @Test
    void deveValidarRegrasDeNegocioSkuDuplicadoPromocaoEEstoqueNegativo() {
        CatalogoItemRequestDTO base = new CatalogoItemRequestDTO();
        base.setTipo(TipoItemCatalogo.PRODUTO);
        base.setNome("Protetor Solar FPS 70");
        base.setPreco(new BigDecimal("90.00"));
        base.setSku("PROT-70");
        base.setControlarEstoque(true);
        base.setEstoqueAtual(2);
        CatalogoItemResponseDTO criado = catalogoService.criar(assistenteId, base);

        // SKU duplicado
        CatalogoItemRequestDTO duplicado = new CatalogoItemRequestDTO();
        duplicado.setNome("Outro Protetor");
        duplicado.setPreco(new BigDecimal("85.00"));
        duplicado.setSku("prot-70");
        assertThrows(ConflictException.class, () -> catalogoService.criar(assistenteId, duplicado));

        // Preço promocional >= preço normal
        CatalogoItemRequestDTO promoInvalida = new CatalogoItemRequestDTO();
        promoInvalida.setNome("Creme Teste");
        promoInvalida.setPreco(new BigDecimal("100.00"));
        promoInvalida.setPrecoPromocional(new BigDecimal("120.00"));
        assertThrows(BusinessException.class, () -> catalogoService.criar(assistenteId, promoInvalida));

        // Baixa de estoque além do disponível
        CatalogoEstoqueRequestDTO deltaExcedente = new CatalogoEstoqueRequestDTO();
        deltaExcedente.setDelta(-5);
        assertThrows(BusinessException.class, () -> catalogoService.atualizarEstoque(assistenteId, criado.getId(), deltaExcedente));
    }

    @Test
    void deveValidarUploadDeImagemComMagicBytesEServirPublicamenteApenasQuandoAtivo() throws Exception {
        CatalogoItemRequestDTO req = new CatalogoItemRequestDTO();
        req.setTipo(TipoItemCatalogo.SERVICO);
        req.setNome("Massagem Relaxante");
        req.setPreco(new BigDecimal("150.00"));
        CatalogoItemResponseDTO item = catalogoService.criar(assistenteId, req);

        // 1. Rejeita arquivo falso disfarçado de PNG
        MockMultipartFile fakePng = new MockMultipartFile(
                "file", "hack.png", "image/png", "NAO_E_UM_PNG".getBytes());
        assertThrows(BusinessException.class, () -> catalogoService.uploadImagem(assistenteId, item.getId(), fakePng, true));

        // 2. Rejeita URL externa maliciosa
        CatalogoImagemExternaRequestDTO xssUrl = new CatalogoImagemExternaRequestDTO();
        xssUrl.setUrl("javascript:alert(1)");
        assertThrows(BusinessException.class, () -> catalogoService.adicionarImagemExterna(assistenteId, item.getId(), xssUrl));

        // 3. Aceita PNG válido com assinatura 89 50 4E 47
        byte[] pngHeader = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00};
        MockMultipartFile validPng = new MockMultipartFile("file", "foto.png", "image/png", pngHeader);
        CatalogoImagemResponseDTO imgDto = catalogoService.uploadImagem(assistenteId, item.getId(), validPng, true);

        assertNotNull(imgDto.getId());
        assertTrue(imgDto.isPrincipal());
        assertTrue(imgDto.getUrl().endsWith("/api/publico/catalogo/imagens/" + imgDto.getId()));

        // Serve publicamente porque catalogoAtivo=true e item ATIVO
        CatalogoService.ImagemArquivoResult arquivo = catalogoService.carregarImagemPublica(imgDto.getId());
        assertTrue(Files.exists(arquivo.path()));
        assertEquals("image/png", arquivo.contentType());

        // Remover imagem apaga do disco também
        Path caminhoSalvo = arquivo.path();
        catalogoService.removerImagem(assistenteId, item.getId(), imgDto.getId());
        assertFalse(Files.exists(caminhoSalvo));
    }

    @Test
    void deveAtivarToolsCondicionalmenteEExecutarBuscaDetalheComparacaoECategorias() throws Exception {
        // Sem itens ativos -> lista vazia
        assertTrue(catalogoToolsFactory.criarFerramentasSeAtivo(assistente, empresaId).isEmpty());

        // Cadastra 2 serviços e 1 produto
        CatalogoItemRequestDTO limpeza = new CatalogoItemRequestDTO();
        limpeza.setTipo(TipoItemCatalogo.SERVICO);
        limpeza.setNome("Limpeza de pele");
        limpeza.setDescricao("Procedimento facial para remoção de cravos e impurezas");
        limpeza.setCategoria("Estética");
        limpeza.setPreco(new BigDecimal("180.00"));
        limpeza.setDuracaoMinutos(60);
        limpeza.setRegrasObservacoes("Evitar maquiagem no dia.");
        catalogoService.criar(assistenteId, limpeza);

        CatalogoItemRequestDTO peeling = new CatalogoItemRequestDTO();
        peeling.setTipo(TipoItemCatalogo.SERVICO);
        peeling.setNome("Peeling de Diamante");
        peeling.setDescricao("Esfoliação facial renovadora para manchas e textura");
        peeling.setCategoria("Estética");
        peeling.setPreco(new BigDecimal("240.00"));
        peeling.setPrecoPromocional(new BigDecimal("199.00"));
        peeling.setDuracaoMinutos(45);
        catalogoService.criar(assistenteId, peeling);

        CatalogoItemRequestDTO creme = new CatalogoItemRequestDTO();
        creme.setTipo(TipoItemCatalogo.PRODUTO);
        creme.setNome("Hidratante Facial Oil-Free");
        creme.setCategoria("Skincare");
        creme.setPreco(new BigDecimal("89.90"));
        creme.setSku("HID-001");
        creme.setControlarEstoque(true);
        creme.setEstoqueAtual(0); // esgotado!
        catalogoService.criar(assistenteId, creme);

        // Quando catalogoAtivo = false -> nenhuma tool
        assistente.setCatalogoAtivo(false);
        assertTrue(catalogoToolsFactory.criarFerramentasSeAtivo(assistente, empresaId).isEmpty());

        // Quando catalogoAtivo = true -> 4 tools
        assistente.setCatalogoAtivo(true);
        TenantContext.clear(); // simula chat público anônimo!
        List<EnterpriseTool> tools = catalogoToolsFactory.criarFerramentasSeAtivo(assistente, empresaId);
        assertEquals(4, tools.size());

        Map<String, EnterpriseTool> byName = new HashMap<>();
        tools.forEach(t -> byName.put(t.getName(), t));

        // 1. buscarCatalogo filtrando apenasDisponiveis=true exclui produto com estoque 0
        JsonNode buscaDisp = objectMapper.readTree(byName.get("buscarCatalogo").execute("{\"apenasDisponiveis\":true}"));
        assertTrue(buscaDisp.get("sucesso").asBoolean());
        assertEquals(2, buscaDisp.get("totalEncontrado").asInt());

        // 2. detalharItemCatalogo por SKU encontra produto e mostra estoque 0 / disponivel=false
        JsonNode detalheSku = objectMapper.readTree(byName.get("detalharItemCatalogo").execute("{\"identificador\":\"HID-001\"}"));
        assertTrue(detalheSku.get("sucesso").asBoolean());
        assertEquals("Hidratante Facial Oil-Free", detalheSku.get("item").get("nome").asText());
        assertFalse(detalheSku.get("item").get("disponivel").asBoolean());
        assertEquals(0, detalheSku.get("item").get("estoqueTotal").asInt());

        // 3. compararItensCatalogo compara Limpeza de pele e Peeling de Diamante
        JsonNode comp = objectMapper.readTree(byName.get("compararItensCatalogo")
                .execute("{\"itens\":\"Limpeza de pele, Peeling de Diamante\"}"));
        assertTrue(comp.get("sucesso").asBoolean());
        assertEquals(2, comp.get("totalComparados").asInt());

        // 4. listarCategoriasCatalogo lista Estética e Skincare
        JsonNode cats = objectMapper.readTree(byName.get("listarCategoriasCatalogo").execute("{}"));
        assertTrue(cats.get("sucesso").asBoolean());
        assertEquals(2, cats.get("totalCategorias").asInt());
    }

    @Test
    void deveIntegrarCatalogoNoChatServiceComToolAgentSemDependenciaDePdf() {
        CatalogoItemRequestDTO limpeza = new CatalogoItemRequestDTO();
        limpeza.setTipo(TipoItemCatalogo.SERVICO);
        limpeza.setNome("Limpeza de pele");
        limpeza.setDescricao("Procedimento facial completo");
        limpeza.setCategoria("Estética");
        limpeza.setPreco(new BigDecimal("180.00"));
        limpeza.setDuracaoMinutos(60);
        limpeza.setRegrasObservacoes("Chegar 10 min antes.");
        catalogoService.criar(assistenteId, limpeza);

        // Simula chat público anônimo
        TenantContext.clear();

        Empresa empresa = new Empresa();
        empresa.setId(empresaId);
        empresa.setNome("Clínica Bela Pele");
        empresa.setSlug("bela-pele");
        empresa.setInteracoesDisponiveis(500);

        Conversa conversa = new Conversa();
        conversa.setId(UUID.randomUUID());
        conversa.setEmpresaId(empresaId);
        conversa.setAssistenteId(assistenteId);

        ConversaRepository conversaRepository = mock(ConversaRepository.class);
        MensagemRepository mensagemRepository = mock(MensagemRepository.class);
        ChatLanguageModel chatModel = mock(ChatLanguageModel.class);
        EmbeddingModel embeddingModel = mock(EmbeddingModel.class);
        @SuppressWarnings("unchecked")
        EmbeddingStore<TextSegment> embeddingStore = mock(EmbeddingStore.class);
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        AdvancedRagService ragService = mock(AdvancedRagService.class);

        when(empresaRepository.findBySlug("bela-pele")).thenReturn(Optional.of(empresa));
        when(assistenteRepository.findBySlugAndEmpresaId("estetica-loja", empresaId)).thenReturn(Optional.of(assistente));
        when(conversaRepository.save(any(Conversa.class))).thenAnswer(inv -> {
            Conversa c = inv.getArgument(0);
            if (c.getId() == null) c.setId(conversa.getId());
            return c;
        });
        when(mensagemRepository.save(any(Mensagem.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mensagemRepository.findByConversaIdOrderByCreatedAtAsc(any())).thenReturn(Collections.emptyList());
        when(ragService.retrieveRelevantContext(any(), any(), any())).thenReturn(RagRetrievalResult.empty());

        // Turno 1 da LLM: solicita tool `buscarCatalogo`; Turno 2: devolve resposta estruturada
        ToolExecutionRequest toolReq = ToolExecutionRequest.builder()
                .id("call-cat-1")
                .name("buscarCatalogo")
                .arguments("{\"termo\":\"limpeza de pele\"}")
                .build();
        AiMessage msgChamadaTool = AiMessage.from(List.of(toolReq));
        AiMessage msgFinal = AiMessage.from("A Limpeza de pele custa R$ 180,00, tem duração de 60 minutos e está disponível!");

        when(chatModel.generate(anyList(), anyList()))
                .thenReturn(Response.from(msgChamadaTool))
                .thenReturn(Response.from(msgFinal));

        EnterpriseToolRegistry registry = new EnterpriseToolRegistry(Collections.emptyList());
        ToolExecutionEngine engine = new ToolExecutionEngine(registry);
        ToolAgentService toolAgentService = new ToolAgentService(chatModel, registry, engine);

        ChatService chatService = new ChatService(
                empresaRepository,
                assistenteRepository,
                conversaRepository,
                mensagemRepository,
                chatModel,
                embeddingModel,
                embeddingStore,
                passwordEncoder,
                new GuardrailsService(),
                new PromptCacheService(),
                new ContextWindowService(mensagemRepository),
                ragService,
                new VectorStoreRepository(embeddingStore, null),
                toolAgentService,
                registry,
                null,
                new AiObservabilityService(),
                null,
                null,
                new RateLimitService(),
                new HumanHandoffService(),
                null,
                null,
                null,
                catalogoToolsFactory
        );

        ChatRequestDTO chatReq = new ChatRequestDTO();
        chatReq.setMensagem("Quanto custa a limpeza de pele e quanto tempo dura?");
        chatReq.setClienteIdentificador("cliente-1");

        ChatResponseDTO resp = chatService.responderPublico("bela-pele", "estetica-loja", chatReq);
        assertNotNull(resp);
        assertTrue(resp.getResposta().contains("180"));
        assertTrue(resp.getResposta().contains("60 minutos"));

        // Verifica que o modelo recebeu as 4 tools de catálogo e o SystemMessage mencionou o módulo de catálogo
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<List<ChatMessage>> msgCaptor = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(chatModel, times(2)).generate(msgCaptor.capture(), anyList());
        String sysPrompt = msgCaptor.getAllValues().get(0).get(0).toString();
        assertTrue(sysPrompt.contains("MÓDULO DE CATÁLOGO INTELIGENTE ATIVO"));
    }

    @Test
    void deveImportarCsvEmLoteComCriacaoAtualizacaoPorSkuETratamentoDeErros() {
        String csvInicial = ""
                + "tipo;nome;descricao;categoria;preco;preco_promocional;disponibilidade;duracao_minutos;regras_observacoes;tags;destaque;sku;controlar_estoque;estoque_atual;fornecedor;imagem_url\n"
                + "SERVICO;Limpeza de pele;Procedimento facial;Estética;R$ 180,00;;ATIVO;60;Chegar 10 min antes;facial;sim;;;;;https://cdn.exemplo.com/limpeza.jpg\n"
                + "PRODUTO;Sérum Vitamina C;Antioxidante 30ml;Skincare;149,90;119,90;ATIVO;;;serum,pele;nao;SER-001;sim;20;DermaLab;\n"
                + "PRODUTO;;Sem nome deve falhar;Skincare;50,00;;;;;;;;;;;\n";

        MockMultipartFile file1 = new MockMultipartFile(
                "file", "catalogo.csv", "text/csv", csvInicial.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        CatalogoImportacaoResponseDTO res1 = catalogoService.importarCsv(assistenteId, file1, true);

        assertEquals(3, res1.getTotalLinhas());
        assertEquals(2, res1.getCriados());
        assertEquals(0, res1.getAtualizados());
        assertEquals(1, res1.getIgnorados());
        assertEquals(1, res1.getErros().size());

        // Segunda importação atualizando o SKU SER-001 com novo preço e estoque
        String csvUpdate = ""
                + "tipo;nome;categoria;preco;sku;controlar_estoque;estoque_atual\n"
                + "PRODUTO;Sérum Vitamina C Renovado;Skincare;159,90;SER-001;sim;35\n";
        MockMultipartFile file2 = new MockMultipartFile(
                "file", "catalogo-update.csv", "text/csv", csvUpdate.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        CatalogoImportacaoResponseDTO res2 = catalogoService.importarCsv(assistenteId, file2, true);

        assertEquals(1, res2.getTotalLinhas());
        assertEquals(0, res2.getCriados());
        assertEquals(1, res2.getAtualizados());
        assertEquals(0, res2.getIgnorados());

        Optional<CatalogoItemResponseDTO> atualizado = catalogoService.buscarDetalheParaChat(empresaId, assistenteId, "SER-001");
        assertTrue(atualizado.isPresent());
        assertEquals("Sérum Vitamina C Renovado", atualizado.get().getNome());
        assertEquals(35, atualizado.get().getEstoqueTotal());

        // Modelo CSV deve conter cabeçalho e BOM
        byte[] modelo = catalogoService.gerarModeloCsv();
        String modeloStr = new String(modelo, java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(modeloStr.contains("tipo;nome;descricao;categoria;preco"));
        assertTrue(modeloStr.contains("Limpeza de pele"));
    }

    @Test
    void deveIgnorarHostDockerInternalNaUrlDaImagemERetornarRelativaParaNavegador() {
        CatalogoItemImagem img = new CatalogoItemImagem();
        img.setId(UUID.randomUUID());

        org.springframework.test.util.ReflectionTestUtils.setField(
                catalogoService, "publicApiUrl", "http://host.docker.internal:8080");
        assertEquals("/api/publico/catalogo/imagens/" + img.getId(), catalogoService.montarUrlPublicaImagem(img));

        org.springframework.test.util.ReflectionTestUtils.setField(
                catalogoService, "publicApiUrl", "https://api.minhaempresa.com.br/");
        assertEquals("https://api.minhaempresa.com.br/api/publico/catalogo/imagens/" + img.getId(),
                catalogoService.montarUrlPublicaImagem(img));
    }

    @Test
    void deveEncontrarServicoComRadicalTypoFiltrosRuidososEEntregarFotoMesmoQuandoLlmOmiteOuNega() throws Exception {
        // Cadastra serviço "formatação" na categoria "Informatica" com tag com typo "Computdor" e imagem local
        CatalogoItemRequestDTO req = new CatalogoItemRequestDTO();
        req.setTipo(TipoItemCatalogo.SERVICO);
        req.setNome("formatação");
        req.setDescricao("Formatação e limpeza");
        req.setCategoria("Informatica");
        req.setTags("Computdor, quebrado, nao funcoina");
        req.setPreco(new BigDecimal("200.00"));
        req.setPrecoPromocional(new BigDecimal("180.00"));
        req.setDuracaoMinutos(60);
        CatalogoItemResponseDTO item = catalogoService.criar(assistenteId, req);

        byte[] pngHeader = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00};
        MockMultipartFile validPng = new MockMultipartFile("file", "planos2.png", "image/png", pngHeader);
        CatalogoImagemResponseDTO img = catalogoService.uploadImagem(assistenteId, item.getId(), validPng, true);

        // 1. Busca com filtros ruidosos enviados por modelos locais (categoria errada + tipo errado + precoMax=0 + radical "formatar")
        List<EnterpriseTool> tools = catalogoToolsFactory.criarFerramentasSeAtivo(assistente, empresaId);
        Map<String, EnterpriseTool> byName = new HashMap<>();
        tools.forEach(t -> byName.put(t.getName(), t));

        JsonNode buscaRuidosa = objectMapper.readTree(byName.get("buscarCatalogo").execute(
                "{\"termo\":\"formatar\",\"categoria\":\"Serviços\",\"tipo\":\"PRODUTO\",\"precoMax\":0}"));
        assertTrue(buscaRuidosa.get("sucesso").asBoolean());
        assertEquals(1, buscaRuidosa.get("totalEncontrado").asInt());
        assertEquals("formatação", buscaRuidosa.get("itens").get(0).get("nome").asText());
        assertTrue(buscaRuidosa.get("itens").get(0).get("temFotos").asBoolean());
        assertTrue(buscaRuidosa.get("itens").get(0).get("imagemMarkdown").asText()
                .contains("/api/publico/catalogo/imagens/" + img.getId()));

        // 2. Busca por "computador" encontra tag "Computdor" (tolerância a erro de digitação)
        JsonNode buscaTypo = objectMapper.readTree(byName.get("buscarCatalogo").execute("{\"termo\":\"computador\"}"));
        assertEquals(1, buscaTypo.get("totalEncontrado").asInt());

        // 3. detalharItemCatalogo com identificador genérico ("esse item") resolve o único item do catálogo
        JsonNode detalheGenerico = objectMapper.readTree(byName.get("detalharItemCatalogo")
                .execute("{\"identificador\":\"esse item\"}"));
        assertTrue(detalheGenerico.get("sucesso").asBoolean());
        assertEquals("formatação", detalheGenerico.get("item").get("nome").asText());
        assertTrue(detalheGenerico.get("item").get("temFotos").asBoolean());

        // 4. Integração no ChatService: ativa tools para "queria formatar meu computador" e entrega imagem
        //    mesmo quando a LLM omite o Markdown ou nega falsamente a existência de foto
        TenantContext.clear();
        Empresa empresa = new Empresa();
        empresa.setId(empresaId);
        empresa.setNome("Tech Support");
        empresa.setSlug("tech-support");
        empresa.setInteracoesDisponiveis(500);

        Conversa conversa = new Conversa();
        conversa.setId(UUID.randomUUID());
        conversa.setEmpresaId(empresaId);
        conversa.setAssistenteId(assistenteId);

        ConversaRepository conversaRepository = mock(ConversaRepository.class);
        MensagemRepository mensagemRepository = mock(MensagemRepository.class);
        ChatLanguageModel chatModel = mock(ChatLanguageModel.class);
        EmbeddingModel embeddingModel = mock(EmbeddingModel.class);
        @SuppressWarnings("unchecked")
        EmbeddingStore<TextSegment> embeddingStore = mock(EmbeddingStore.class);
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        AdvancedRagService ragService = mock(AdvancedRagService.class);

        when(empresaRepository.findBySlug("tech-support")).thenReturn(Optional.of(empresa));
        when(assistenteRepository.findBySlugAndEmpresaId("estetica-loja", empresaId)).thenReturn(Optional.of(assistente));
        when(conversaRepository.save(any(Conversa.class))).thenAnswer(inv -> {
            Conversa c = inv.getArgument(0);
            if (c.getId() == null) c.setId(conversa.getId());
            return c;
        });
        when(mensagemRepository.save(any(Mensagem.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mensagemRepository.findByConversaIdOrderByCreatedAtAsc(any())).thenReturn(Collections.emptyList());
        when(ragService.retrieveRelevantContext(any(), any(), any())).thenReturn(RagRetrievalResult.empty());

        // Cenário A: "queria formatar meu computador" -> ativa tool e anexa imagem mesmo se LLM esquecer Markdown
        ToolExecutionRequest reqBuscar = ToolExecutionRequest.builder()
                .id("call-1")
                .name("buscarCatalogo")
                .arguments("{\"termo\":\"formatar\"}")
                .build();
        // Cenário B: "tem foto?" -> LLM chama detalharItemCatalogo e ainda nega foto falsamente -> salvaguarda corrige e entrega imagem!
        ToolExecutionRequest reqDetalhar = ToolExecutionRequest.builder()
                .id("call-2")
                .name("detalharItemCatalogo")
                .arguments("{\"identificador\":\"esse item\"}")
                .build();

        when(chatModel.generate(anyList(), anyList()))
                .thenReturn(Response.from(AiMessage.from(List.of(reqBuscar))))
                .thenReturn(Response.from(AiMessage.from("O serviço de formatação custa R$ 200,00 (em promoção por R$ 180,00).")))
                .thenReturn(Response.from(AiMessage.from(List.of(reqDetalhar))))
                .thenReturn(Response.from(AiMessage.from("Peço desculpas, não consegui encontrar informações sobre fotos para esse item.")));

        EnterpriseToolRegistry registry = new EnterpriseToolRegistry(Collections.emptyList());
        ToolExecutionEngine engine = new ToolExecutionEngine(registry);
        ToolAgentService toolAgentService = new ToolAgentService(chatModel, registry, engine);

        ChatService chatService = new ChatService(
                empresaRepository,
                assistenteRepository,
                conversaRepository,
                mensagemRepository,
                chatModel,
                embeddingModel,
                embeddingStore,
                passwordEncoder,
                new GuardrailsService(),
                new PromptCacheService(),
                new ContextWindowService(mensagemRepository),
                ragService,
                new VectorStoreRepository(embeddingStore, null),
                toolAgentService,
                registry,
                null,
                new AiObservabilityService(),
                null,
                null,
                new RateLimitService(),
                new HumanHandoffService(),
                null,
                null,
                null,
                catalogoToolsFactory
        );

        ChatRequestDTO req1 = new ChatRequestDTO();
        req1.setMensagem("queria formatar meu computador");
        req1.setClienteIdentificador("cliente-1");
        ChatResponseDTO resp1 = chatService.responderPublico("tech-support", "estetica-loja", req1);
        assertTrue(resp1.getResposta().contains("R$ 180,00"));
        assertTrue(resp1.getResposta().contains("![formatação](/api/publico/catalogo/imagens/" + img.getId() + ")"),
                "Deve anexar imagem do catálogo automaticamente quando a LLM omite o Markdown");

        ChatRequestDTO req2 = new ChatRequestDTO();
        req2.setMensagem("tem foto?");
        req2.setClienteIdentificador("cliente-1");
        ChatResponseDTO resp2 = chatService.responderPublico("tech-support", "estetica-loja", req2);
        assertFalse(resp2.getResposta().contains("não consegui encontrar"),
                "Deve corrigir falso negativo de foto quando o item possui imagem");
        assertTrue(resp2.getResposta().contains("![formatação](/api/publico/catalogo/imagens/" + img.getId() + ")"));
    }
}
