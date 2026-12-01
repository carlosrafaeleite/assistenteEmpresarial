package com.assistente.empresarial.service.tool.catalogo;

import com.assistente.empresarial.dto.*;
import com.assistente.empresarial.enuns.TipoItemCatalogo;
import com.assistente.empresarial.model.Assistente;
import com.assistente.empresarial.model.CatalogoItem;
import com.assistente.empresarial.service.CatalogoService;
import com.assistente.empresarial.service.tool.EnterpriseTool;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Fábrica condicional das 4 Tools do Catálogo Inteligente escopadas por (empresaId, assistenteId).
 * Só expõe ferramentas à LLM quando assistente.isCatalogoAtivo() == true e há ao menos um item ativo cadastrado.
 */
@Component
public class CatalogoToolsFactory {

    private static final Logger log = LoggerFactory.getLogger(CatalogoToolsFactory.class);
    private static final Locale PT_BR = new Locale("pt", "BR");

    private final CatalogoService catalogoService;
    private final ObjectMapper objectMapper;

    /**
     * Contexto por turno de chat para rastrear os itens efetivamente retornados pelas ferramentas do catálogo
     * (garantindo entrega determinística de imagens mesmo em modelos menores como Ollama).
     */
    public static class CatalogoToolSession {
        private final Map<UUID, CatalogoItemResponseDTO> itensConsultados = new LinkedHashMap<>();
        private boolean usouDetalharItem = false;

        public synchronized void registrar(CatalogoItemResponseDTO item) {
            if (item != null && item.getId() != null) {
                itensConsultados.put(item.getId(), item);
            }
        }

        public synchronized void registrarTodos(List<CatalogoItemResponseDTO> itens) {
            if (itens != null) {
                for (CatalogoItemResponseDTO item : itens) {
                    registrar(item);
                }
            }
        }

        public synchronized void marcarDetalhouItem() {
            this.usouDetalharItem = true;
        }

        public synchronized boolean isUsouDetalharItem() {
            return usouDetalharItem;
        }

        public synchronized List<CatalogoItemResponseDTO> getItensConsultados() {
            return new ArrayList<>(itensConsultados.values());
        }
    }

    public CatalogoToolsFactory(CatalogoService catalogoService, ObjectMapper objectMapper) {
        this.catalogoService = catalogoService;
        this.objectMapper = objectMapper;
    }

    public List<CatalogoItem> buscarItensAtivosSeCatalogoHabilitado(Assistente assistente, UUID empresaId) {
        if (assistente == null || empresaId == null || !assistente.isCatalogoAtivo()) {
            return Collections.emptyList();
        }
        return catalogoService.buscarItensAtivosDoAssistente(empresaId, assistente.getId());
    }

    public List<CatalogoItemResponseDTO> buscarItensEnriquecidosParaChat(UUID empresaId, UUID assistenteId, int limite) {
        return catalogoService.buscarItensParaChat(empresaId, assistenteId, null, null, null, null, null, false, false, limite);
    }

    public List<EnterpriseTool> criarFerramentasSeAtivo(Assistente assistente, UUID empresaId) {
        List<CatalogoItem> itensAtivos = buscarItensAtivosSeCatalogoHabilitado(assistente, empresaId);
        if (itensAtivos.isEmpty()) {
            return Collections.emptyList();
        }
        return criarFerramentasParaItens(assistente, empresaId, itensAtivos, null);
    }

    public List<EnterpriseTool> criarFerramentasParaItens(
            Assistente assistente,
            UUID empresaId,
            List<CatalogoItem> itensAtivos) {
        return criarFerramentasParaItens(assistente, empresaId, itensAtivos, null);
    }

    public List<EnterpriseTool> criarFerramentasParaItens(
            Assistente assistente,
            UUID empresaId,
            List<CatalogoItem> itensAtivos,
            CatalogoToolSession session) {
        if (assistente == null || empresaId == null || !assistente.isCatalogoAtivo()
                || itensAtivos == null || itensAtivos.isEmpty()) {
            return Collections.emptyList();
        }
        UUID assistenteId = assistente.getId();
        List<EnterpriseTool> tools = new ArrayList<>(4);
        tools.add(criarToolBuscarCatalogo(empresaId, assistenteId, session));
        tools.add(criarToolDetalharItemCatalogo(empresaId, assistenteId, session));
        tools.add(criarToolCompararItensCatalogo(empresaId, assistenteId, session));
        tools.add(criarToolListarCategoriasCatalogo(empresaId, assistenteId));
        return Collections.unmodifiableList(tools);
    }

