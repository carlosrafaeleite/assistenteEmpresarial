package com.assistente.empresarial.service;

import com.assistente.empresarial.enuns.StatusConversa;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.model.Assistente;
import com.assistente.empresarial.model.Conversa;
import com.assistente.empresarial.model.Empresa;
import com.assistente.empresarial.model.Mensagem;
import com.assistente.empresarial.repository.AssistenteRepository;
import com.assistente.empresarial.repository.ConversaRepository;
import com.assistente.empresarial.repository.EmpresaRepository;
import com.assistente.empresarial.repository.MensagemRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Serviço de integração com Chatwoot (Multiatendimento via WhatsApp Cloud API).
 *
 * Fluxo completo:
 * 1. Cliente pede atendimento humano no widget e é direcionado ao WhatsApp oficial (wa.me) com o #Protocolo.
 * 2. WhatsApp Cloud API entrega a mensagem na Inbox do Chatwoot, que distribui automaticamente aos atendentes.
 * 3. O Chatwoot dispara Webhook (message_created) para o nosso backend.
 * 4. Este serviço localiza a conversa pelo #Protocolo e publica TODO o histórico da conversa do widget
 *    + resumo da IA como Nota Privada (private=true) dentro do chamado no Chatwoot, aplica etiquetas e equipe.
 * 5. Quando o atendente resolve o chamado no Chatwoot (conversation_status_changed), a conversa é marcada FINALIZADA.
 */
@Service
public class ChatwootIntegrationService {

    private static final Logger log = LoggerFactory.getLogger(ChatwootIntegrationService.class);
    private static final Pattern NUMERIC_ID_PATTERN = Pattern.compile("^\\d{1,15}$");
    private static final Pattern PROTOCOLO_PATTERN = Pattern.compile("(?i)(?:protocolo\\s*#?|#)\\s*([0-9a-f]{8})\\b");
    private static final DateTimeFormatter HORA_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final int MAX_NOTA_PRIVADA_CHARS = 3500;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public record ChatwootApiResult(boolean sucesso, int statusCode, String body, String detalhe) {}

    public record ChatwootInboxCandidate(String id, String nome, String canal) {}

    public record ChatwootTeamCandidate(String id, String nome) {}

    public record ChatwootConnectionTestResult(
            boolean sucesso,
            int statusCode,
            String detalhe,
            List<ChatwootInboxCandidate> inboxes,
            List<ChatwootTeamCandidate> teams
    ) {}

    public record ChatwootWebhookResult(
            boolean processado,
            String acao,
            String detalhe,
            UUID conversaId,
            Long chatwootConversationId,
            int notasEnviadas
    ) {}

    public interface ChatwootTransport {
        ChatwootApiResult get(String fullUrl, String apiToken);
        ChatwootApiResult postJson(String fullUrl, String apiToken, String jsonBody);
    }

    private final ChatwootTransport transport;
    private final EmpresaRepository empresaRepository;
    private final AssistenteRepository assistenteRepository;
    private final ConversaRepository conversaRepository;
    private final MensagemRepository mensagemRepository;
    private final TelegramNotificationService telegramNotificationService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${app.public-api.url:}")
    private String publicApiUrl = "";

    @Autowired
    public ChatwootIntegrationService(@Autowired(required = false) EmpresaRepository empresaRepository,
                                      @Autowired(required = false) AssistenteRepository assistenteRepository,
                                      @Autowired(required = false) ConversaRepository conversaRepository,
                                      @Autowired(required = false) MensagemRepository mensagemRepository,
                                      @Autowired(required = false) TelegramNotificationService telegramNotificationService) {
        this(createDefaultTransport(), empresaRepository, assistenteRepository, conversaRepository, mensagemRepository, telegramNotificationService);
    }

    public ChatwootIntegrationService() {
        this(createDefaultTransport(), null, null, null, null, null);
    }

    public ChatwootIntegrationService(ChatwootTransport transport,
                                      EmpresaRepository empresaRepository,
                                      ConversaRepository conversaRepository,
                                      MensagemRepository mensagemRepository,
                                      TelegramNotificationService telegramNotificationService) {
        this(transport, empresaRepository, null, conversaRepository, mensagemRepository, telegramNotificationService);
    }

    public ChatwootIntegrationService(ChatwootTransport transport,
                                      EmpresaRepository empresaRepository,
                                      AssistenteRepository assistenteRepository,
                                      ConversaRepository conversaRepository,
                                      MensagemRepository mensagemRepository,
                                      TelegramNotificationService telegramNotificationService) {
        this.transport = transport != null ? transport : createDefaultTransport();
        this.empresaRepository = empresaRepository;
        this.assistenteRepository = assistenteRepository;
        this.conversaRepository = conversaRepository;
        this.mensagemRepository = mensagemRepository;
        this.telegramNotificationService = telegramNotificationService;
    }

