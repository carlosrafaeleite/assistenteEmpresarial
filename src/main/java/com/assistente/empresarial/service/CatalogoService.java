package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.*;
import com.assistente.empresarial.enuns.DisponibilidadeCatalogo;
import com.assistente.empresarial.enuns.TipoItemCatalogo;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.exception.ConflictException;
import com.assistente.empresarial.exception.ResourceNotFoundException;
import com.assistente.empresarial.model.Assistente;
import com.assistente.empresarial.model.CatalogoItem;
import com.assistente.empresarial.model.CatalogoItemImagem;
import com.assistente.empresarial.model.CatalogoItemVariacao;
import com.assistente.empresarial.model.Empresa;
import com.assistente.empresarial.repository.*;
import com.assistente.empresarial.security.PermissaoAcessoService;
import com.assistente.empresarial.security.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class CatalogoService {

    private static final Logger log = LoggerFactory.getLogger(CatalogoService.class);
    private static final long MAX_IMAGE_BYTES = 5L * 1024L * 1024L; // 5 MB
    private static final int MAX_IMAGES_PER_ITEM = 10;
    private static final Set<String> ALLOWED_IMAGE_TYPES = Set.of(
            "image/jpeg", "image/jpg", "image/png", "image/webp", "image/gif"
    );

    public record ImagemArquivoResult(Path path, String contentType, String nomeOriginal) {}

    private final CatalogoItemRepository itemRepository;
    private final CatalogoItemVariacaoRepository variacaoRepository;
    private final CatalogoItemImagemRepository imagemRepository;
    private final AssistenteRepository assistenteRepository;
    private final EmpresaRepository empresaRepository;
    private final FileStorageService fileStorageService;

    @Value("${app.public-api.url:}")
    private String publicApiUrl = "";

    @Autowired
    public CatalogoService(CatalogoItemRepository itemRepository,
                           CatalogoItemVariacaoRepository variacaoRepository,
                           CatalogoItemImagemRepository imagemRepository,
                           AssistenteRepository assistenteRepository,
                           EmpresaRepository empresaRepository,
                           FileStorageService fileStorageService) {
        this.itemRepository = itemRepository;
        this.variacaoRepository = variacaoRepository;
        this.imagemRepository = imagemRepository;
        this.assistenteRepository = assistenteRepository;
        this.empresaRepository = empresaRepository;
        this.fileStorageService = fileStorageService;
    }

    // =========================================================================
    // CRUD Administrativo (Painel Multi-Tenant com TenantContext)
    // =========================================================================

    @Transactional(readOnly = true)
    public List<CatalogoItemResponseDTO> listarPorAssistente(
            UUID assistenteId,
            String termo,
            String categoria,
            TipoItemCatalogo tipo,
            DisponibilidadeCatalogo disponibilidade,
            Boolean apenasDisponiveis) {
        UUID empresaId = obterEmpresaIdContexto();
        buscarAssistenteSeguro(assistenteId, empresaId);

        List<CatalogoItem> itens = itemRepository
                .findByEmpresaIdAndAssistenteIdOrderByDestaqueDescNomeAsc(empresaId, assistenteId);

        List<CatalogoItemResponseDTO> dtos = enriquecerLista(itens);
        return filtrarEOrdenarDTOs(dtos, termo, categoria, tipo, disponibilidade, null, null, apenasDisponiveis, null, 200);
    }

    @Transactional(readOnly = true)
    public CatalogoItemResponseDTO buscarPorId(UUID assistenteId, UUID itemId) {
        UUID empresaId = obterEmpresaIdContexto();
        CatalogoItem item = buscarItemSeguro(assistenteId, itemId, empresaId);
        return montarDTO(item);
    }

    @Transactional
    public CatalogoItemResponseDTO criar(UUID assistenteId, CatalogoItemRequestDTO request) {
        UUID empresaId = obterEmpresaIdContexto();
        Assistente assistente = buscarAssistenteSeguro(assistenteId, empresaId);

        validarRegrasItem(request, empresaId, assistenteId, null);

        CatalogoItem item = new CatalogoItem();
        item.setEmpresaId(empresaId);
        item.setAssistente(assistente);
        aplicarDadosItem(item, request);
        item.setCreatedAt(LocalDateTime.now());
        item.setUpdatedAt(LocalDateTime.now());

        CatalogoItem salvo = itemRepository.save(item);

        if (request.getVariacoes() != null && !request.getVariacoes().isEmpty()) {
            for (CatalogoVariacaoRequestDTO vReq : request.getVariacoes()) {
                CatalogoItemVariacao variacao = criarEntidadeVariacao(salvo, empresaId, vReq);
                variacaoRepository.save(variacao);
            }
        }

        if (request.getImagensExternas() != null && !request.getImagensExternas().isEmpty()) {
            int ordem = 0;
            for (String url : request.getImagensExternas()) {
                if (url == null || url.isBlank()) continue;
                if (ordem >= MAX_IMAGES_PER_ITEM) break;
                String urlValidada = validarUrlExterna(url);
                CatalogoItemImagem img = new CatalogoItemImagem();
                img.setEmpresaId(empresaId);
                img.setItem(salvo);
                img.setUrlExterna(urlValidada);
                img.setNomeOriginal(extrairNomeDeUrl(urlValidada));
                img.setOrdem(ordem);
                img.setPrincipal(ordem == 0);
                img.setCreatedAt(LocalDateTime.now());
                imagemRepository.save(img);
                ordem++;
            }
        }

        return montarDTO(salvo);
    }

    @Transactional
    public CatalogoItemResponseDTO atualizar(UUID assistenteId, UUID itemId, CatalogoItemRequestDTO request) {
        UUID empresaId = obterEmpresaIdContexto();
        CatalogoItem item = buscarItemSeguro(assistenteId, itemId, empresaId);

        validarRegrasItem(request, empresaId, assistenteId, itemId);
        aplicarDadosItem(item, request);
        item.setUpdatedAt(LocalDateTime.now());

        CatalogoItem salvo = itemRepository.save(item);
        return montarDTO(salvo);
    }

    @Transactional
    public void excluir(UUID assistenteId, UUID itemId) {
        UUID empresaId = obterEmpresaIdContexto();
        CatalogoItem item = buscarItemSeguro(assistenteId, itemId, empresaId);

        List<CatalogoItemImagem> imagens = imagemRepository.findByItemIdOrderByPrincipalDescOrdemAscCreatedAtAsc(item.getId());
        for (CatalogoItemImagem img : imagens) {
            if (img.getCaminhoArquivo() != null && !img.getCaminhoArquivo().isBlank()) {
                try {
                    fileStorageService.excluir(img.getCaminhoArquivo());
                } catch (Exception e) {
                    log.warn("Falha ao remover arquivo de imagem do catálogo {}: {}", img.getCaminhoArquivo(), e.getMessage());
                }
            }
        }

        itemRepository.delete(item);
    }

    @Transactional
    public CatalogoItemResponseDTO atualizarEstoque(UUID assistenteId, UUID itemId, CatalogoEstoqueRequestDTO request) {
        if (request == null) {
            throw new BusinessException("Dados de atualização de estoque são obrigatórios.");
        }
        UUID empresaId = obterEmpresaIdContexto();
        CatalogoItem item = buscarItemSeguro(assistenteId, itemId, empresaId);

        if (request.getControlarEstoque() != null) {
            item.setControlarEstoque(request.getControlarEstoque());
        }

        if (request.getVariacaoId() != null) {
            CatalogoItemVariacao variacao = variacaoRepository
                    .findByIdAndItemIdAndEmpresaId(request.getVariacaoId(), itemId, empresaId)
                    .orElseThrow(() -> new ResourceNotFoundException("Variação não encontrada para este item."));
            int novoEstoque = calcularNovoEstoque(variacao.getEstoqueAtual(), request.getEstoqueAtual(), request.getDelta());
            variacao.setEstoqueAtual(novoEstoque);
            variacao.setUpdatedAt(LocalDateTime.now());
            variacaoRepository.save(variacao);
        } else {
            int novoEstoque = calcularNovoEstoque(item.getEstoqueAtual(), request.getEstoqueAtual(), request.getDelta());
            item.setEstoqueAtual(novoEstoque);
            if (!item.isControlarEstoqueAtivo() && request.getControlarEstoque() == null) {
                item.setControlarEstoque(true);
            }
        }

        item.setUpdatedAt(LocalDateTime.now());
        CatalogoItem salvo = itemRepository.save(item);
        return montarDTO(salvo);
    }

    @Transactional(readOnly = true)
    public List<CatalogoCategoriaResumoDTO> listarCategorias(UUID assistenteId) {
        UUID empresaId = obterEmpresaIdContexto();
        buscarAssistenteSeguro(assistenteId, empresaId);
        return listarCategoriasAtivas(empresaId, assistenteId);
    }

    // =========================================================================
    // Importação em Lote via CSV e Planilha Modelo
    // =========================================================================

    public byte[] gerarModeloCsv() {
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF'); // UTF-8 BOM para abrir acentos corretamente no Excel
        sb.append("tipo;nome;descricao;categoria;preco;preco_promocional;disponibilidade;duracao_minutos;regras_observacoes;tags;destaque;sku;controlar_estoque;estoque_atual;fornecedor;imagem_url\r\n");
        sb.append("SERVICO;Limpeza de pele;Procedimento facial profundo com extração e máscara calmante;Estética;180,00;;ATIVO;60;Chegar 10 min antes e evitar sol por 24h;facial,pele,estetica;sim;;;;;\r\n");
        sb.append("PRODUTO;Sérum Facial Vitamina C 30ml;Sérum antioxidante para luminosidade e controle de oleosidade;Skincare;149,90;119,90;ATIVO;;Uso diário pela manhã antes do protetor solar;vitamina c,serum,rosto;nao;SER-VITC-30;sim;15;DermaLab Brasil;\r\n");
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    @Transactional
    public CatalogoImportacaoResponseDTO importarCsv(UUID assistenteId, MultipartFile file, boolean atualizarExistentesPorSku) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Envie um arquivo CSV válido para importação.");
        }
        if (file.getSize() > 5L * 1024L * 1024L) {
            throw new BusinessException("O arquivo CSV excede o limite máximo de 5MB.");
        }

        UUID empresaId = obterEmpresaIdContexto();
        Assistente assistente = buscarAssistenteSeguro(assistenteId, empresaId);

        List<String> linhas = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                linhas.add(line);
            }
        } catch (IOException e) {
            throw new BusinessException("Não foi possível ler o arquivo CSV: " + e.getMessage());
        }

        if (linhas.isEmpty()) {
            throw new BusinessException("O arquivo CSV está vazio.");
        }

        String headerLine = linhas.get(0).replace("\uFEFF", "");
        char separador = detectarSeparadorCsv(headerLine);
        List<String> headersRaw = parseLinhaCsv(headerLine, separador);
        Map<String, Integer> colIndex = new HashMap<>();
        for (int i = 0; i < headersRaw.size(); i++) {
            String chave = normalizarCabecalhoCsv(headersRaw.get(i));
            if (!chave.isEmpty()) {
                colIndex.putIfAbsent(chave, i);
            }
        }

        if (!colIndex.containsKey("nome") || !colIndex.containsKey("preco")) {
            throw new BusinessException("O CSV deve conter pelo menos as colunas 'nome' e 'preco' no cabeçalho.");
        }

        CatalogoImportacaoResponseDTO resultado = new CatalogoImportacaoResponseDTO();
        int maxLinhas = 1000;

        for (int idx = 1; idx < linhas.size(); idx++) {
            String raw = linhas.get(idx);
            if (raw == null || raw.isBlank()) {
                continue;
            }
            if (resultado.getTotalLinhas() >= maxLinhas) {
                resultado.getErros().add("Limite máximo de " + maxLinhas + " itens por importação atingido. Linhas excedentes foram ignoradas.");
                break;
            }
            resultado.setTotalLinhas(resultado.getTotalLinhas() + 1);
            int numeroLinha = idx + 1;

            try {
                List<String> cols = parseLinhaCsv(raw, separador);
                CatalogoItemRequestDTO req = montarRequestDeLinhaCsv(cols, colIndex);
                String sku = trimToNull(req.getSku());

                Optional<CatalogoItem> existentePorSku = (sku != null)
                        ? itemRepository.findByEmpresaIdAndAssistenteIdAndSkuIgnoreCase(empresaId, assistenteId, sku)
                        : Optional.empty();

                if (existentePorSku.isPresent() && atualizarExistentesPorSku) {
                    CatalogoItem existente = existentePorSku.get();
                    validarRegrasItem(req, empresaId, assistenteId, existente.getId());
                    aplicarDadosItem(existente, req);
                    existente.setUpdatedAt(LocalDateTime.now());
                    itemRepository.save(existente);
                    vincularImagensExternasImportacao(existente, empresaId, req.getImagensExternas());
                    resultado.setAtualizados(resultado.getAtualizados() + 1);
                } else {
                    validarRegrasItem(req, empresaId, assistenteId, null);
                    CatalogoItem novo = new CatalogoItem();
                    novo.setEmpresaId(empresaId);
                    novo.setAssistente(assistente);
                    aplicarDadosItem(novo, req);
                    novo.setCreatedAt(LocalDateTime.now());
                    novo.setUpdatedAt(LocalDateTime.now());
                    CatalogoItem salvo = itemRepository.save(novo);
                    vincularImagensExternasImportacao(salvo, empresaId, req.getImagensExternas());
                    resultado.setCriados(resultado.getCriados() + 1);
                }
            } catch (Exception ex) {
                resultado.setIgnorados(resultado.getIgnorados() + 1);
                resultado.getErros().add("Linha " + numeroLinha + ": " + ex.getMessage());
            }
        }

        return resultado;
    }

    private void vincularImagensExternasImportacao(CatalogoItem item, UUID empresaId, List<String> urls) {
        if (urls == null || urls.isEmpty()) return;
        List<CatalogoItemImagem> existentes = imagemRepository.findByItemIdOrderByPrincipalDescOrdemAscCreatedAtAsc(item.getId());
        Set<String> jaSalvas = existentes.stream()
                .map(CatalogoItemImagem::getUrlExterna)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        int ordem = existentes.size();
        for (String u : urls) {
            if (ordem >= MAX_IMAGES_PER_ITEM) break;
            if (u == null || u.isBlank() || jaSalvas.contains(u.trim())) continue;
            String validada = validarUrlExterna(u);
            CatalogoItemImagem img = new CatalogoItemImagem();
            img.setEmpresaId(empresaId);
            img.setItem(item);
            img.setUrlExterna(validada);
            img.setNomeOriginal(extrairNomeDeUrl(validada));
            img.setOrdem(ordem);
            img.setPrincipal(ordem == 0 && existentes.isEmpty());
            img.setCreatedAt(LocalDateTime.now());
            imagemRepository.save(img);
            jaSalvas.add(validada);
            ordem++;
        }
    }

    private CatalogoItemRequestDTO montarRequestDeLinhaCsv(List<String> cols, Map<String, Integer> colIndex) {
        CatalogoItemRequestDTO req = new CatalogoItemRequestDTO();

        String tipoRaw = valorCsv(cols, colIndex, "tipo");
        if (tipoRaw != null && normalizar(tipoRaw).startsWith("serv")) {
            req.setTipo(TipoItemCatalogo.SERVICO);
        } else {
            req.setTipo(TipoItemCatalogo.PRODUTO);
        }

        String nome = valorCsv(cols, colIndex, "nome");
        if (nome == null || nome.isBlank()) {
            throw new BusinessException("Nome obrigatório.");
        }
        req.setNome(nome);
        req.setDescricao(valorCsv(cols, colIndex, "descricao"));
        req.setCategoria(valorCsv(cols, colIndex, "categoria"));

        BigDecimal preco = parseDecimalCsv(valorCsv(cols, colIndex, "preco"), true, "preco");
        req.setPreco(preco);
        req.setPrecoPromocional(parseDecimalCsv(valorCsv(cols, colIndex, "preco_promocional"), false, "preco_promocional"));

        String dispRaw = valorCsv(cols, colIndex, "disponibilidade");
        if (dispRaw != null && !dispRaw.isBlank()) {
            String dNorm = normalizar(dispRaw);
            if (dNorm.startsWith("inat")) {
                req.setDisponibilidade(DisponibilidadeCatalogo.INATIVO);
            } else if (dNorm.startsWith("indisp") || dNorm.contains("esgot")) {
                req.setDisponibilidade(DisponibilidadeCatalogo.INDISPONIVEL);
            } else {
                req.setDisponibilidade(DisponibilidadeCatalogo.ATIVO);
            }
        } else {
            req.setDisponibilidade(DisponibilidadeCatalogo.ATIVO);
        }

        req.setDuracaoMinutos(parseIntCsv(valorCsv(cols, colIndex, "duracao_minutos"), "duracao_minutos"));
        req.setRegrasObservacoes(valorCsv(cols, colIndex, "regras_observacoes"));
        req.setTags(valorCsv(cols, colIndex, "tags"));
        req.setDestaque(parseBoolCsv(valorCsv(cols, colIndex, "destaque"), false));
        req.setSku(valorCsv(cols, colIndex, "sku"));
        req.setEstoqueAtual(parseIntCsv(valorCsv(cols, colIndex, "estoque_atual"), "estoque_atual"));
        Boolean controlar = parseBoolCsv(valorCsv(cols, colIndex, "controlar_estoque"), null);
        req.setControlarEstoque(controlar != null ? controlar : (req.getTipo() == TipoItemCatalogo.PRODUTO && req.getEstoqueAtual() != null));
        req.setFornecedor(valorCsv(cols, colIndex, "fornecedor"));

        String imgsRaw = valorCsv(cols, colIndex, "imagem_url");
        if (imgsRaw != null && !imgsRaw.isBlank()) {
            List<String> urls = Arrays.stream(imgsRaw.split("\\|"))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .collect(Collectors.toList());
            req.setImagensExternas(urls);
        }

        return req;
    }

    private char detectarSeparadorCsv(String headerLine) {
        long semicolons = headerLine.chars().filter(c -> c == ';').count();
        long commas = headerLine.chars().filter(c -> c == ',').count();
        return semicolons >= commas ? ';' : ',';
    }

    private List<String> parseLinhaCsv(String line, char sep) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    current.append(c);
                }
            } else {
                if (c == '"') {
                    inQuotes = true;
                } else if (c == sep) {
                    fields.add(current.toString().trim());
                    current.setLength(0);
                } else {
                    current.append(c);
                }
            }
        }
        fields.add(current.toString().trim());
        return fields;
    }

    private String normalizarCabecalhoCsv(String raw) {
        String n = normalizar(raw).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if ("valor".equals(n)) return "preco";
        if ("valor_promocional".equals(n) || "promocao".equals(n) || "preco_promo".equals(n)) return "preco_promocional";
        if ("duracao".equals(n) || "tempo".equals(n)) return "duracao_minutos";
        if ("regras".equals(n) || "observacoes".equals(n) || "condicoes".equals(n)) return "regras_observacoes";
        if ("codigo".equals(n) || "codigo_sku".equals(n)) return "sku";
        if ("estoque".equals(n) || "quantidade".equals(n)) return "estoque_atual";
        if ("status".equals(n)) return "disponibilidade";
        if ("imagem".equals(n) || "imagens".equals(n) || "foto".equals(n) || "fotos".equals(n) || "url_imagem".equals(n)) return "imagem_url";
        return n;
    }

    private String valorCsv(List<String> cols, Map<String, Integer> colIndex, String key) {
        Integer idx = colIndex.get(key);
        if (idx == null || idx >= cols.size()) return null;
        String v = cols.get(idx);
        return (v == null || v.isBlank()) ? null : v.trim();
    }

    private BigDecimal parseDecimalCsv(String raw, boolean obrigatorio, String campo) {
        if (raw == null || raw.isBlank()) {
            if (obrigatorio) {
                throw new BusinessException("Campo '" + campo + "' é obrigatório.");
            }
            return null;
        }
        String cleaned = raw.replace("R$", "").replace(" ", "").trim();
        if (cleaned.contains(",") && cleaned.contains(".")) {
            if (cleaned.lastIndexOf(',') > cleaned.lastIndexOf('.')) {
                cleaned = cleaned.replace(".", "").replace(",", ".");
            } else {
                cleaned = cleaned.replace(",", "");
            }
        } else if (cleaned.contains(",")) {
            cleaned = cleaned.replace(",", ".");
        }
        try {
            return new BigDecimal(cleaned);
        } catch (NumberFormatException e) {
            throw new BusinessException("Valor numérico inválido em '" + campo + "': " + raw);
        }
    }

    private Integer parseIntCsv(String raw, String campo) {
        if (raw == null || raw.isBlank()) return null;
        String cleaned = raw.replaceAll("[^0-9-]", "");
        if (cleaned.isEmpty()) return null;
        try {
            return Integer.parseInt(cleaned);
        } catch (NumberFormatException e) {
            throw new BusinessException("Número inteiro inválido em '" + campo + "': " + raw);
        }
    }

    private Boolean parseBoolCsv(String raw, Boolean defaultVal) {
        if (raw == null || raw.isBlank()) return defaultVal;
        String n = normalizar(raw);
        if ("sim".equals(n) || "true".equals(n) || "1".equals(n) || "s".equals(n) || "ativo".equals(n)) return true;
        if ("nao".equals(n) || "false".equals(n) || "0".equals(n) || "n".equals(n)) return false;
        return defaultVal;
    }

    // =========================================================================
    // Variações
    // =========================================================================

    @Transactional
    public CatalogoVariacaoResponseDTO adicionarVariacao(UUID assistenteId, UUID itemId, CatalogoVariacaoRequestDTO request) {
        UUID empresaId = obterEmpresaIdContexto();
        CatalogoItem item = buscarItemSeguro(assistenteId, itemId, empresaId);

        validarVariacao(request);
        CatalogoItemVariacao variacao = criarEntidadeVariacao(item, empresaId, request);
        CatalogoItemVariacao salva = variacaoRepository.save(variacao);
        return toVariacaoDTO(salva, item);
    }

    @Transactional
    public CatalogoVariacaoResponseDTO atualizarVariacao(
            UUID assistenteId, UUID itemId, UUID variacaoId, CatalogoVariacaoRequestDTO request) {
        UUID empresaId = obterEmpresaIdContexto();
        CatalogoItem item = buscarItemSeguro(assistenteId, itemId, empresaId);
        CatalogoItemVariacao variacao = variacaoRepository
                .findByIdAndItemIdAndEmpresaId(variacaoId, itemId, empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Variação não encontrada para este item."));

        validarVariacao(request);
        aplicarDadosVariacao(variacao, request);
        variacao.setUpdatedAt(LocalDateTime.now());
        return toVariacaoDTO(variacaoRepository.save(variacao), item);
    }

    @Transactional
    public void removerVariacao(UUID assistenteId, UUID itemId, UUID variacaoId) {
        UUID empresaId = obterEmpresaIdContexto();
        buscarItemSeguro(assistenteId, itemId, empresaId);
        CatalogoItemVariacao variacao = variacaoRepository
                .findByIdAndItemIdAndEmpresaId(variacaoId, itemId, empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Variação não encontrada para este item."));
        variacaoRepository.delete(variacao);
    }

    // =========================================================================
    // Imagens (Upload seguro local/S3 ou URL externa)
    // =========================================================================

    @Transactional
    public CatalogoImagemResponseDTO uploadImagem(UUID assistenteId, UUID itemId, MultipartFile file, Boolean principal) {
        UUID empresaId = obterEmpresaIdContexto();
        CatalogoItem item = buscarItemSeguro(assistenteId, itemId, empresaId);

        List<CatalogoItemImagem> existentes = imagemRepository.findByItemIdOrderByPrincipalDescOrdemAscCreatedAtAsc(itemId);
        if (existentes.size() >= MAX_IMAGES_PER_ITEM) {
            throw new BusinessException("Limite máximo de " + MAX_IMAGES_PER_ITEM + " imagens por item atingido.");
        }

        String contentTypeValidado = validarArquivoImagem(file);
        String extensao = resolverExtensaoImagem(contentTypeValidado, file.getOriginalFilename());
        String nomeSalvo = "catalogo_" + itemId + "_" + UUID.randomUUID() + "." + extensao;

        String caminhoSalvo = fileStorageService.armazenar(file, empresaId, nomeSalvo);

        boolean definirPrincipal = existentes.isEmpty() || Boolean.TRUE.equals(principal);
        if (definirPrincipal) {
            desmarcarOutrasPrincipais(existentes);
        }

        CatalogoItemImagem img = new CatalogoItemImagem();
        img.setEmpresaId(empresaId);
        img.setItem(item);
        img.setNomeOriginal(file.getOriginalFilename() != null ? file.getOriginalFilename().trim() : nomeSalvo);
        img.setContentType(contentTypeValidado);
        img.setCaminhoArquivo(caminhoSalvo);
        img.setOrdem(existentes.size());
        img.setPrincipal(definirPrincipal);
        img.setCreatedAt(LocalDateTime.now());

        return toImagemDTO(imagemRepository.save(img));
    }

    @Transactional
    public CatalogoImagemResponseDTO adicionarImagemExterna(
            UUID assistenteId, UUID itemId, CatalogoImagemExternaRequestDTO request) {
        if (request == null) {
            throw new BusinessException("Dados da imagem são obrigatórios.");
        }
        UUID empresaId = obterEmpresaIdContexto();
        CatalogoItem item = buscarItemSeguro(assistenteId, itemId, empresaId);

        List<CatalogoItemImagem> existentes = imagemRepository.findByItemIdOrderByPrincipalDescOrdemAscCreatedAtAsc(itemId);
        if (existentes.size() >= MAX_IMAGES_PER_ITEM) {
            throw new BusinessException("Limite máximo de " + MAX_IMAGES_PER_ITEM + " imagens por item atingido.");
        }

        String urlValidada = validarUrlExterna(request.getUrl());
        boolean definirPrincipal = existentes.isEmpty() || Boolean.TRUE.equals(request.getPrincipal());
        if (definirPrincipal) {
            desmarcarOutrasPrincipais(existentes);
        }

        CatalogoItemImagem img = new CatalogoItemImagem();
        img.setEmpresaId(empresaId);
        img.setItem(item);
        img.setUrlExterna(urlValidada);
        img.setNomeOriginal(request.getNomeOriginal() != null && !request.getNomeOriginal().isBlank()
                ? request.getNomeOriginal().trim()
                : extrairNomeDeUrl(urlValidada));
        img.setOrdem(request.getOrdem() != null ? Math.max(0, request.getOrdem()) : existentes.size());
        img.setPrincipal(definirPrincipal);
        img.setCreatedAt(LocalDateTime.now());

        return toImagemDTO(imagemRepository.save(img));
    }

    @Transactional
    public CatalogoImagemResponseDTO definirImagemPrincipal(UUID assistenteId, UUID itemId, UUID imagemId) {
        UUID empresaId = obterEmpresaIdContexto();
        buscarItemSeguro(assistenteId, itemId, empresaId);

        List<CatalogoItemImagem> todas = imagemRepository.findByItemIdOrderByPrincipalDescOrdemAscCreatedAtAsc(itemId);
        CatalogoItemImagem alvo = todas.stream()
                .filter(i -> i.getId().equals(imagemId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Imagem não encontrada para este item."));

        for (CatalogoItemImagem img : todas) {
            boolean ehAlvo = img.getId().equals(imagemId);
            if (img.getPrincipal() != ehAlvo) {
                img.setPrincipal(ehAlvo);
                imagemRepository.save(img);
            }
        }
        return toImagemDTO(alvo);
    }

    @Transactional
    public void removerImagem(UUID assistenteId, UUID itemId, UUID imagemId) {
        UUID empresaId = obterEmpresaIdContexto();
        buscarItemSeguro(assistenteId, itemId, empresaId);

        CatalogoItemImagem img = imagemRepository.findByIdAndItemIdAndEmpresaId(imagemId, itemId, empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Imagem não encontrada para este item."));

        boolean eraPrincipal = img.getPrincipal();
        String caminho = img.getCaminhoArquivo();
        imagemRepository.delete(img);

        if (caminho != null && !caminho.isBlank()) {
            try {
                fileStorageService.excluir(caminho);
            } catch (Exception e) {
                log.warn("Falha ao remover arquivo de imagem {}: {}", caminho, e.getMessage());
            }
        }

        if (eraPrincipal) {
            List<CatalogoItemImagem> restantes = imagemRepository.findByItemIdOrderByPrincipalDescOrdemAscCreatedAtAsc(itemId);
            if (!restantes.isEmpty()) {
                CatalogoItemImagem novaPrincipal = restantes.get(0);
                novaPrincipal.setPrincipal(true);
                imagemRepository.save(novaPrincipal);
            }
        }
    }

    @Transactional(readOnly = true)
    public ImagemArquivoResult carregarImagemAutenticada(UUID assistenteId, UUID itemId, UUID imagemId) {
        UUID empresaId = obterEmpresaIdContexto();
        buscarItemSeguro(assistenteId, itemId, empresaId);

        CatalogoItemImagem img = imagemRepository.findByIdAndItemIdAndEmpresaId(imagemId, itemId, empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Imagem não encontrada."));
        if (img.getCaminhoArquivo() == null || img.getCaminhoArquivo().isBlank()) {
            throw new ResourceNotFoundException("Esta imagem utiliza URL externa e não possui arquivo local.");
        }
        Path path = fileStorageService.carregar(img.getCaminhoArquivo());
        return new ImagemArquivoResult(
                path,
                img.getContentType() != null ? img.getContentType() : "application/octet-stream",
                img.getNomeOriginal() != null ? img.getNomeOriginal() : "imagem"
        );
    }

    @Transactional(readOnly = true)
    public ImagemArquivoResult carregarImagemPublica(UUID imagemId) {
        CatalogoItemImagem img = imagemRepository.findById(imagemId)
                .orElseThrow(() -> new ResourceNotFoundException("Imagem não encontrada."));
        CatalogoItem item = img.getItem();
        if (item == null || item.getAssistente() == null
                || !item.getAssistente().isAtivo()
                || !item.getAssistente().isCatalogoAtivo()
                || item.getDisponibilidade() == DisponibilidadeCatalogo.INATIVO) {
            throw new ResourceNotFoundException("Imagem não disponível publicamente.");
        }
        if (img.getCaminhoArquivo() == null || img.getCaminhoArquivo().isBlank()) {
            throw new ResourceNotFoundException("Imagem sem arquivo local.");
        }
        Path path = fileStorageService.carregar(img.getCaminhoArquivo());
        return new ImagemArquivoResult(
                path,
                img.getContentType() != null ? img.getContentType() : "application/octet-stream",
                img.getNomeOriginal() != null ? img.getNomeOriginal() : "imagem"
        );
    }

    // =========================================================================
    // Consultas Públicas & Inteligentes para IA (Tenant-safe sem TenantContext)
    // =========================================================================

    @Transactional(readOnly = true)
    public List<CatalogoItemResponseDTO> listarPublicoPorSlug(
            String empresaSlug,
            String assistenteSlug,
            String termo,
            String categoria,
            TipoItemCatalogo tipo) {
        Empresa empresa = empresaRepository.findBySlug(empresaSlug)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada."));
        Assistente assistente = assistenteRepository.findBySlugAndEmpresaId(assistenteSlug, empresa.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Assistente não encontrado."));
        if (!assistente.isAtivo() || !assistente.isCatalogoAtivo()) {
            return Collections.emptyList();
        }
        return buscarItensParaChat(empresa.getId(), assistente.getId(), termo, categoria, tipo, null, null, false, false, 100);
    }

    @Transactional(readOnly = true)
    public List<CatalogoItem> buscarItensAtivosDoAssistente(UUID empresaId, UUID assistenteId) {
        if (empresaId == null || assistenteId == null) {
            return Collections.emptyList();
        }
        List<CatalogoItem> ativos = itemRepository
                .findByEmpresaIdAndAssistenteIdAndDisponibilidadeOrderByDestaqueDescNomeAsc(
                        empresaId, assistenteId, DisponibilidadeCatalogo.ATIVO);
        return ativos != null ? ativos : Collections.emptyList();
    }

    private static final Set<String> STOPWORDS_BUSCA = Set.of(
            "de", "da", "do", "das", "dos", "para", "com", "por", "uma", "uns", "umas",
            "que", "qual", "quais", "quanto", "custa", "valor", "preco", "tem", "ter",
            "foto", "fotos", "imagem", "imagens", "servico", "servicos", "produto", "produtos",
            "item", "itens", "disponivel", "disponiveis", "esta", "estao", "esse", "este",
            "essa", "isto", "isso", "meu", "minha", "seu", "sua", "sobre", "mais", "info",
            "informacao", "informacoes", "detalhe", "detalhes", "catalogo", "queria", "quero",
            "preciso", "gostaria", "saber", "ver", "mostrar", "mostra"
    );

    private static final Set<String> CATEGORIAS_GENERICAS = Set.of(
            "todos", "todas", "geral", "qualquer", "nenhuma", "null", "none",
            "servico", "servicos", "produto", "produtos", "catalogo", "item", "itens"
    );

    @Transactional(readOnly = true)
    public List<CatalogoItemResponseDTO> buscarItensParaChat(
            UUID empresaId,
            UUID assistenteId,
            String termo,
            String categoria,
            TipoItemCatalogo tipo,
            BigDecimal precoMin,
            BigDecimal precoMax,
            Boolean apenasDisponiveis,
            Boolean apenasPromocao,
            int limite) {
        if (empresaId == null || assistenteId == null) {
            return Collections.emptyList();
        }

        List<CatalogoItem> todos = itemRepository
                .findByEmpresaIdAndAssistenteIdOrderByDestaqueDescNomeAsc(empresaId, assistenteId);
        // No chat público nunca expomos itens INATIVOS (rascunhos/arquivados), mas mantemos INDISPONIVEL
        // quando apenasDisponiveis=false para o assistente poder informar corretamente "esgotado/temporariamente indisponível".
        List<CatalogoItem> visiveis = todos.stream()
                .filter(i -> i.getDisponibilidade() != DisponibilidadeCatalogo.INATIVO)
                .collect(Collectors.toList());

        List<CatalogoItemResponseDTO> dtos = enriquecerLista(visiveis);
        int lim = limite > 0 ? Math.min(limite, 30) : 10;

        // Sanitiza filtros ruidosos frequentemente enviados por modelos menores (ex: precoMax=0, categoria="serviços")
        BigDecimal precoMinEfetivo = (precoMin != null && precoMin.compareTo(BigDecimal.ZERO) > 0) ? precoMin : null;
        BigDecimal precoMaxEfetivo = (precoMax != null && precoMax.compareTo(BigDecimal.ZERO) > 0) ? precoMax : null;
        String categoriaEfetiva = sanitizarCategoriaFiltro(categoria, dtos);

        List<CatalogoItemResponseDTO> encontrados = filtrarEOrdenarDTOs(
                dtos, termo, categoriaEfetiva, tipo, null,
                precoMinEfetivo, precoMaxEfetivo, apenasDisponiveis, apenasPromocao, lim);

        // Relaxamento progressivo quando o modelo enviou filtros combinados restritivos demais (ex: categoria/tipo errados com termo válido)
        if (encontrados.isEmpty() && !dtos.isEmpty()) {
            boolean tinhaTermo = termo != null && !termo.isBlank();
            boolean tinhaFiltroSecundario = categoriaEfetiva != null || tipo != null
                    || Boolean.TRUE.equals(apenasPromocao) || precoMinEfetivo != null || precoMaxEfetivo != null;

            if (tinhaTermo && tinhaFiltroSecundario) {
                encontrados = filtrarEOrdenarDTOs(
                        dtos, termo, null, null, null,
                        precoMinEfetivo, precoMaxEfetivo, apenasDisponiveis, null, lim);
            }
            if (encontrados.isEmpty() && tinhaTermo && (precoMinEfetivo != null || precoMaxEfetivo != null)) {
                encontrados = filtrarEOrdenarDTOs(
                        dtos, termo, null, null, null,
                        null, null, apenasDisponiveis, null, lim);
            }
            // Se filtrou por categoria que na verdade era nome/tag do item (ex: categoria="formatação")
            if (encontrados.isEmpty() && !tinhaTermo && categoria != null && !categoria.isBlank()) {
                encontrados = filtrarEOrdenarDTOs(
                        dtos, categoria, null, tipo, null,
                        precoMinEfetivo, precoMaxEfetivo, apenasDisponiveis, apenasPromocao, lim);
                if (encontrados.isEmpty() && tipo != null) {
                    encontrados = filtrarEOrdenarDTOs(
                            dtos, categoria, null, null, null,
                            null, null, apenasDisponiveis, null, lim);
                }
            }
        }

        return encontrados;
    }

    private String sanitizarCategoriaFiltro(String categoria, List<CatalogoItemResponseDTO> dtos) {
        if (categoria == null || categoria.isBlank()) {
            return null;
        }
        String catNorm = normalizar(categoria);
        if (CATEGORIAS_GENERICAS.contains(catNorm)) {
            boolean existeCategoriaReal = dtos.stream()
                    .map(CatalogoItemResponseDTO::getCategoria)
                    .filter(Objects::nonNull)
                    .map(CatalogoService::normalizar)
                    .anyMatch(c -> c.contains(catNorm));
            if (!existeCategoriaReal) {
                return null;
            }
        }
        return categoria;
    }

    @Transactional(readOnly = true)
    public Optional<CatalogoItemResponseDTO> buscarDetalheParaChat(UUID empresaId, UUID assistenteId, String identificador) {
        if (empresaId == null || assistenteId == null || identificador == null || identificador.isBlank()) {
            return Optional.empty();
        }
        String idLimpo = identificador.trim();

        // 1. Tenta por UUID
        try {
            UUID uuid = UUID.fromString(idLimpo);
            Optional<CatalogoItem> porId = itemRepository.findByIdAndEmpresaIdAndAssistenteId(uuid, empresaId, assistenteId);
            if (porId.isPresent() && porId.get().getDisponibilidade() != DisponibilidadeCatalogo.INATIVO) {
                return Optional.of(montarDTO(porId.get()));
            }
        } catch (IllegalArgumentException ignored) {
        }

        // 2. Tenta por SKU exato no item
        Optional<CatalogoItem> porSku = itemRepository.findByEmpresaIdAndAssistenteIdAndSkuIgnoreCase(empresaId, assistenteId, idLimpo);
        if (porSku.isPresent() && porSku.get().getDisponibilidade() != DisponibilidadeCatalogo.INATIVO) {
            return Optional.of(montarDTO(porSku.get()));
        }

        // 3. Busca nos itens visíveis por SKU de variação ou nome normalizado / relevância
        List<CatalogoItemResponseDTO> candidatos = buscarItensParaChat(
                empresaId, assistenteId, idLimpo, null, null, null, null, false, false, 5);
        if (!candidatos.isEmpty()) {
            return Optional.of(candidatos.get(0));
        }

        // 4. Fallback seguro: quando o catálogo possui apenas 1 item visível e o modelo passou um identificador genérico
        //    (ex: "item", "esse item", "serviço", "foto"), evita falso "não encontrado"
        List<CatalogoItemResponseDTO> todosVisiveis = buscarItensParaChat(
                empresaId, assistenteId, null, null, null, null, null, false, false, 5);
        if (todosVisiveis.size() == 1) {
            return Optional.of(todosVisiveis.get(0));
        }

        return Optional.empty();
    }

    @Transactional(readOnly = true)
    public List<CatalogoItemResponseDTO> compararItensParaChat(UUID empresaId, UUID assistenteId, List<String> identificadores) {
        if (empresaId == null || assistenteId == null || identificadores == null || identificadores.isEmpty()) {
            return Collections.emptyList();
        }
        Map<UUID, CatalogoItemResponseDTO> encontrados = new LinkedHashMap<>();
        for (String ident : identificadores) {
            if (ident == null || ident.isBlank()) continue;
            buscarDetalheParaChat(empresaId, assistenteId, ident)
                    .ifPresent(dto -> encontrados.putIfAbsent(dto.getId(), dto));
            if (encontrados.size() >= 5) {
                break;
            }
        }
        return new ArrayList<>(encontrados.values());
    }

    @Transactional(readOnly = true)
    public List<CatalogoCategoriaResumoDTO> listarCategoriasAtivas(UUID empresaId, UUID assistenteId) {
        if (empresaId == null || assistenteId == null) {
            return Collections.emptyList();
        }
        List<CatalogoItem> itens = itemRepository
                .findByEmpresaIdAndAssistenteIdOrderByDestaqueDescNomeAsc(empresaId, assistenteId)
                .stream()
                .filter(i -> i.getDisponibilidade() != DisponibilidadeCatalogo.INATIVO)
                .collect(Collectors.toList());

        List<CatalogoItemResponseDTO> dtos = enriquecerLista(itens);
        Map<String, List<CatalogoItemResponseDTO>> porCategoria = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (CatalogoItemResponseDTO dto : dtos) {
            String cat = (dto.getCategoria() != null && !dto.getCategoria().isBlank())
                    ? dto.getCategoria().trim()
                    : "Geral";
            porCategoria.computeIfAbsent(cat, k -> new ArrayList<>()).add(dto);
        }

        List<CatalogoCategoriaResumoDTO> resumos = new ArrayList<>();
        for (Map.Entry<String, List<CatalogoItemResponseDTO>> entry : porCategoria.entrySet()) {
            List<CatalogoItemResponseDTO> lista = entry.getValue();
            long disp = lista.stream().filter(CatalogoItemResponseDTO::isDisponivelParaVenda).count();
            BigDecimal menor = lista.stream()
                    .map(CatalogoItemResponseDTO::getPrecoVigente)
                    .filter(Objects::nonNull)
                    .min(BigDecimal::compareTo)
                    .orElse(BigDecimal.ZERO);
            BigDecimal maior = lista.stream()
                    .map(CatalogoItemResponseDTO::getPrecoVigente)
                    .filter(Objects::nonNull)
                    .max(BigDecimal::compareTo)
                    .orElse(BigDecimal.ZERO);
            resumos.add(new CatalogoCategoriaResumoDTO(entry.getKey(), lista.size(), disp, menor, maior));
        }
        return resumos;
    }

    // =========================================================================
    // Busca / Ranking e Conversão DTO
    // =========================================================================

    private List<CatalogoItemResponseDTO> filtrarEOrdenarDTOs(
            List<CatalogoItemResponseDTO> dtos,
            String termo,
            String categoria,
            TipoItemCatalogo tipo,
            DisponibilidadeCatalogo disponibilidade,
            BigDecimal precoMin,
            BigDecimal precoMax,
            Boolean apenasDisponiveis,
            Boolean apenasPromocao,
            int limite) {
        String catNorm = (categoria != null && !categoria.isBlank()) ? normalizar(categoria) : null;
        String termoNorm = (termo != null && !termo.isBlank()) ? normalizar(termo) : null;
        List<String> todosTokens = termoNorm != null
                ? Arrays.stream(termoNorm.split("[^a-z0-9]+"))
                    .filter(t -> t.length() >= 2)
                    .collect(Collectors.toList())
                : Collections.emptyList();
        List<String> tokensSignificativos = todosTokens.stream()
                .filter(t -> !STOPWORDS_BUSCA.contains(t))
                .collect(Collectors.toList());
        List<String> tokens = tokensSignificativos.isEmpty() ? todosTokens : tokensSignificativos;

        record ScoredItem(CatalogoItemResponseDTO dto, int score) {}
        List<ScoredItem> matched = new ArrayList<>();

        for (CatalogoItemResponseDTO dto : dtos) {
            if (tipo != null && dto.getTipo() != tipo) {
                continue;
            }
            if (disponibilidade != null && dto.getDisponibilidade() != disponibilidade) {
                continue;
            }
            if (Boolean.TRUE.equals(apenasDisponiveis) && !dto.isDisponivelParaVenda()) {
                continue;
            }
            if (Boolean.TRUE.equals(apenasPromocao) && !dto.isEmPromocao()) {
                continue;
            }
            if (catNorm != null) {
                String itemCat = dto.getCategoria() != null ? normalizar(dto.getCategoria()) : "";
                if (!itemCat.contains(catNorm)) {
                    continue;
                }
            }
            BigDecimal precoRef = dto.getPrecoVigente() != null ? dto.getPrecoVigente() : BigDecimal.ZERO;
            if (precoMin != null && precoRef.compareTo(precoMin) < 0) {
                continue;
            }
            if (precoMax != null && precoRef.compareTo(precoMax) > 0) {
                continue;
            }

            if (termoNorm != null) {
                int score = calcularRelevancia(dto, termoNorm, tokens);
                if (score <= 0) {
                    continue;
                }
                matched.add(new ScoredItem(dto, score));
            } else {
                int baseScore = (dto.isDestaque() ? 20 : 0) + (dto.isDisponivelParaVenda() ? 10 : 0);
                matched.add(new ScoredItem(dto, baseScore));
            }
        }

        matched.sort((a, b) -> {
            int cmp = Integer.compare(b.score(), a.score());
            if (cmp != 0) return cmp;
            String nA = a.dto().getNome() != null ? a.dto().getNome() : "";
            String nB = b.dto().getNome() != null ? b.dto().getNome() : "";
            return nA.compareToIgnoreCase(nB);
        });

        return matched.stream()
                .limit(limite)
                .map(ScoredItem::dto)
                .collect(Collectors.toList());
    }

    private int calcularRelevancia(CatalogoItemResponseDTO dto, String termoNorm, List<String> tokens) {
        int score = 0;
        String skuNorm = dto.getSku() != null ? normalizar(dto.getSku()) : "";
        String nomeNorm = dto.getNome() != null ? normalizar(dto.getNome()) : "";
        String catNorm = dto.getCategoria() != null ? normalizar(dto.getCategoria()) : "";
        String tagsNorm = dto.getTags() != null ? normalizar(dto.getTags()) : "";
        String descNorm = dto.getDescricao() != null ? normalizar(dto.getDescricao()) : "";
        String regrasNorm = dto.getRegrasObservacoes() != null ? normalizar(dto.getRegrasObservacoes()) : "";
        String fornNorm = dto.getFornecedor() != null ? normalizar(dto.getFornecedor()) : "";

        if (!skuNorm.isEmpty() && skuNorm.equals(termoNorm)) {
            score += 120;
        }
        if (nomeNorm.equals(termoNorm)) {
            score += 100;
        } else if (nomeNorm.contains(termoNorm)) {
            score += 60;
        }
        if (catNorm.contains(termoNorm)) {
            score += 35;
        }
        if (tagsNorm.contains(termoNorm)) {
            score += 35;
        }
        if (descNorm.contains(termoNorm)) {
            score += 20;
        }

        StringBuilder variacoesTxt = new StringBuilder();
        for (CatalogoVariacaoResponseDTO v : dto.getVariacoes()) {
            if (!v.isAtivo()) continue;
            if (v.getSku() != null) {
                String vSku = normalizar(v.getSku());
                if (vSku.equals(termoNorm)) {
                    score += 110;
                }
                variacoesTxt.append(' ').append(vSku);
            }
            if (v.getNome() != null) {
                variacoesTxt.append(' ').append(normalizar(v.getNome()));
            }
            if (v.getAtributosJson() != null) {
                variacoesTxt.append(' ').append(normalizar(v.getAtributosJson()));
            }
        }
        String varNorm = variacoesTxt.toString();

        int tokensCasados = 0;
        for (String tok : tokens) {
            boolean casouToken = false;
            if (tokenCombinaComCampo(tok, nomeNorm)) {
                score += nomeNorm.contains(tok) ? 20 : 16;
                casouToken = true;
            }
            if (tokenCombinaComCampo(tok, catNorm)) {
                score += catNorm.contains(tok) ? 15 : 12;
                casouToken = true;
            }
            if (tokenCombinaComCampo(tok, tagsNorm)) {
                score += tagsNorm.contains(tok) ? 15 : 12;
                casouToken = true;
            }
            if (tokenCombinaComCampo(tok, varNorm)) {
                score += varNorm.contains(tok) ? 12 : 9;
                casouToken = true;
            }
            if (tokenCombinaComCampo(tok, descNorm)) {
                score += descNorm.contains(tok) ? 8 : 6;
                casouToken = true;
            }
            if (tokenCombinaComCampo(tok, regrasNorm) || tokenCombinaComCampo(tok, fornNorm) || skuNorm.contains(tok)) {
                score += 6;
                casouToken = true;
            }
            if (casouToken) {
                tokensCasados++;
            }
        }

        if (tokens.size() > 1 && tokensCasados == tokens.size()) {
            score += 25;
        }

        if (score > 0) {
            if (dto.isDisponivelParaVenda()) score += 10;
            if (dto.isDestaque()) score += 5;
        }
        return score;
    }

    /**
     * Verifica correspondência de token por substring direta, radical/prefixo (ex: "formatar" <-> "formatacao")
     * ou erro de digitação leve (ex: "computador" <-> "computdor").
     */
    public static boolean tokenCombinaComCampo(String token, String campoNormalizado) {
        if (token == null || token.isBlank() || campoNormalizado == null || campoNormalizado.isBlank()) {
            return false;
        }
        if (campoNormalizado.contains(token)) {
            return true;
        }
        if (token.length() < 5) {
            return false;
        }
        for (String palavra : campoNormalizado.split("[^a-z0-9]+")) {
            if (palavra.length() < 5) {
                continue;
            }
            // Radical/prefixo comum >= 5 letras (ex: "format" em "formatar" e "formatacao")
            int prefixoComum = tamanhoPrefixoComum(token, palavra);
            if (prefixoComum >= 5) {
                return true;
            }
            // Tolerância a erro de digitação de 1 caractere para palavras >= 6 letras (ex: "computdor" vs "computador")
            if (token.length() >= 6 && palavra.length() >= 6
                    && Math.abs(token.length() - palavra.length()) <= 1
                    && token.charAt(0) == palavra.charAt(0)
                    && distanciaLevenshteinAte(token, palavra, 1) <= 1) {
                return true;
            }
        }
        return false;
    }

    private static int tamanhoPrefixoComum(String a, String b) {
        int max = Math.min(a.length(), b.length());
        int i = 0;
        while (i < max && a.charAt(i) == b.charAt(i)) {
            i++;
        }
        return i;
    }

    private static int distanciaLevenshteinAte(String a, String b, int limite) {
        int lenA = a.length();
        int lenB = b.length();
        if (Math.abs(lenA - lenB) > limite) {
            return limite + 1;
        }
        int[] prev = new int[lenB + 1];
        int[] curr = new int[lenB + 1];
        for (int j = 0; j <= lenB; j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= lenA; i++) {
            curr[0] = i;
            int minRow = curr[0];
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= lenB; j++) {
                int cost = (ca == b.charAt(j - 1)) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
                if (curr[j] < minRow) {
                    minRow = curr[j];
                }
            }
            if (minRow > limite) {
                return limite + 1;
            }
            int[] tmp = prev;
            prev = curr;
            curr = tmp;
        }
        return prev[lenB];
    }

    private List<CatalogoItemResponseDTO> enriquecerLista(List<CatalogoItem> itens) {
        if (itens == null || itens.isEmpty()) {
            return Collections.emptyList();
        }
        List<UUID> ids = itens.stream().map(CatalogoItem::getId).collect(Collectors.toList());
        Map<UUID, List<CatalogoItemVariacao>> variacoesPorItem = variacaoRepository.findByItemIdInOrderByNomeAsc(ids)
                .stream()
                .collect(Collectors.groupingBy(v -> v.getItem().getId()));
        Map<UUID, List<CatalogoItemImagem>> imagensPorItem = imagemRepository
                .findByItemIdInOrderByPrincipalDescOrdemAscCreatedAtAsc(ids)
                .stream()
                .collect(Collectors.groupingBy(i -> i.getItem().getId()));

        List<CatalogoItemResponseDTO> dtos = new ArrayList<>(itens.size());
        for (CatalogoItem item : itens) {
            List<CatalogoItemVariacao> vars = variacoesPorItem.getOrDefault(item.getId(), Collections.emptyList());
            List<CatalogoItemImagem> imgs = imagensPorItem.getOrDefault(item.getId(), Collections.emptyList());
            dtos.add(toItemDTO(item, vars, imgs));
        }
        return dtos;
    }

    private CatalogoItemResponseDTO montarDTO(CatalogoItem item) {
        List<CatalogoItemVariacao> vars = variacaoRepository.findByItemIdOrderByNomeAsc(item.getId());
        List<CatalogoItemImagem> imgs = imagemRepository.findByItemIdOrderByPrincipalDescOrdemAscCreatedAtAsc(item.getId());
        return toItemDTO(item, vars, imgs);
    }

    private CatalogoItemResponseDTO toItemDTO(
            CatalogoItem item,
            List<CatalogoItemVariacao> variacoes,
            List<CatalogoItemImagem> imagens) {
        CatalogoItemResponseDTO dto = new CatalogoItemResponseDTO();
        dto.setId(item.getId());
        dto.setAssistenteId(item.getAssistente() != null ? item.getAssistente().getId() : null);
        dto.setTipo(item.getTipo());
        dto.setNome(item.getNome());
        dto.setDescricao(item.getDescricao());
        dto.setCategoria(item.getCategoria());
        dto.setPreco(item.getPreco());
        dto.setPrecoPromocional(item.getPrecoPromocional());
        dto.setPromocaoInicio(item.getPromocaoInicio());
        dto.setPromocaoFim(item.getPromocaoFim());
        dto.setPrecoVigente(item.getPrecoVigente());
        dto.setEmPromocao(item.isEmPromocao());
        dto.setDisponibilidade(item.getDisponibilidade());
        dto.setDisponivelParaVenda(item.isDisponivelParaVenda(variacoes));
        dto.setDuracaoMinutos(item.getDuracaoMinutos());
        dto.setRegrasObservacoes(item.getRegrasObservacoes());
        dto.setTags(item.getTags());
        dto.setDestaque(item.getDestaque());
        dto.setSku(item.getSku());
        dto.setControlarEstoque(item.isControlarEstoqueAtivo());
        dto.setEstoqueAtual(item.getEstoqueAtual());
        dto.setEstoqueTotal(item.calcularEstoqueTotal(variacoes));
        dto.setFornecedor(item.getFornecedor());
        dto.setCreatedAt(item.getCreatedAt());
        dto.setUpdatedAt(item.getUpdatedAt());

        List<CatalogoVariacaoResponseDTO> varDtos = variacoes.stream()
                .map(v -> toVariacaoDTO(v, item))
                .collect(Collectors.toList());
        dto.setVariacoes(varDtos);

        List<CatalogoImagemResponseDTO> imgDtos = imagens.stream()
                .map(this::toImagemDTO)
                .collect(Collectors.toList());
        dto.setImagens(imgDtos);

        if (!imgDtos.isEmpty()) {
            dto.setImagemPrincipalUrl(imgDtos.get(0).getUrl());
        }

        return dto;
    }

    private CatalogoVariacaoResponseDTO toVariacaoDTO(CatalogoItemVariacao v, CatalogoItem itemPai) {
        CatalogoVariacaoResponseDTO dto = new CatalogoVariacaoResponseDTO();
        dto.setId(v.getId());
        dto.setNome(v.getNome());
        dto.setAtributosJson(v.getAtributosJson());
        dto.setSku(v.getSku());
        dto.setPrecoOverride(v.getPrecoOverride());
        dto.setPrecoPromocionalOverride(v.getPrecoPromocionalOverride());
        dto.setPrecoVigente(v.resolverPrecoVigente(itemPai));
        dto.setEstoqueAtual(v.getEstoqueAtual());
        dto.setAtivo(v.getAtivo());
        dto.setCreatedAt(v.getCreatedAt());
        dto.setUpdatedAt(v.getUpdatedAt());
        return dto;
    }

    private CatalogoImagemResponseDTO toImagemDTO(CatalogoItemImagem img) {
        CatalogoImagemResponseDTO dto = new CatalogoImagemResponseDTO();
        dto.setId(img.getId());
        dto.setNomeOriginal(img.getNomeOriginal());
        dto.setContentType(img.getContentType());
        dto.setExterna(img.getUrlExterna() != null && !img.getUrlExterna().isBlank());
        dto.setUrl(montarUrlPublicaImagem(img));
        dto.setOrdem(img.getOrdem());
        dto.setPrincipal(img.getPrincipal());
        dto.setCreatedAt(img.getCreatedAt());
        return dto;
    }

    public String montarUrlPublicaImagem(CatalogoItemImagem img) {
        if (img == null) {
            return null;
        }
        if (img.getUrlExterna() != null && !img.getUrlExterna().isBlank()) {
            return img.getUrlExterna().trim();
        }
        String relativo = "/api/publico/catalogo/imagens/" + img.getId();
        if (ehUrlPublicaParaNavegador(publicApiUrl)) {
            String base = publicApiUrl.trim().replaceAll("/+$", "");
            return base + relativo;
        }
        return relativo;
    }

    static boolean ehUrlPublicaParaNavegador(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        try {
            URI uri = URI.create(url.trim());
            String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
            String host = uri.getHost() != null ? uri.getHost().toLowerCase(Locale.ROOT) : "";
            if (!("http".equals(scheme) || "https".equals(scheme)) || host.isBlank()) {
                return false;
            }
            if (host.equals("host.docker.internal")
                    || host.endsWith(".docker.internal")
                    || host.equals("gateway.docker.internal")) {
                return false;
            }
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    // =========================================================================
    // Validações e Helpers
    // =========================================================================

    private void validarRegrasItem(CatalogoItemRequestDTO req, UUID empresaId, UUID assistenteId, UUID itemIdAtual) {
        if (req == null) {
            throw new BusinessException("Os dados do item de catálogo são obrigatórios.");
        }
        if (req.getNome() == null || req.getNome().isBlank()) {
            throw new BusinessException("O nome do produto ou serviço é obrigatório.");
        }
        if (req.getPreco() == null || req.getPreco().compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("O preço deve ser igual ou maior que zero.");
        }
        if (req.getPrecoPromocional() != null) {
            if (req.getPrecoPromocional().compareTo(BigDecimal.ZERO) < 0) {
                throw new BusinessException("O preço promocional não pode ser negativo.");
            }
            if (req.getPrecoPromocional().compareTo(req.getPreco()) >= 0) {
                throw new BusinessException("O preço promocional deve ser menor que o preço normal.");
            }
        }
        if (req.getPromocaoInicio() != null && req.getPromocaoFim() != null
                && req.getPromocaoFim().isBefore(req.getPromocaoInicio())) {
            throw new BusinessException("A data de término da promoção deve ser posterior à data de início.");
        }
        if (req.getDuracaoMinutos() != null && (req.getDuracaoMinutos() < 1 || req.getDuracaoMinutos() > 1440)) {
            throw new BusinessException("A duração deve estar entre 1 e 1440 minutos.");
        }
        if (req.getEstoqueAtual() != null && req.getEstoqueAtual() < 0) {
            throw new BusinessException("O estoque não pode ser negativo.");
        }
        if (req.getSku() != null && !req.getSku().isBlank()) {
            String skuLimpo = req.getSku().trim();
            Optional<CatalogoItem> existente = itemRepository
                    .findByEmpresaIdAndAssistenteIdAndSkuIgnoreCase(empresaId, assistenteId, skuLimpo);
            if (existente.isPresent() && !existente.get().getId().equals(itemIdAtual)) {
                throw new ConflictException("Já existe um item no catálogo com o código/SKU '" + skuLimpo + "'.");
            }
        }
        if (req.getVariacoes() != null) {
            for (CatalogoVariacaoRequestDTO v : req.getVariacoes()) {
                validarVariacao(v);
            }
        }
    }

    private void validarVariacao(CatalogoVariacaoRequestDTO v) {
        if (v == null || v.getNome() == null || v.getNome().isBlank()) {
            throw new BusinessException("O nome da variação é obrigatório.");
        }
        if (v.getPrecoOverride() != null && v.getPrecoOverride().compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("O preço da variação não pode ser negativo.");
        }
        if (v.getPrecoPromocionalOverride() != null && v.getPrecoPromocionalOverride().compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("O preço promocional da variação não pode ser negativo.");
        }
        if (v.getEstoqueAtual() != null && v.getEstoqueAtual() < 0) {
            throw new BusinessException("O estoque da variação não pode ser negativo.");
        }
    }

    private void aplicarDadosItem(CatalogoItem item, CatalogoItemRequestDTO req) {
        TipoItemCatalogo tipo = req.getTipo() != null ? req.getTipo() : TipoItemCatalogo.PRODUTO;
        item.setTipo(tipo);
        item.setNome(req.getNome().trim());
        item.setDescricao(trimToNull(req.getDescricao()));
        item.setCategoria(trimToNull(req.getCategoria()));
        item.setPreco(req.getPreco());
        item.setPrecoPromocional(req.getPrecoPromocional());
        item.setPromocaoInicio(req.getPromocaoInicio());
        item.setPromocaoFim(req.getPromocaoFim());
        item.setDisponibilidade(req.getDisponibilidade() != null ? req.getDisponibilidade() : DisponibilidadeCatalogo.ATIVO);
        item.setDuracaoMinutos(req.getDuracaoMinutos());
        item.setRegrasObservacoes(trimToNull(req.getRegrasObservacoes()));
        item.setTags(trimToNull(req.getTags()));
        item.setDestaque(Boolean.TRUE.equals(req.getDestaque()));
        item.setSku(trimToNull(req.getSku()));
        item.setFornecedor(trimToNull(req.getFornecedor()));

        boolean controlarEstoque = Boolean.TRUE.equals(req.getControlarEstoque())
                || (tipo == TipoItemCatalogo.PRODUTO && req.getEstoqueAtual() != null && req.getControlarEstoque() == null);
        item.setControlarEstoque(controlarEstoque);
        item.setEstoqueAtual(req.getEstoqueAtual());
    }

    private CatalogoItemVariacao criarEntidadeVariacao(CatalogoItem item, UUID empresaId, CatalogoVariacaoRequestDTO req) {
        CatalogoItemVariacao variacao = new CatalogoItemVariacao();
        variacao.setEmpresaId(empresaId);
        variacao.setItem(item);
        aplicarDadosVariacao(variacao, req);
        variacao.setCreatedAt(LocalDateTime.now());
        variacao.setUpdatedAt(LocalDateTime.now());
        return variacao;
    }

    private void aplicarDadosVariacao(CatalogoItemVariacao variacao, CatalogoVariacaoRequestDTO req) {
        variacao.setNome(req.getNome().trim());
        variacao.setAtributosJson(trimToNull(req.getAtributosJson()));
        variacao.setSku(trimToNull(req.getSku()));
        variacao.setPrecoOverride(req.getPrecoOverride());
        variacao.setPrecoPromocionalOverride(req.getPrecoPromocionalOverride());
        variacao.setEstoqueAtual(req.getEstoqueAtual());
        variacao.setAtivo(req.getAtivo() == null || Boolean.TRUE.equals(req.getAtivo()));
    }

    private int calcularNovoEstoque(Integer atual, Integer valorAbsoluto, Integer delta) {
        if (valorAbsoluto != null) {
            if (valorAbsoluto < 0) {
                throw new BusinessException("O estoque não pode ser negativo.");
            }
            return valorAbsoluto;
        }
        if (delta != null) {
            int base = atual != null ? atual : 0;
            int resultado = base + delta;
            if (resultado < 0) {
                throw new BusinessException("Estoque insuficiente para essa movimentação (atual: " + base + ").");
            }
            return resultado;
        }
        throw new BusinessException("Informe 'estoqueAtual' ou 'delta' para ajustar o estoque.");
    }

    private String validarArquivoImagem(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Selecione uma imagem válida para envio.");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw new BusinessException("A imagem excede o tamanho máximo permitido de 5MB.");
        }

        String contentType = file.getContentType() != null ? file.getContentType().trim().toLowerCase(Locale.ROOT) : "";
        if (!ALLOWED_IMAGE_TYPES.contains(contentType)) {
            throw new BusinessException("Formato de imagem não suportado. Utilize JPG, PNG, WEBP ou GIF.");
        }

        byte[] header = new byte[12];
        int lidos;
        try (InputStream is = file.getInputStream()) {
            lidos = is.read(header);
        } catch (IOException e) {
            throw new BusinessException("Falha ao ler arquivo de imagem enviado.");
        }

        if (!temAssinaturaImagemValida(header, lidos)) {
            throw new BusinessException("O arquivo enviado não corresponde a uma imagem válida (JPG, PNG, WEBP ou GIF).");
        }
        return "image/jpg".equals(contentType) ? "image/jpeg" : contentType;
    }

    private boolean temAssinaturaImagemValida(byte[] b, int len) {
        if (len < 4) return false;
        // JPEG: FF D8 FF
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return true;
        // PNG: 89 50 4E 47
        if ((b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47) return true;
        // GIF: GIF8
        if (b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8') return true;
        // WEBP: RIFF....WEBP
        if (len >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return true;
        return false;
    }

    private String resolverExtensaoImagem(String contentType, String originalFilename) {
        if ("image/png".equals(contentType)) return "png";
        if ("image/webp".equals(contentType)) return "webp";
        if ("image/gif".equals(contentType)) return "gif";
        if (originalFilename != null && originalFilename.toLowerCase(Locale.ROOT).endsWith(".jpeg")) return "jpeg";
        return "jpg";
    }

    private String validarUrlExterna(String url) {
        if (url == null || url.isBlank()) {
            throw new BusinessException("A URL da imagem é obrigatória.");
        }
        String limpa = url.trim();
        try {
            URI uri = URI.create(limpa);
            String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
            if (!"http".equals(scheme) && !"https".equals(scheme)) {
                throw new BusinessException("A URL da imagem deve começar com http:// ou https://.");
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new BusinessException("A URL da imagem informada é inválida.");
            }
            return limpa;
        } catch (IllegalArgumentException e) {
            throw new BusinessException("A URL da imagem informada é inválida.");
        }
    }

    private String extrairNomeDeUrl(String url) {
        try {
            String path = URI.create(url).getPath();
            if (path != null && !path.isBlank()) {
                int idx = path.lastIndexOf('/');
                String ultimo = idx >= 0 ? path.substring(idx + 1) : path;
                if (!ultimo.isBlank()) {
                    return ultimo.length() > 255 ? ultimo.substring(0, 255) : ultimo;
                }
            }
        } catch (Exception ignored) {
        }
        return "imagem";
    }

    private void desmarcarOutrasPrincipais(List<CatalogoItemImagem> existentes) {
        for (CatalogoItemImagem existente : existentes) {
            if (existente.getPrincipal()) {
                existente.setPrincipal(false);
                imagemRepository.save(existente);
            }
        }
    }

    private Assistente buscarAssistenteSeguro(UUID assistenteId, UUID empresaId) {
        Assistente assistente = assistenteRepository.findByIdAndEmpresaId(assistenteId, empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Assistente não encontrado ou não pertence à empresa."));
        if (permissaoAcessoService != null) {
            permissaoAcessoService.exigirAcessoAssistente(assistente.getId());
        }
        return assistente;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PermissaoAcessoService permissaoAcessoService;

    private CatalogoItem buscarItemSeguro(UUID assistenteId, UUID itemId, UUID empresaId) {
        return itemRepository.findByIdAndEmpresaIdAndAssistenteId(itemId, empresaId, assistenteId)
                .orElseThrow(() -> new ResourceNotFoundException("Item de catálogo não encontrado ou não pertence a este assistente."));
    }

    private UUID obterEmpresaIdContexto() {
        UUID tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            throw new BusinessException("Contexto de empresa não identificado para esta operação.");
        }
        return tenantId;
    }

    private String trimToNull(String value) {
        if (value == null) return null;
        String t = value.trim();
        return t.isEmpty() ? null : t;
    }

    static String normalizar(String texto) {
        if (texto == null) return "";
        return Normalizer.normalize(texto.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .trim();
    }
}