    /**
     * Gera um resumo compacto do catálogo para injeção no SystemMessage (baixo custo de tokens).
     */
    public String descreverResumoCatalogoParaPrompt(List<CatalogoItem> itensAtivos) {
        if (itensAtivos == null || itensAtivos.isEmpty()) {
            return "";
        }
        Set<String> categorias = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        long produtos = 0;
        long servicos = 0;
        for (CatalogoItem item : itensAtivos) {
            if (item.getCategoria() != null && !item.getCategoria().isBlank()) {
                categorias.add(item.getCategoria().trim());
            }
            if (item.getTipo() == TipoItemCatalogo.SERVICO) {
                servicos++;
            } else {
                produtos++;
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Total de itens ativos: ").append(itensAtivos.size())
                .append(" (Produtos: ").append(produtos)
                .append(", Serviços: ").append(servicos).append(").");
        if (!categorias.isEmpty()) {
            sb.append(" Categorias: ").append(String.join(", ", categorias)).append(".");
        }

        // Quando o catálogo é enxuto (<= 15 itens), listamos nomes de forma compacta para reduzir erros de busca em modelos menores.
        if (itensAtivos.size() <= 15) {
            sb.append("\nItens disponíveis (consulte sempre as ferramentas para preço, estoque, regras e fotos atualizadas): ");
            sb.append(itensAtivos.stream()
                    .map(i -> i.getNome() + (i.getCategoria() != null ? " [" + i.getCategoria() + "]" : ""))
                    .collect(Collectors.joining("; ")));
            sb.append(".");
        }
        return sb.toString();
    }

    // =========================================================================
    // Tool 1: buscarCatalogo
    // =========================================================================

    private EnterpriseTool criarToolBuscarCatalogo(UUID empresaId, UUID assistenteId, CatalogoToolSession session) {
        return new EnterpriseTool() {
            @Override
            public String getName() {
                return "buscarCatalogo";
            }

            @Override
            public String getDescription() {
                return "Busca, filtra e recomenda produtos e serviços no catálogo estruturado (retorna preço, promoção, duração, disponibilidade, estoque e fotos). Só preencha filtros opcionais (categoria, tipo, precoMin, precoMax) se o cliente pedir explicitamente.";
            }

            @Override
            public ToolSpecification getSpecification() {
                JsonObjectSchema schema = JsonObjectSchema.builder()
                        .addStringProperty("termo", "Palavra-chave, nome do produto/serviço, SKU ou necessidade do cliente (opcional).")
                        .addStringProperty("categoria", "Nome exato da categoria para filtrar — omita se o cliente não especificar (opcional).")
                        .addStringProperty("tipo", "PRODUTO ou SERVICO — omita se não tiver certeza (opcional).")
                        .addNumberProperty("precoMin", "Preço mínimo em reais — omita se não houver filtro de preço (opcional).")
                        .addNumberProperty("precoMax", "Preço máximo em reais — omita se não houver filtro de preço (opcional).")
                        .addBooleanProperty("apenasDisponiveis", "Se true, retorna apenas itens ativos e com estoque disponível (opcional).")
                        .addBooleanProperty("apenasPromocao", "Se true, retorna apenas itens em promoção vigente (opcional).")
                        .build();

                return ToolSpecification.builder()
                        .name(getName())
                        .description(getDescription())
                        .parameters(schema)
                        .build();
            }

            @Override
            public String execute(String jsonArguments) {
                try {
                    JsonNode args = parseArgs(jsonArguments);
                    String termo = textOrNull(args, "termo");
                    String categoria = textOrNull(args, "categoria");
                    TipoItemCatalogo tipo = parseTipo(textOrNull(args, "tipo"));
                    BigDecimal precoMin = decimalOrNull(args, "precoMin");
                    BigDecimal precoMax = decimalOrNull(args, "precoMax");
                    Boolean apenasDisponiveis = boolOrNull(args, "apenasDisponiveis");
                    Boolean apenasPromocao = boolOrNull(args, "apenasPromocao");

                    List<CatalogoItemResponseDTO> itens = catalogoService.buscarItensParaChat(
                            empresaId, assistenteId, termo, categoria, tipo, precoMin, precoMax,
                            apenasDisponiveis, apenasPromocao, 10);

                    boolean usouFallbackCatalogoCompleto = false;
                    if (itens.isEmpty() && (termo != null || categoria != null)) {
                        List<CatalogoItemResponseDTO> todosVisiveis = catalogoService.buscarItensParaChat(
                                empresaId, assistenteId, null, null, null, null, null, apenasDisponiveis, null, 10);
                        if (!todosVisiveis.isEmpty() && todosVisiveis.size() <= 10) {
                            itens = todosVisiveis;
                            usouFallbackCatalogoCompleto = true;
                        }
                    }

                    if (session != null) {
                        session.registrarTodos(itens);
                    }

                    List<Map<String, Object>> resumo = itens.stream()
                            .map(CatalogoToolsFactory.this::formatarResumoItem)
                            .collect(Collectors.toList());

                    Map<String, Object> resposta = new LinkedHashMap<>();
                    resposta.put("sucesso", true);
                    resposta.put("totalEncontrado", resumo.size());
                    resposta.put("itens", resumo);
                    if (usouFallbackCatalogoCompleto) {
                        resposta.put("observacao", "Nenhum item casou literalmente com os filtros; listando os itens disponíveis no catálogo para conferência.");
                    } else if (resumo.isEmpty()) {
                        resposta.put("mensagem", "Nenhum produto ou serviço encontrado com os filtros informados.");
                    }
                    return toJson(resposta);
                } catch (Exception e) {
                    log.warn("Erro em buscarCatalogo: {}", e.getMessage());
                    return toJson(Map.of("sucesso", false, "erro", e.getMessage()));
                }
            }
        };
    }

    // =========================================================================
    // Tool 2: detalharItemCatalogo
    // =========================================================================

    private EnterpriseTool criarToolDetalharItemCatalogo(UUID empresaId, UUID assistenteId, CatalogoToolSession session) {
        return new EnterpriseTool() {
            @Override
            public String getName() {
                return "detalharItemCatalogo";
            }

            @Override
            public String getDescription() {
                return "Retorna a ficha completa de um produto ou serviço (descrição, preço, promoção, duração, regras/condições, estoque, variações, fornecedor e fotos/imagens).";
            }

            @Override
            public ToolSpecification getSpecification() {
                JsonObjectSchema schema = JsonObjectSchema.builder()
                        .addStringProperty("identificador", "Nome exato, SKU ou ID do produto/serviço.")
                        .required("identificador")
                        .build();

                return ToolSpecification.builder()
                        .name(getName())
                        .description(getDescription())
                        .parameters(schema)
                        .build();
            }

            @Override
            public String execute(String jsonArguments) {
                try {
                    JsonNode args = parseArgs(jsonArguments);
                    String identificador = textOrNull(args, "identificador");
                    if (identificador == null) {
                        return toJson(Map.of("sucesso", false, "erro", "Informe o nome ou SKU do item para detalhar."));
                    }

                    Optional<CatalogoItemResponseDTO> itemOpt = catalogoService
                            .buscarDetalheParaChat(empresaId, assistenteId, identificador);
                    if (itemOpt.isEmpty()) {
                        List<String> nomesDisponiveis = catalogoService
                                .buscarItensParaChat(empresaId, assistenteId, null, null, null, null, null, false, false, 5)
                                .stream()
                                .map(CatalogoItemResponseDTO::getNome)
                                .collect(Collectors.toList());
                        Map<String, Object> notFound = new LinkedHashMap<>();
                        notFound.put("sucesso", false);
                        notFound.put("mensagem", "Item não encontrado no catálogo para '" + identificador + "'.");
                        if (!nomesDisponiveis.isEmpty()) {
                            notFound.put("itensDisponiveis", nomesDisponiveis);
                        }
                        return toJson(notFound);
                    }

                    if (session != null) {
                        session.marcarDetalhouItem();
                        session.registrar(itemOpt.get());
                    }

                    Map<String, Object> resposta = new LinkedHashMap<>();
                    resposta.put("sucesso", true);
                    resposta.put("item", formatarDetalheItem(itemOpt.get()));
                    return toJson(resposta);
                } catch (Exception e) {
                    log.warn("Erro em detalharItemCatalogo: {}", e.getMessage());
                    return toJson(Map.of("sucesso", false, "erro", e.getMessage()));
                }
            }
        };
    }

    // =========================================================================
    // Tool 3: compararItensCatalogo
    // =========================================================================

    private EnterpriseTool criarToolCompararItensCatalogo(UUID empresaId, UUID assistenteId, CatalogoToolSession session) {
        return new EnterpriseTool() {
            @Override
            public String getName() {
                return "compararItensCatalogo";
            }

            @Override
            public String getDescription() {
                return "Compara lado a lado de 2 a 5 produtos ou serviços do catálogo (preço, promoção, duração, disponibilidade/estoque, variações e regras) para apoiar recomendações.";
            }

            @Override
            public ToolSpecification getSpecification() {
                JsonObjectSchema schema = JsonObjectSchema.builder()
                        .addStringProperty("itens", "Nomes ou SKUs dos itens a comparar separados por vírgula (ex: 'Limpeza de pele, Peeling de diamante').")
                        .required("itens")
                        .build();

                return ToolSpecification.builder()
                        .name(getName())
                        .description(getDescription())
                        .parameters(schema)
                        .build();
            }

            @Override
            public String execute(String jsonArguments) {
                try {
                    JsonNode args = parseArgs(jsonArguments);
                    List<String> nomes = extrairListaItens(args);
                    if (nomes.size() < 2) {
                        return toJson(Map.of("sucesso", false, "erro", "Informe pelo menos 2 itens separados por vírgula para comparar."));
                    }

                    List<CatalogoItemResponseDTO> encontrados = catalogoService
                            .compararItensParaChat(empresaId, assistenteId, nomes);

                    if (session != null) {
                        session.registrarTodos(encontrados);
                    }

                    List<Map<String, Object>> comparacao = encontrados.stream()
                            .map(CatalogoToolsFactory.this::formatarDetalheItem)
                            .collect(Collectors.toList());

                    Map<String, Object> resposta = new LinkedHashMap<>();
                    resposta.put("sucesso", true);
                    resposta.put("totalComparados", comparacao.size());
                    resposta.put("itens", comparacao);
                    if (comparacao.size() < 2) {
                        resposta.put("aviso", "Não foi possível localizar todos os itens solicitados para comparação.");
                    }
                    return toJson(resposta);
                } catch (Exception e) {
                    log.warn("Erro em compararItensCatalogo: {}", e.getMessage());
                    return toJson(Map.of("sucesso", false, "erro", e.getMessage()));
                }
            }
        };
    }

    // =========================================================================
    // Tool 4: listarCategoriasCatalogo
    // =========================================================================

    private EnterpriseTool criarToolListarCategoriasCatalogo(UUID empresaId, UUID assistenteId) {
        return new EnterpriseTool() {
            @Override
            public String getName() {
                return "listarCategoriasCatalogo";
            }

            @Override
            public String getDescription() {
                return "Lista todas as categorias do catálogo com quantidade de itens, disponibilidade e faixa de preços.";
            }

            @Override
            public ToolSpecification getSpecification() {
                return ToolSpecification.builder()
                        .name(getName())
                        .description(getDescription())
                        .parameters(JsonObjectSchema.builder().build())
                        .build();
            }

            @Override
            public String execute(String jsonArguments) {
                try {
                    List<CatalogoCategoriaResumoDTO> categorias = catalogoService
                            .listarCategoriasAtivas(empresaId, assistenteId);

                    List<Map<String, Object>> lista = new ArrayList<>();
                    for (CatalogoCategoriaResumoDTO c : categorias) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("categoria", c.getCategoria());
                        row.put("totalItens", c.getQuantidadeItens());
                        row.put("disponiveis", c.getQuantidadeDisponiveis());
                        row.put("faixaPreco", formatarMoeda(c.getMenorPreco()) + " a " + formatarMoeda(c.getMaiorPreco()));
                        lista.add(row);
                    }
                    return toJson(Map.of("sucesso", true, "totalCategorias", lista.size(), "categorias", lista));
                } catch (Exception e) {
                    log.warn("Erro em listarCategoriasCatalogo: {}", e.getMessage());
                    return toJson(Map.of("sucesso", false, "erro", e.getMessage()));
                }
            }
        };
    }

    // =========================================================================
    // Formatação e Utilitários JSON
    // =========================================================================

    private Map<String, Object> formatarResumoItem(CatalogoItemResponseDTO dto) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("nome", dto.getNome());
        m.put("tipo", dto.getTipo() != null ? dto.getTipo().name() : "PRODUTO");
        if (dto.getCategoria() != null) m.put("categoria", dto.getCategoria());
        if (dto.getSku() != null) m.put("sku", dto.getSku());
        m.put("preco", formatarMoeda(dto.getPreco()));
        if (dto.isEmPromocao() && dto.getPrecoPromocional() != null) {
            m.put("precoPromocional", formatarMoeda(dto.getPrecoPromocional()));
            m.put("emPromocao", true);
        }
        m.put("precoVigente", formatarMoeda(dto.getPrecoVigente()));
        m.put("disponivel", dto.isDisponivelParaVenda());
        m.put("statusDisponibilidade", dto.getDisponibilidade() != null ? dto.getDisponibilidade().name() : "ATIVO");
        if (dto.getDuracaoMinutos() != null) {
            m.put("duracao", dto.getDuracaoMinutos() + " minutos");
        }
        if (dto.isControlarEstoque() || dto.getEstoqueTotal() != null) {
            m.put("estoque", dto.getEstoqueTotal() != null ? dto.getEstoqueTotal() : 0);
        }
        if (dto.getDescricao() != null) {
            String desc = dto.getDescricao().length() > 180
                    ? dto.getDescricao().substring(0, 177) + "..."
                    : dto.getDescricao();
            m.put("descricao", desc);
        }
        if (!dto.getVariacoes().isEmpty()) {
            List<String> vars = dto.getVariacoes().stream()
                    .filter(CatalogoVariacaoResponseDTO::isAtivo)
                    .map(v -> v.getNome() + (v.getEstoqueAtual() != null ? " (estoque: " + v.getEstoqueAtual() + ")" : ""))
                    .collect(Collectors.toList());
            if (!vars.isEmpty()) {
                m.put("variacoes", vars);
            }
        }
        List<String> urlsImagens = extrairUrlsImagens(dto);
        m.put("temFotos", !urlsImagens.isEmpty());
        if (!urlsImagens.isEmpty()) {
            m.put("imagemPrincipalUrl", urlsImagens.get(0));
            m.put("imagens", urlsImagens);
            m.put("imagemMarkdown", "![" + dto.getNome() + "](" + urlsImagens.get(0) + ")");
        }
        return m;
    }