    public String validarENormalizarUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            throw new BusinessException("A URL da instância do Chatwoot é obrigatória (ex: https://app.chatwoot.com).");
        }
        String url = rawUrl.trim();
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://" + url;
        }
        try {
            URI uri = URI.create(url);
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new BusinessException("URL do Chatwoot inválida. Informe um endereço válido (ex: https://app.chatwoot.com).");
            }
            String normalized = uri.getScheme().toLowerCase(Locale.ROOT) + "://" + uri.getHost();
            if (uri.getPort() > 0) {
                normalized += ":" + uri.getPort();
            }
            String path = uri.getPath();
            if (path != null && !path.isBlank() && !path.equals("/")) {
                // Remove caminhos acidentais colados do painel (/app/accounts/1/...)
                int appIdx = path.indexOf("/app/");
                if (appIdx >= 0) {
                    path = path.substring(0, appIdx);
                }
                int apiIdx = path.indexOf("/api/");
                if (apiIdx >= 0) {
                    path = path.substring(0, apiIdx);
                }
                while (path.endsWith("/")) {
                    path = path.substring(0, path.length() - 1);
                }
                if (!path.isBlank()) {
                    normalized += path;
                }
            }
            return normalized;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("URL do Chatwoot inválida. Verifique o formato (ex: https://app.chatwoot.com).");
        }
    }

    public String validarIdNumerico(String rawId, String nomeCampo, boolean obrigatorio) {
        if (rawId == null || rawId.trim().isEmpty()) {
            if (obrigatorio) {
                throw new BusinessException("O campo " + nomeCampo + " do Chatwoot é obrigatório.");
            }
            return null;
        }
        String limpo = rawId.trim();
        if (!NUMERIC_ID_PATTERN.matcher(limpo).matches()) {
            throw new BusinessException("O campo " + nomeCampo + " do Chatwoot deve conter apenas números (ex: 1).");
        }
        return limpo;
    }

    public String validarApiToken(String rawToken) {
        if (rawToken == null || rawToken.trim().isEmpty()) {
            throw new BusinessException("O API Access Token do Chatwoot não pode ser vazio.");
        }
        String limpo = rawToken.trim();
        if (limpo.length() < 8) {
            throw new BusinessException("API Access Token do Chatwoot inválido. Copie o token em Configurações de Perfil no Chatwoot.");
        }
        return limpo;
    }

    public String gerarWebhookSecret() {
        byte[] bytes = new byte[20];
        SECURE_RANDOM.nextBytes(bytes);
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    public String montarWebhookUrl(Empresa empresa) {
        if (empresa == null || empresa.getSlug() == null || empresa.getSlug().isBlank()) {
            return null;
        }
        String path = "/api/webhooks/chatwoot/" + URLEncoder.encode(empresa.getSlug(), StandardCharsets.UTF_8);
        if (empresa.getChatwootWebhookSecret() != null && !empresa.getChatwootWebhookSecret().isBlank()) {
            path += "?token=" + URLEncoder.encode(empresa.getChatwootWebhookSecret(), StandardCharsets.UTF_8);
        }
        return prefixarPublicApiUrl(path);
    }

    public String montarWebhookUrl(Empresa empresa, Assistente assistente) {
        if (empresa == null || empresa.getSlug() == null || empresa.getSlug().isBlank()
                || assistente == null || assistente.getSlug() == null || assistente.getSlug().isBlank()) {
            return null;
        }
        String slugLimpo = assistente.getSlug().trim().replaceAll("^/+", "");
        String path = "/api/webhooks/chatwoot/"
                + URLEncoder.encode(empresa.getSlug(), StandardCharsets.UTF_8)
                + "/assistente/"
                + URLEncoder.encode(slugLimpo, StandardCharsets.UTF_8);
        if (assistente.getChatwootWebhookSecret() != null && !assistente.getChatwootWebhookSecret().isBlank()) {
            path += "?token=" + URLEncoder.encode(assistente.getChatwootWebhookSecret(), StandardCharsets.UTF_8);
        }
        return prefixarPublicApiUrl(path);
    }

    /**
     * Monta a URL pronta do Agent Bot do Chatwoot (IA Direto no WhatsApp) para um assistente específico.
     * Reaproveita o secret individual do assistente ou, se vazio, o secret da conexão da empresa.
     */
    public String montarAgentBotUrl(Empresa empresa, Assistente assistente) {
        if (empresa == null || empresa.getSlug() == null || empresa.getSlug().isBlank()
                || assistente == null || assistente.getSlug() == null || assistente.getSlug().isBlank()) {
            return null;
        }
        String slugLimpo = assistente.getSlug().trim().replaceAll("^/+", "");
        String path = "/api/webhooks/chatwoot/bot/"
                + URLEncoder.encode(empresa.getSlug(), StandardCharsets.UTF_8)
                + "/"
                + URLEncoder.encode(slugLimpo, StandardCharsets.UTF_8);
        String secret = (assistente.getChatwootWebhookSecret() != null && !assistente.getChatwootWebhookSecret().isBlank())
                ? assistente.getChatwootWebhookSecret()
                : empresa.getChatwootWebhookSecret();
        if (secret != null && !secret.isBlank()) {
            path += "?token=" + URLEncoder.encode(secret, StandardCharsets.UTF_8);
        }
        return prefixarPublicApiUrl(path);
    }

    /**
     * Resolve a conexão efetiva do Chatwoot para um Assistente (precedência: individual > empresa).
     * Retorna cópia transiente em memória com credenciais, Inbox ID e Team ID já resolvidos.
     */
    public Optional<Empresa> resolverEmpresaEfetivaChatwoot(Empresa empresa, Assistente assistente) {
        if (empresa == null || assistente == null) {
            return Optional.empty();
        }
        boolean usarIndividual = assistente.isChatwootPronto();
        boolean usarEmpresa = !usarIndividual && empresa.isChatwootPronto();
        if (!usarIndividual && !usarEmpresa) {
            return Optional.empty();
        }

        Empresa efetiva = new Empresa();
        efetiva.setId(empresa.getId());
        efetiva.setNome(empresa.getNome() + " • " + assistente.getNome());
        efetiva.setSlug(empresa.getSlug());
        efetiva.setChatwootUrl(usarIndividual ? assistente.getChatwootUrl() : empresa.getChatwootUrl());
        efetiva.setChatwootAccountId(usarIndividual ? assistente.getChatwootAccountId() : empresa.getChatwootAccountId());
        efetiva.setChatwootApiToken(usarIndividual ? assistente.getChatwootApiToken() : empresa.getChatwootApiToken());
        efetiva.setChatwootInboxId(resolverInboxIdEfetiva(empresa, assistente));
        efetiva.setChatwootTeamId(resolverTeamIdEfetivo(empresa, assistente));
        String secret = (assistente.getChatwootWebhookSecret() != null && !assistente.getChatwootWebhookSecret().isBlank())
                ? assistente.getChatwootWebhookSecret()
                : empresa.getChatwootWebhookSecret();
        efetiva.setChatwootWebhookSecret(secret);
        efetiva.setChatwootAtivo(true);
        efetiva.setTelegramBotToken(assistente.isTelegramProntoParaNotificar() ? assistente.getTelegramBotToken() : empresa.getTelegramBotToken());
        efetiva.setTelegramChatId(assistente.isTelegramProntoParaNotificar() ? assistente.getTelegramChatId() : empresa.getTelegramChatId());
        efetiva.setTelegramAtivo(assistente.isTelegramProntoParaNotificar() || empresa.isTelegramProntoParaNotificar());
        return Optional.of(efetiva);
    }

    public String resolverInboxIdEfetiva(Empresa empresa, Assistente assistente) {
        if (assistente != null && assistente.getChatwootInboxId() != null && !assistente.getChatwootInboxId().isBlank()) {
            return assistente.getChatwootInboxId().trim();
        }
        if (empresa != null && empresa.getChatwootInboxId() != null && !empresa.getChatwootInboxId().isBlank()) {
            return empresa.getChatwootInboxId().trim();
        }
        return null;
    }

    public String resolverTeamIdEfetivo(Empresa empresa, Assistente assistente) {
        if (assistente != null && assistente.getWhatsappTransbordoTeamId() != null && !assistente.getWhatsappTransbordoTeamId().isBlank()) {
            return assistente.getWhatsappTransbordoTeamId().trim();
        }
        if (assistente != null && assistente.getChatwootTeamId() != null && !assistente.getChatwootTeamId().isBlank()) {
            return assistente.getChatwootTeamId().trim();
        }
        if (empresa != null && empresa.getChatwootTeamId() != null && !empresa.getChatwootTeamId().isBlank()) {
            return empresa.getChatwootTeamId().trim();
        }
        return null;
    }

    /**
     * Chave normalizada que identifica unicamente uma Inbox de Chatwoot (url|accountId|inboxId)
     * para garantir que apenas 1 assistente atenda com IA direta por Inbox.
     */
    public String montarChaveConexaoInbox(Empresa empresa, Assistente assistente) {
        Optional<Empresa> efetivaOpt = resolverEmpresaEfetivaChatwoot(empresa, assistente);
        if (efetivaOpt.isEmpty()) {
            return null;
        }
        Empresa ef = efetivaOpt.get();
        String urlNorm;
        try {
            urlNorm = validarENormalizarUrl(ef.getChatwootUrl()).toLowerCase(Locale.ROOT);
        } catch (Exception e) {
            urlNorm = ef.getChatwootUrl() != null ? ef.getChatwootUrl().trim().toLowerCase(Locale.ROOT) : "";
        }
        String account = ef.getChatwootAccountId() != null ? ef.getChatwootAccountId().trim() : "";
        String inbox = ef.getChatwootInboxId() != null ? ef.getChatwootInboxId().trim() : "*";
        return urlNorm + "|" + account + "|" + inbox;
    }

    private String prefixarPublicApiUrl(String path) {
        if (publicApiUrl != null && !publicApiUrl.isBlank()) {
            String base = publicApiUrl.trim();
            if (base.endsWith("/")) {
                base = base.substring(0, base.length() - 1);
            }
            return base + path;
        }
        return path;
    }

    /**
     * Testa conectividade e credenciais contra a API v1 do Chatwoot e retorna as Inboxes e Teams encontrados.
     */
    public ChatwootConnectionTestResult testarConexao(String rawUrl, String rawAccountId, String rawApiToken) {
        String baseUrl = validarENormalizarUrl(rawUrl);
        String accountId = validarIdNumerico(rawAccountId, "Account ID", true);
        String apiToken = validarApiToken(rawApiToken);

        String inboxesUrl = baseUrl + "/api/v1/accounts/" + accountId + "/inboxes";
        ChatwootApiResult inboxesRes = transport.get(inboxesUrl, apiToken);
        if (!inboxesRes.sucesso()) {
            return new ChatwootConnectionTestResult(
                    false,
                    inboxesRes.statusCode(),
                    traduzirErroChatwoot(inboxesRes.statusCode(), inboxesRes.detalhe()),
                    List.of(),
                    List.of()
            );
        }

        List<ChatwootInboxCandidate> inboxes = parseInboxes(inboxesRes.body());
        List<ChatwootTeamCandidate> teams = List.of();
        try {
            String teamsUrl = baseUrl + "/api/v1/accounts/" + accountId + "/teams";
            ChatwootApiResult teamsRes = transport.get(teamsUrl, apiToken);
            if (teamsRes.sucesso()) {
                teams = parseTeams(teamsRes.body());
            }
        } catch (Exception e) {
            log.debug("Não foi possível listar equipes do Chatwoot durante o teste: {}", e.getMessage());
        }

        return new ChatwootConnectionTestResult(
                true,
                inboxesRes.statusCode(),
                "Conexão validada com sucesso! " + inboxes.size() + " inbox(es) encontrada(s).",
                inboxes,
                teams
        );
    }

    /**
     * Extrai o protocolo curto (8 caracteres hexadecimais) de uma mensagem enviada pelo cliente no WhatsApp.
     */
    public Optional<String> extrairProtocolo(String texto) {
        if (texto == null || texto.isBlank()) {
            return Optional.empty();
        }
        Matcher matcher = PROTOCOLO_PATTERN.matcher(texto);
        if (matcher.find()) {
            return Optional.of(matcher.group(1).toLowerCase(Locale.ROOT));
        }
        return Optional.empty();
    }

    /**
     * Monta uma ou mais Notas Privadas contendo o resumo da IA + histórico completo da conversa no Widget,
     * respeitando o tamanho máximo por nota sem cortar nenhuma mensagem.
     */
    public List<String> montarNotasHistoricoCompleto(Empresa empresa,
                                                     Conversa conversa,
                                                     List<Mensagem> historico,
                                                     String resumoIa) {
        String protocolo = extrairProtocoloCurto(conversa);
        String nomeCliente = extrairNomeCliente(conversa);
        String emailCliente = (conversa != null && conversa.getClienteEmail() != null && !conversa.getClienteEmail().isBlank())
                ? conversa.getClienteEmail().trim()
                : null;
        String canalOrigem = (conversa != null && conversa.getCanal() != null && !conversa.getCanal().isBlank())
                ? conversa.getCanal().trim()
                : "WIDGET";

        List<Mensagem> mensagensValidas = new ArrayList<>();
        if (historico != null) {
            for (Mensagem m : historico) {
                if (m != null && m.getConteudo() != null && !m.getConteudo().isBlank()) {
                    mensagensValidas.add(m);
                }
            }
        }

        StringBuilder cabecalho = new StringBuilder();
        cabecalho.append("📋 HISTÓRICO DO ATENDIMENTO NO WIDGET (Protocolo #").append(protocolo).append(")\n");
        cabecalho.append("👤 Cliente: ").append(nomeCliente);
        if (emailCliente != null) {
            cabecalho.append(" | ✉️ ").append(emailCliente);
        }
        cabecalho.append("\n🏷️ Origem: ").append(canalOrigem);
        if (empresa != null && empresa.getNome() != null && !empresa.getNome().isBlank()) {
            cabecalho.append(" • ").append(empresa.getNome().trim());
        }
        if (resumoIa != null && !resumoIa.isBlank()) {
            cabecalho.append("\n\n✨ Resumo gerado pela IA:\n").append(resumoIa.trim());
        }
        cabecalho.append("\n\n💬 Conversa completa no Widget (").append(mensagensValidas.size()).append(" mensagens):\n");

        if (mensagensValidas.isEmpty()) {
            cabecalho.append("(Nenhuma mensagem anterior registrada no widget.)");
            return List.of(cabecalho.toString());
        }

        List<String> linhasFormatadas = new ArrayList<>(mensagensValidas.size());
        for (Mensagem m : mensagensValidas) {
            String hora = m.getCreatedAt() != null ? "[" + m.getCreatedAt().format(HORA_FMT) + "] " : "";
            String papel = formatarRemetente(m.getRemetente());
            String textoLimpo = m.getConteudo().trim();
            linhasFormatadas.add(hora + papel + ": " + textoLimpo);
        }

        List<String> blocos = new ArrayList<>();
        StringBuilder atual = new StringBuilder(cabecalho);

        for (String linha : linhasFormatadas) {
            // Se uma única linha for gigante, quebra em pedaços seguros
            if (linha.length() > MAX_NOTA_PRIVADA_CHARS - 200) {
                if (atual.length() > cabecalho.length()) {
                    blocos.add(atual.toString().trim());
                    atual = new StringBuilder();
                }
                int pos = 0;
                while (pos < linha.length()) {
                    int end = Math.min(linha.length(), pos + MAX_NOTA_PRIVADA_CHARS - 250);
                    blocos.add(linha.substring(pos, end));
                    pos = end;
                }
                continue;
            }

            if (atual.length() + linha.length() + 2 > MAX_NOTA_PRIVADA_CHARS && atual.length() > 0) {
                blocos.add(atual.toString().trim());
                atual = new StringBuilder();
            }
            if (atual.length() > 0 && atual.charAt(atual.length() - 1) != '\n') {
                atual.append("\n");
            }
            atual.append(linha);
        }

        if (atual.length() > 0) {
            blocos.add(atual.toString().trim());
        }

        if (blocos.size() > 1) {
            List<String> numerados = new ArrayList<>(blocos.size());
            for (int i = 0; i < blocos.size(); i++) {
                String prefixo = i == 0
                        ? ""
                        : "📋 HISTÓRICO DO WIDGET — Protocolo #" + protocolo + " (Continuação " + (i + 1) + "/" + blocos.size() + ")\n\n";
                String sufixo = (i < blocos.size() - 1)
                        ? "\n\n⬇️ (Parte " + (i + 1) + "/" + blocos.size() + " — continua abaixo)"
                        : "\n\n✅ Fim do histórico do Widget (Parte " + (i + 1) + "/" + blocos.size() + ")";
                numerados.add(prefixo + blocos.get(i) + sufixo);
            }
            return numerados;
        }

        return blocos;
    }

    /**
     * Processa webhooks recebidos do Chatwoot (message_created e conversation_status_changed).
     */
    @Transactional
    public ChatwootWebhookResult processarWebhook(String empresaSlug, String tokenRecebido, String payloadJson) {
        if (empresaRepository == null || conversaRepository == null || mensagemRepository == null) {
            return new ChatwootWebhookResult(false, "INDISPONIVEL", "Repositórios não inicializados.", null, null, 0);
        }

        Optional<Empresa> empresaOpt = empresaRepository.findBySlug(empresaSlug);
        if (empresaOpt.isEmpty()) {
            return new ChatwootWebhookResult(false, "EMPRESA_NAO_ENCONTRADA", "Empresa não encontrada.", null, null, 0);
        }

        Empresa empresa = empresaOpt.get();
        if (!empresa.isChatwootPronto()) {
            return new ChatwootWebhookResult(false, "INTEGRACAO_INATIVA", "Integração Chatwoot está desativada para esta empresa.", null, null, 0);
        }

        if (!validarSecretWebhook(empresa.getChatwootWebhookSecret(), tokenRecebido)) {
            throw new SecurityException("Token de webhook do Chatwoot inválido.");
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(payloadJson);
        } catch (Exception e) {
            throw new BusinessException("Payload JSON inválido no webhook do Chatwoot.");
        }

        String event = root.path("event").asText("");
        if ("conversation_status_changed".equalsIgnoreCase(event)) {
            return tratarAlteracaoStatusConversa(empresa, root);
        }

        if ("message_created".equalsIgnoreCase(event)) {
            return tratarMensagemRecebida(empresa, root);
        }

        return new ChatwootWebhookResult(false, "EVENTO_IGNORADO", "Evento '" + event + "' ignorado.", null, null, 0);
    }

    /**
     * Processa webhook do Chatwoot configurado individualmente para um Assistente específico.
     */
    @Transactional
    public ChatwootWebhookResult processarWebhookAssistente(String empresaSlug, String assistenteSlug, String tokenRecebido, String payloadJson) {
        if (empresaRepository == null || assistenteRepository == null || conversaRepository == null || mensagemRepository == null) {
            return new ChatwootWebhookResult(false, "INDISPONIVEL", "Repositórios não inicializados.", null, null, 0);
        }

        Optional<Empresa> empresaOpt = empresaRepository.findBySlug(empresaSlug);
        if (empresaOpt.isEmpty()) {
            return new ChatwootWebhookResult(false, "EMPRESA_NAO_ENCONTRADA", "Empresa não encontrada.", null, null, 0);
        }
        Empresa empresa = empresaOpt.get();

        Optional<Assistente> assistenteOpt = assistenteRepository.findBySlugAndEmpresaId(assistenteSlug, empresa.getId());
        if (assistenteOpt.isEmpty()) {
            return new ChatwootWebhookResult(false, "ASSISTENTE_NAO_ENCONTRADO", "Assistente não encontrado.", null, null, 0);
        }
        Assistente assistente = assistenteOpt.get();

        if (!assistente.isChatwootPronto()) {
            return new ChatwootWebhookResult(false, "INTEGRACAO_INATIVA", "Integração Chatwoot está desativada para este assistente.", null, null, 0);
        }
        if (!validarSecretWebhook(assistente.getChatwootWebhookSecret(), tokenRecebido)) {
            throw new SecurityException("Token de webhook do Chatwoot inválido.");
        }

        // Cria cópia transiente em memória com as credenciais do assistente (sem alterar a entidade Empresa persistida)
        Empresa empresaEfetiva = new Empresa();
        empresaEfetiva.setId(empresa.getId());
        empresaEfetiva.setNome(empresa.getNome() + " • " + assistente.getNome());
        empresaEfetiva.setSlug(empresa.getSlug());
        empresaEfetiva.setChatwootUrl(assistente.getChatwootUrl());
        empresaEfetiva.setChatwootAccountId(assistente.getChatwootAccountId());
        empresaEfetiva.setChatwootInboxId(assistente.getChatwootInboxId());
        empresaEfetiva.setChatwootApiToken(assistente.getChatwootApiToken());
        empresaEfetiva.setChatwootTeamId(assistente.getChatwootTeamId());
        empresaEfetiva.setChatwootWebhookSecret(assistente.getChatwootWebhookSecret());
        empresaEfetiva.setChatwootAtivo(true);
        empresaEfetiva.setTelegramBotToken(assistente.isTelegramProntoParaNotificar() ? assistente.getTelegramBotToken() : empresa.getTelegramBotToken());
        empresaEfetiva.setTelegramChatId(assistente.isTelegramProntoParaNotificar() ? assistente.getTelegramChatId() : empresa.getTelegramChatId());
        empresaEfetiva.setTelegramAtivo(assistente.isTelegramProntoParaNotificar() || empresa.isTelegramProntoParaNotificar());

        JsonNode root;
        try {
            root = objectMapper.readTree(payloadJson);
        } catch (Exception e) {
            throw new BusinessException("Payload JSON inválido no webhook do Chatwoot.");
        }

        String event = root.path("event").asText("");
        if ("conversation_status_changed".equalsIgnoreCase(event)) {
            return tratarAlteracaoStatusConversa(empresaEfetiva, root);
        }
        if ("message_created".equalsIgnoreCase(event)) {
            return tratarMensagemRecebida(empresaEfetiva, root);
        }
        return new ChatwootWebhookResult(false, "EVENTO_IGNORADO", "Evento '" + event + "' ignorado.", null, null, 0);
    }

    private ChatwootWebhookResult tratarMensagemRecebida(Empresa empresa, JsonNode root) {
        // Ignora notas privadas (evita loop com as notas postadas por nós)
        if (root.path("private").asBoolean(false)) {
            return new ChatwootWebhookResult(false, "NOTA_PRIVADA_IGNORADA", "Nota privada ignorada.", null, null, 0);
        }

        // Apenas mensagens recebidas do cliente (incoming / 0)
        JsonNode msgTypeNode = root.path("message_type");
        boolean isIncoming = "incoming".equalsIgnoreCase(msgTypeNode.asText(""))
                || (msgTypeNode.isInt() && msgTypeNode.asInt() == 0);
        if (!isIncoming) {
            return new ChatwootWebhookResult(false, "MENSAGEM_SAIDA_IGNORADA", "Mensagem não é do cliente (incoming).", null, null, 0);
        }

        // Filtro opcional por Inbox ID configurada (ex: Inbox do WhatsApp Cloud API)
        if (empresa.getChatwootInboxId() != null && !empresa.getChatwootInboxId().isBlank()) {
            String inboxIdEvento = extrairInboxIdEvento(root);
            if (inboxIdEvento != null && !inboxIdEvento.equals(empresa.getChatwootInboxId().trim())) {
                return new ChatwootWebhookResult(false, "INBOX_DIFERENTE",
                        "Mensagem de outra Inbox (" + inboxIdEvento + ") ignorada.", null, null, 0);
            }
        }

        Long chatwootConversationId = extrairConversationIdEvento(root);
        if (chatwootConversationId == null || chatwootConversationId <= 0) {
            return new ChatwootWebhookResult(false, "SEM_CONVERSATION_ID", "Payload sem conversation.id.", null, null, 0);
        }

        String conteudo = root.path("content").asText("");
        Optional<String> protocoloOpt = extrairProtocolo(conteudo);
        if (protocoloOpt.isEmpty()) {
            return new ChatwootWebhookResult(false, "SEM_PROTOCOLO",
                    "Mensagem sem protocolo de transbordo do widget.", null, chatwootConversationId, 0);
        }

        String protocolo = protocoloOpt.get();
        Optional<Conversa> conversaOpt = localizarConversaPorProtocolo(empresa.getId(), protocolo);
        if (conversaOpt.isEmpty()) {
            return new ChatwootWebhookResult(false, "CONVERSA_NAO_ENCONTRADA",
                    "Nenhuma conversa encontrada para o protocolo #" + protocolo + ".", null, chatwootConversationId, 0);
        }

        Conversa conversa = conversaOpt.get();
        if (conversa.isChatwootHistoricoEnviado()
                && Objects.equals(conversa.getChatwootConversationId(), chatwootConversationId)) {
            return new ChatwootWebhookResult(false, "JA_SINCRONIZADO",
                    "Histórico do widget já enviado anteriormente para esta conversa no Chatwoot.",
                    conversa.getId(), chatwootConversationId, 0);
        }

        List<Mensagem> historicoCompleto = mensagemRepository.findByConversaIdOrderByCreatedAtAsc(conversa.getId());
        List<String> notas = montarNotasHistoricoCompleto(empresa, conversa, historicoCompleto, conversa.getResumoTransbordo());

        int enviadas = 0;
        for (String nota : notas) {
            ChatwootApiResult resNota = enviarNotaPrivada(empresa, chatwootConversationId, nota);
            if (!resNota.sucesso()) {
                log.warn("Falha ao enviar nota privada ao Chatwoot (empresa={}, conversa={}, cwConv={}): [HTTP {}] {}",
                        empresa.getId(), conversa.getId(), chatwootConversationId, resNota.statusCode(), resNota.detalhe());
                return new ChatwootWebhookResult(false, "ERRO_ENVIO_NOTA",
                        "Falha ao publicar nota privada no Chatwoot: " + resNota.detalhe(),
                        conversa.getId(), chatwootConversationId, enviadas);
            }
            enviadas++;
        }

        // Enriquecimento opcional (não bloqueia o sucesso caso falhe)
        aplicarEtiquetasSeguro(empresa, chatwootConversationId, List.of("transbordo-ia", "widget"));
        atualizarAtributosCustomizadosSeguro(empresa, chatwootConversationId, protocolo, conversa);
        if (empresa.getChatwootTeamId() != null && !empresa.getChatwootTeamId().isBlank()) {
            atribuirEquipeSeguro(empresa, chatwootConversationId, empresa.getChatwootTeamId().trim());
        }

        conversa.setChatwootConversationId(chatwootConversationId);
        conversa.setChatwootHistoricoEnviado(true);
        conversa.setStatus(StatusConversa.EM_ATENDIMENTO_HUMANO);
        conversa.setUpdatedAt(LocalDateTime.now());
        conversaRepository.save(conversa);

        log.info("Histórico completo do widget ({} mensagens em {} nota(s) privada(s)) publicado no Chatwoot: empresa={} conversa={} chatwootConv={}",
                historicoCompleto.size(), enviadas, empresa.getId(), conversa.getId(), chatwootConversationId);

        return new ChatwootWebhookResult(true, "HISTORICO_ENVIADO",
                "Histórico completo do widget enviado como nota privada ao Chatwoot.",
                conversa.getId(), chatwootConversationId, enviadas);
    }

    private ChatwootWebhookResult tratarAlteracaoStatusConversa(Empresa empresa, JsonNode root) {
        String statusChatwoot = root.path("status").asText("");
        if (!"resolved".equalsIgnoreCase(statusChatwoot)) {
            return new ChatwootWebhookResult(false, "STATUS_IGNORADO",
                    "Status '" + statusChatwoot + "' ignorado.", null, null, 0);
        }

        Long chatwootConversationId = extrairConversationIdEvento(root);
        if (chatwootConversationId == null || chatwootConversationId <= 0) {
            return new ChatwootWebhookResult(false, "SEM_CONVERSATION_ID", "Evento de status sem ID da conversa.", null, null, 0);
        }

        Optional<Conversa> conversaOpt = conversaRepository.findByEmpresaIdAndChatwootConversationId(
                empresa.getId(), chatwootConversationId);
        if (conversaOpt.isEmpty()) {
            return new ChatwootWebhookResult(false, "CONVERSA_NAO_VINCULADA",
                    "Conversa do Chatwoot #" + chatwootConversationId + " não está vinculada a um atendimento do widget.",
                    null, chatwootConversationId, 0);
        }

        Conversa conversa = conversaOpt.get();
        if (conversa.getStatus() != StatusConversa.FINALIZADA) {
            conversa.setStatus(StatusConversa.FINALIZADA);
            conversa.setUpdatedAt(LocalDateTime.now());
            conversaRepository.save(conversa);

            if (telegramNotificationService != null && empresa.isTelegramProntoParaNotificar()) {
                telegramNotificationService.notificarAtendimentoEncerradoAssincrono(empresa, conversa, false);
            }
        }

        return new ChatwootWebhookResult(true, "CONVERSA_FINALIZADA",
                "Conversa marcada como FINALIZADA após resolução no Chatwoot.",
                conversa.getId(), chatwootConversationId, 0);
    }

    public ChatwootApiResult enviarNotaPrivada(Empresa empresa, Long chatwootConversationId, String conteudo) {
        String baseUrl = validarENormalizarUrl(empresa.getChatwootUrl());
        String accountId = empresa.getChatwootAccountId().trim();
        String url = baseUrl + "/api/v1/accounts/" + accountId + "/conversations/" + chatwootConversationId + "/messages";

        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("content", conteudo);
            payload.put("message_type", "outgoing");
            payload.put("private", true);
            String json = objectMapper.writeValueAsString(payload);
            return transport.postJson(url, empresa.getChatwootApiToken(), json);
        } catch (Exception e) {
            return new ChatwootApiResult(false, 0, "", "Erro ao serializar nota privada: " + e.getMessage());
        }
    }

    /**
     * Envia uma resposta pública (visível ao cliente no WhatsApp) na conversa do Chatwoot.
     */
    public ChatwootApiResult enviarMensagemPublica(Empresa empresa, Long chatwootConversationId, String conteudo) {
        String baseUrl = validarENormalizarUrl(empresa.getChatwootUrl());
        String accountId = empresa.getChatwootAccountId().trim();
        String url = baseUrl + "/api/v1/accounts/" + accountId + "/conversations/" + chatwootConversationId + "/messages";

        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("content", conteudo);
            payload.put("message_type", "outgoing");
            payload.put("private", false);
            String json = objectMapper.writeValueAsString(payload);
            return transport.postJson(url, empresa.getChatwootApiToken(), json);
        } catch (Exception e) {
            return new ChatwootApiResult(false, 0, "", "Erro ao serializar mensagem pública: " + e.getMessage());
        }
    }

    /**
     * Altera o status da conversa no Chatwoot (ex: "open" para transferir da fila pending do Bot para atendimento humano).
     */
    public ChatwootApiResult alterarStatusConversa(Empresa empresa, Long chatwootConversationId, String novoStatus) {
        String baseUrl = validarENormalizarUrl(empresa.getChatwootUrl());
        String accountId = empresa.getChatwootAccountId().trim();
        String url = baseUrl + "/api/v1/accounts/" + accountId + "/conversations/" + chatwootConversationId + "/toggle_status";

        try {
            String json = objectMapper.writeValueAsString(Map.of("status", novoStatus));
            return transport.postJson(url, empresa.getChatwootApiToken(), json);
        } catch (Exception e) {
            return new ChatwootApiResult(false, 0, "", "Erro ao serializar alteração de status: " + e.getMessage());
        }
    }

    public void aplicarEtiquetasSeguro(Empresa empresa, Long chatwootConversationId, List<String> labels) {
        try {
            String baseUrl = validarENormalizarUrl(empresa.getChatwootUrl());
            String url = baseUrl + "/api/v1/accounts/" + empresa.getChatwootAccountId().trim()
                    + "/conversations/" + chatwootConversationId + "/labels";
            String json = objectMapper.writeValueAsString(Map.of("labels", labels));
            transport.postJson(url, empresa.getChatwootApiToken(), json);
        } catch (Exception e) {
            log.debug("Falha não-bloqueante ao aplicar etiquetas no Chatwoot: {}", e.getMessage());
        }
    }

    public void atribuirEquipeSeguro(Empresa empresa, Long chatwootConversationId, String teamId) {
        try {
            String baseUrl = validarENormalizarUrl(empresa.getChatwootUrl());
            String url = baseUrl + "/api/v1/accounts/" + empresa.getChatwootAccountId().trim()
                    + "/conversations/" + chatwootConversationId + "/assignments";
            String json = objectMapper.writeValueAsString(Map.of("team_id", Long.parseLong(teamId)));
            transport.postJson(url, empresa.getChatwootApiToken(), json);
        } catch (Exception e) {
            log.debug("Falha não-bloqueante ao atribuir equipe no Chatwoot: {}", e.getMessage());
        }
    }

    public void atualizarAtributosCustomizadosSeguro(Empresa empresa,
                                                     Long chatwootConversationId,
                                                     String protocolo,
                                                     Conversa conversa) {
        try {
            String baseUrl = validarENormalizarUrl(empresa.getChatwootUrl());
            String url = baseUrl + "/api/v1/accounts/" + empresa.getChatwootAccountId().trim()
                    + "/conversations/" + chatwootConversationId + "/custom_attributes";
            Map<String, Object> attrs = new LinkedHashMap<>();
            attrs.put("protocolo_ia", protocolo);
            if (conversa.getId() != null) {
                attrs.put("conversa_widget_id", conversa.getId().toString());
            }
            if (conversa.getCanal() != null) {
                attrs.put("canal_origem", conversa.getCanal());
            }
            String json = objectMapper.writeValueAsString(Map.of("custom_attributes", attrs));
            transport.postJson(url, empresa.getChatwootApiToken(), json);
        } catch (Exception e) {
            log.debug("Falha não-bloqueante ao atualizar atributos customizados no Chatwoot: {}", e.getMessage());
        }
    }

    private Optional<Conversa> localizarConversaPorProtocolo(UUID empresaId, String protocolo8) {
        List<Conversa> recentes = conversaRepository.findByEmpresaIdOrderByUpdatedAtDesc(empresaId);
        if (recentes == null || recentes.isEmpty()) {
            return Optional.empty();
        }
        String alvo = protocolo8.toLowerCase(Locale.ROOT);
        for (Conversa c : recentes) {
            if (c != null && c.getId() != null) {
                String prefixo = c.getId().toString().replace("-", "").toLowerCase(Locale.ROOT);
                if (prefixo.startsWith(alvo)) {
                    return Optional.of(c);
                }
            }
        }
        return Optional.empty();
    }

    public boolean validarSecretWebhook(String esperado, String recebido) {
        if (esperado == null || esperado.isBlank()) {
            return true;
        }
        if (recebido == null || recebido.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                esperado.trim().getBytes(StandardCharsets.UTF_8),
                recebido.trim().getBytes(StandardCharsets.UTF_8)
        );
    }

    private Long extrairConversationIdEvento(JsonNode root) {
        JsonNode convId = root.path("conversation").path("id");
        if (convId.canConvertToLong() && convId.asLong() > 0) {
            return convId.asLong();
        }
        JsonNode rootId = root.path("id");
        if (rootId.canConvertToLong() && rootId.asLong() > 0) {
            return rootId.asLong();
        }
        return null;
    }

    private String extrairInboxIdEvento(JsonNode root) {
        JsonNode inboxId = root.path("inbox").path("id");
        if (!inboxId.isMissingNode() && !inboxId.isNull() && !inboxId.asText("").isBlank()) {
            return inboxId.asText().trim();
        }
        JsonNode convInboxId = root.path("conversation").path("inbox_id");
        if (!convInboxId.isMissingNode() && !convInboxId.isNull() && !convInboxId.asText("").isBlank()) {
            return convInboxId.asText().trim();
        }
        return null;
    }

    private List<ChatwootInboxCandidate> parseInboxes(String rawJson) {
        List<ChatwootInboxCandidate> list = new ArrayList<>();
        try {
            JsonNode root = objectMapper.readTree(rawJson);
            JsonNode array = root.has("payload") && root.path("payload").isArray()
                    ? root.path("payload")
                    : (root.isArray() ? root : null);
            if (array != null) {
                for (JsonNode item : array) {
                    String id = item.path("id").asText("");
                    if (id.isBlank()) continue;
                    String nome = item.path("name").asText("Inbox " + id);
                    String canal = item.path("channel_type").asText("");
                    list.add(new ChatwootInboxCandidate(id, nome, canal));
                }
            }
        } catch (Exception e) {
            log.debug("Falha ao interpretar lista de inboxes do Chatwoot: {}", e.getMessage());
        }
        return list;
    }

    private List<ChatwootTeamCandidate> parseTeams(String rawJson) {
        List<ChatwootTeamCandidate> list = new ArrayList<>();
        try {
            JsonNode root = objectMapper.readTree(rawJson);
            JsonNode array = root.has("payload") && root.path("payload").isArray()
                    ? root.path("payload")
                    : (root.isArray() ? root : null);
            if (array != null) {
                for (JsonNode item : array) {
                    String id = item.path("id").asText("");
                    if (id.isBlank()) continue;
                    String nome = item.path("name").asText("Equipe " + id);
                    list.add(new ChatwootTeamCandidate(id, nome));
                }
            }
        } catch (Exception e) {
            log.debug("Falha ao interpretar lista de equipes do Chatwoot: {}", e.getMessage());
        }
        return list;
    }

    private String formatarRemetente(String remetente) {
        if ("USUARIO".equalsIgnoreCase(remetente)) {
            return "👤 Cliente";
        }
        if ("HUMANO".equalsIgnoreCase(remetente) || "ATENDENTE".equalsIgnoreCase(remetente)) {
            return "🎧 Atendente";
        }
        return "🤖 IA";
    }

    private String extrairNomeCliente(Conversa conversa) {
        if (conversa == null) return "Visitante";
        if (conversa.getClienteNome() != null && !conversa.getClienteNome().isBlank()) {
            return conversa.getClienteNome().trim();
        }
        if (conversa.getClienteIdentificador() != null && !conversa.getClienteIdentificador().isBlank()) {
            return conversa.getClienteIdentificador().trim();
        }
        return "Visitante";
    }

    private String extrairProtocoloCurto(Conversa conversa) {
        if (conversa == null || conversa.getId() == null) {
            return "ATEND";
        }
        String raw = conversa.getId().toString().replace("-", "");
        return raw.length() >= 8 ? raw.substring(0, 8) : raw;
    }

    private String traduzirErroChatwoot(int statusCode, String detalhe) {
        if (statusCode == 401 || statusCode == 403) {
            return "API Access Token inválido ou sem permissão no Chatwoot (HTTP " + statusCode + ").";
        }
        if (statusCode == 404) {
            return "Account ID ou URL do Chatwoot não encontrados (HTTP 404). Verifique a URL base e o Account ID.";
        }
        return (detalhe != null && !detalhe.isBlank()) ? detalhe : "Falha na comunicação com o Chatwoot (HTTP " + statusCode + ").";
    }

    private static ChatwootTransport createDefaultTransport() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(8))
                .build();

        return new ChatwootTransport() {
            @Override
            public ChatwootApiResult get(String fullUrl, String apiToken) {
                try {
                    HttpRequest request = HttpRequest.newBuilder(URI.create(fullUrl))
                            .timeout(Duration.ofSeconds(12))
                            .header("api_access_token", apiToken)
                            .header("Accept", "application/json")
                            .GET()
                            .build();
                    HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                    int status = response.statusCode();
                    boolean ok = status >= 200 && status < 300;
                    return new ChatwootApiResult(ok, status, response.body(), ok ? "OK" : "HTTP " + status);
                } catch (Exception e) {
                    return new ChatwootApiResult(false, 0, "", "Falha de conexão com o Chatwoot: " + e.getMessage());
                }
            }

            @Override
            public ChatwootApiResult postJson(String fullUrl, String apiToken, String jsonBody) {
                try {
                    HttpRequest request = HttpRequest.newBuilder(URI.create(fullUrl))
                            .timeout(Duration.ofSeconds(12))
                            .header("api_access_token", apiToken)
                            .header("Content-Type", "application/json; charset=UTF-8")
                            .header("Accept", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                            .build();
                    HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                    int status = response.statusCode();
                    boolean ok = status >= 200 && status < 300;
                    return new ChatwootApiResult(ok, status, response.body(), ok ? "OK" : "HTTP " + status);
                } catch (Exception e) {
                    return new ChatwootApiResult(false, 0, "", "Falha de conexão com o Chatwoot: " + e.getMessage());
                }
            }
        };
    }
}