    private Map<String, Object> formatarDetalheItem(CatalogoItemResponseDTO dto) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("nome", dto.getNome());
        m.put("tipo", dto.getTipo() != null ? dto.getTipo().name() : "PRODUTO");
        if (dto.getCategoria() != null) m.put("categoria", dto.getCategoria());
        if (dto.getSku() != null) m.put("sku", dto.getSku());
        if (dto.getDescricao() != null) m.put("descricao", dto.getDescricao());
        m.put("preco", formatarMoeda(dto.getPreco()));
        m.put("emPromocao", dto.isEmPromocao());
        if (dto.isEmPromocao() && dto.getPrecoPromocional() != null) {
            m.put("precoPromocional", formatarMoeda(dto.getPrecoPromocional()));
            if (dto.getPromocaoFim() != null) {
                m.put("promocaoValidaAte", dto.getPromocaoFim().toString());
            }
        }
        m.put("precoVigente", formatarMoeda(dto.getPrecoVigente()));
        m.put("disponivel", dto.isDisponivelParaVenda());
        m.put("statusDisponibilidade", dto.getDisponibilidade() != null ? dto.getDisponibilidade().name() : "ATIVO");
        if (dto.getDuracaoMinutos() != null) {
            m.put("duracaoMinutos", dto.getDuracaoMinutos());
        }
        if (dto.getRegrasObservacoes() != null) {
            m.put("regrasObservacoes", dto.getRegrasObservacoes());
        }
        if (dto.isControlarEstoque() || dto.getEstoqueTotal() != null) {
            m.put("controlarEstoque", dto.isControlarEstoque());
            m.put("estoqueTotal", dto.getEstoqueTotal() != null ? dto.getEstoqueTotal() : 0);
        }
        if (dto.getFornecedor() != null) {
            m.put("fornecedor", dto.getFornecedor());
        }
        if (!dto.getVariacoes().isEmpty()) {
            List<Map<String, Object>> vars = new ArrayList<>();
            for (CatalogoVariacaoResponseDTO v : dto.getVariacoes()) {
                if (!v.isAtivo()) continue;
                Map<String, Object> vm = new LinkedHashMap<>();
                vm.put("nome", v.getNome());
                if (v.getSku() != null) vm.put("sku", v.getSku());
                vm.put("preco", formatarMoeda(v.getPrecoVigente()));
                if (v.getEstoqueAtual() != null) vm.put("estoque", v.getEstoqueAtual());
                if (v.getAtributosJson() != null) vm.put("atributos", v.getAtributosJson());
                vars.add(vm);
            }
            m.put("variacoes", vars);
        }
        List<String> urlsImagens = extrairUrlsImagens(dto);
        m.put("temFotos", !urlsImagens.isEmpty());
        if (!urlsImagens.isEmpty()) {
            m.put("imagemPrincipalUrl", urlsImagens.get(0));
            m.put("imagens", urlsImagens);
            m.put("imagemMarkdown", "![" + dto.getNome() + "](" + urlsImagens.get(0) + ")");
        }
        return m;
    }

    private List<String> extrairUrlsImagens(CatalogoItemResponseDTO dto) {
        if (dto == null) return Collections.emptyList();
        List<String> urls = new ArrayList<>();
        if (dto.getImagens() != null) {
            for (CatalogoImagemResponseDTO img : dto.getImagens()) {
                if (img != null && img.getUrl() != null && !img.getUrl().isBlank() && !urls.contains(img.getUrl())) {
                    urls.add(img.getUrl());
                }
            }
        }
        if (urls.isEmpty() && dto.getImagemPrincipalUrl() != null && !dto.getImagemPrincipalUrl().isBlank()) {
            urls.add(dto.getImagemPrincipalUrl());
        }
        return urls;
    }

    private List<String> extrairListaItens(JsonNode args) {
        List<String> lista = new ArrayList<>();
        if (args == null) return lista;
        JsonNode node = args.get("itens");
        if (node == null || node.isNull()) return lista;
        if (node.isArray()) {
            for (JsonNode elem : node) {
                if (elem != null && !elem.asText("").isBlank()) {
                    lista.add(elem.asText().trim());
                }
            }
        } else {
            String raw = node.asText("");
            for (String part : raw.split("[,;|]+")) {
                if (!part.isBlank()) {
                    lista.add(part.trim());
                }
            }
        }
        return lista;
    }

    private JsonNode parseArgs(String jsonArguments) {
        if (jsonArguments == null || jsonArguments.isBlank()) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(jsonArguments);
        } catch (Exception e) {
            return objectMapper.createObjectNode();
        }
    }

    private String textOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return null;
        String val = node.get(field).asText("").trim();
        return val.isEmpty() ? null : val;
    }

    private BigDecimal decimalOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return null;
        JsonNode val = node.get(field);
        if (val.isNumber()) {
            return val.decimalValue();
        }
        String raw = val.asText("").trim().replace("R$", "").replace(" ", "").replace(",", ".");
        if (raw.isEmpty()) return null;
        try {
            return new BigDecimal(raw);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Boolean boolOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return null;
        JsonNode val = node.get(field);
        if (val.isBoolean()) return val.asBoolean();
        String s = val.asText("").trim().toLowerCase(Locale.ROOT);
        if ("true".equals(s) || "sim".equals(s) || "1".equals(s)) return true;
        if ("false".equals(s) || "nao".equals(s) || "não".equals(s) || "0".equals(s)) return false;
        return null;
    }

    private TipoItemCatalogo parseTipo(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        if (norm.startsWith("SERV")) return TipoItemCatalogo.SERVICO;
        if (norm.startsWith("PROD")) return TipoItemCatalogo.PRODUTO;
        return null;
    }

    private String formatarMoeda(BigDecimal valor) {
        BigDecimal safe = valor != null ? valor : BigDecimal.ZERO;
        return NumberFormat.getCurrencyInstance(PT_BR).format(safe);
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "{\"sucesso\":false,\"erro\":\"Erro ao serializar resposta\"}";
        }
    }
}
