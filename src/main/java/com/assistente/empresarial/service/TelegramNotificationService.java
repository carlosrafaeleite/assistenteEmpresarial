package com.assistente.empresarial.service;

import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.model.Assistente;
import com.assistente.empresarial.model.Conversa;
import com.assistente.empresarial.model.Empresa;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

/**
 * Serviço opcional de alertas via Telegram Bot API.
 * Envia uma notificação ("bipe") quando um cliente solicita atendimento humano,
 * com link direto para o painel nativo de atendimento do portal.
 */
@Service
public class TelegramNotificationService {

    private static final Logger log = LoggerFactory.getLogger(TelegramNotificationService.class);
    private static final String TELEGRAM_API_BASE = "https://api.telegram.org/bot";
    private static final Pattern BOT_TOKEN_PATTERN = Pattern.compile("^\\d{5,20}:[A-Za-z0-9_-]{20,100}$");
    private static final Pattern CHAT_ID_PATTERN = Pattern.compile("^(-?\\d{4,25}|@[A-Za-z0-9_]{4,64})$");

    public record TelegramDeliveryResult(boolean sucesso, int statusCode, String detalhe) {}

    public record TelegramChatCandidate(String chatId, String nome, String tipo, String username) {}

    public interface TelegramTransport {
        TelegramDeliveryResult sendMessage(String botToken, String chatId, String htmlText, String buttonText, String buttonUrl);
        String getUpdatesRaw(String botToken) throws Exception;
    }

    private final TelegramTransport transport;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl = "http://localhost:5173";

    @Autowired
    public TelegramNotificationService() {
        this.transport = createDefaultTransport();
    }

    public TelegramNotificationService(TelegramTransport transport) {
        this.transport = transport != null ? transport : createDefaultTransport();
    }

    public String validarBotToken(String rawToken) {
        if (rawToken == null || rawToken.trim().isEmpty()) {
            throw new BusinessException("O Bot Token do Telegram não pode ser vazio.");
        }
        String token = rawToken.trim();
        if (!BOT_TOKEN_PATTERN.matcher(token).matches()) {
            throw new BusinessException(
                    "Bot Token do Telegram inválido. Copie o token gerado pelo @BotFather (formato: 123456789:AAH...).");
        }
        return token;
    }

    public String validarChatId(String rawChatId) {
        if (rawChatId == null || rawChatId.trim().isEmpty()) {
            throw new BusinessException("O Chat ID do Telegram não pode ser vazio.");
        }
        String chatId = rawChatId.trim();
        if (!CHAT_ID_PATTERN.matcher(chatId).matches()) {
            throw new BusinessException(
                    "Chat ID do Telegram inválido. Informe um número (ex: 123456789 ou -1001234567890) ou @canal.");
        }
        return chatId;
    }

    /**
     * Dispara alerta assíncrono no Telegram apenas se a integração estiver configurada E ativada (ligada).
     * Nunca lança exceção para não impactar o atendimento no chat.
     */
    public void notificarTransbordoAssincrono(Empresa empresa, Conversa conversa, String mensagemCliente) {
        notificarTransbordoAssincrono(empresa, conversa, mensagemCliente, true);
    }

    /**
     * Dispara alerta assíncrono no Telegram para nova solicitação de atendimento humano
     * ou nova mensagem do cliente em uma conversa já direcionada ao atendimento humano.
     */
    public void notificarTransbordoAssincrono(Empresa empresa, Conversa conversa, String mensagemCliente, boolean novaSolicitacao) {
        notificarTransbordoAssincrono(empresa, null, conversa, mensagemCliente, novaSolicitacao);
    }

    public void notificarTransbordoAssincrono(Empresa empresa, Assistente assistente, Conversa conversa, String mensagemCliente, boolean novaSolicitacao) {
        if (empresa == null || conversa == null) {
            return;
        }
        String[] cred = resolverCredenciaisTelegram(empresa, assistente);
        if (cred == null) {
            log.debug("Alerta Telegram ignorado para empresa {} (nenhuma configuração ativa)", empresa.getId());
            return;
        }

        final String botToken = cred[0];
        final String chatId = cred[1];
        final String textoHtml = montarMensagemTransbordo(empresa, conversa, mensagemCliente, novaSolicitacao);
        final String linkPublico = obterLinkPublicoConversa(conversa);
        final String textoBotao = linkPublico != null ? "🎧 Abrir atendimento no portal" : null;

        CompletableFuture.runAsync(() -> {
            try {
                TelegramDeliveryResult res = transport.sendMessage(botToken, chatId, textoHtml, textoBotao, linkPublico);
                if (res.sucesso()) {
                    log.info("Alerta Telegram enviado com sucesso para empresa={} conversa={} (novaSolicitacao={})",
                            empresa.getId(), conversa.getId(), novaSolicitacao);
                } else {
                    log.warn("Falha ao enviar alerta Telegram para empresa {}: [HTTP {}] {}",
                            empresa.getId(), res.statusCode(), res.detalhe());
                }
            } catch (Exception e) {
                log.warn("Erro inesperado ao enviar alerta Telegram para empresa {}: {}", empresa.getId(), e.getMessage());
            }
        });
    }

    /**
     * Notifica no Telegram quando um atendimento é transferido para o WhatsApp do lojista,
     * enviando o protocolo e o resumo gerado pela IA para consulta rápida.
     */
    public void notificarTransbordoWhatsappAssincrono(Empresa empresa, Conversa conversa, String protocoloCurto, String resumo) {
        notificarTransbordoWhatsappAssincrono(empresa, null, conversa, protocoloCurto, resumo);
    }

    public void notificarTransbordoWhatsappAssincrono(Empresa empresa, Assistente assistente, Conversa conversa, String protocoloCurto, String resumo) {
        if (empresa == null || conversa == null) {
            return;
        }
        String[] cred = resolverCredenciaisTelegram(empresa, assistente);
        if (cred == null) {
            return;
        }

        final String botToken = cred[0];
        final String chatId = cred[1];
        final String clienteNome = extrairNomeCliente(conversa);
        final String linkPublico = obterLinkPublicoConversa(conversa);
        final String textoBotao = linkPublico != null ? "🎧 Abrir histórico no portal" : null;

        StringBuilder sb = new StringBuilder();
        sb.append("📲 <b>Transferido p/ WhatsApp — ").append(escapeHtml(clienteNome)).append("</b>");
        if (protocoloCurto != null && !protocoloCurto.isBlank()) {
            sb.append(" (#").append(escapeHtml(protocoloCurto)).append(")");
        }
        if (resumo != null && !resumo.isBlank()) {
            sb.append("\n📝 ").append(escapeHtml(resumo.trim()));
        }

        final String textoHtml = sb.toString();
        CompletableFuture.runAsync(() -> {
            try {
                TelegramDeliveryResult res = transport.sendMessage(botToken, chatId, textoHtml, textoBotao, linkPublico);
                if (res.sucesso()) {
                    log.info("Alerta Telegram (TRANSBORDO_WHATSAPP) enviado para empresa={} conversa={}",
                            empresa.getId(), conversa.getId());
                } else {
                    log.warn("Falha ao enviar alerta Telegram (TRANSBORDO_WHATSAPP) para empresa {}: [HTTP {}] {}",
                            empresa.getId(), res.statusCode(), res.detalhe());
                }
            } catch (Exception e) {
                log.warn("Erro inesperado ao enviar alerta Telegram (TRANSBORDO_WHATSAPP) para empresa {}: {}",
                        empresa.getId(), e.getMessage());
            }
        });
    }

    /**
     * Notifica no Telegram quando um atendente humano assume a conversa no portal,
     * avisando a equipe que o cliente já está sendo atendido.
     */
    public void notificarAtendimentoAssumidoAssincrono(Empresa empresa, Conversa conversa) {
        notificarAtendimentoAssumidoAssincrono(empresa, null, conversa);
    }

    public void notificarAtendimentoAssumidoAssincrono(Empresa empresa, Assistente assistente, Conversa conversa) {
        if (empresa == null || conversa == null) {
            return;
        }
        String[] cred = resolverCredenciaisTelegram(empresa, assistente);
        if (cred == null) {
            return;
        }

        final String botToken = cred[0];
        final String chatId = cred[1];
        final String clienteNome = extrairNomeCliente(conversa);
        final String textoHtml = "✅ <b>Atendimento assumido — " + escapeHtml(clienteNome) + "</b> (em andamento no portal)";

        dispararStatusAssincrono(empresa, conversa, botToken, chatId, textoHtml, "ATENDIMENTO_ASSUMIDO");
    }

    /**
     * Notifica no Telegram quando o atendimento humano é encerrado ou devolvido para a IA.
     */
    public void notificarAtendimentoEncerradoAssincrono(Empresa empresa, Conversa conversa, boolean devolverParaBot) {
        notificarAtendimentoEncerradoAssincrono(empresa, null, conversa, devolverParaBot);
    }

    public void notificarAtendimentoEncerradoAssincrono(Empresa empresa, Assistente assistente, Conversa conversa, boolean devolverParaBot) {
        if (empresa == null || conversa == null) {
            return;
        }
        String[] cred = resolverCredenciaisTelegram(empresa, assistente);
        if (cred == null) {
            return;
        }

        final String botToken = cred[0];
        final String chatId = cred[1];
        final String clienteNome = extrairNomeCliente(conversa);
        final String textoHtml = devolverParaBot
                ? "🤖 <b>Atendimento concluído — " + escapeHtml(clienteNome) + "</b> (devolvido para a IA)"
                : "✔️ <b>Atendimento encerrado — " + escapeHtml(clienteNome) + "</b>";

        dispararStatusAssincrono(empresa, conversa, botToken, chatId, textoHtml, "ATENDIMENTO_ENCERRADO");
    }

    /**
     * Resolve credenciais efetivas de Telegram respeitando precedência: Assistente > Empresa.
     */
    private String[] resolverCredenciaisTelegram(Empresa empresa, Assistente assistente) {
        if (assistente != null && assistente.isTelegramProntoParaNotificar()) {
            return new String[]{assistente.getTelegramBotToken(), assistente.getTelegramChatId()};
        }
        if (empresa != null && empresa.isTelegramProntoParaNotificar()) {
            return new String[]{empresa.getTelegramBotToken(), empresa.getTelegramChatId()};
        }
        return null;
    }

    private void dispararStatusAssincrono(Empresa empresa, Conversa conversa, String botToken, String chatId,
                                          String textoHtml, String evento) {
        CompletableFuture.runAsync(() -> {
            try {
                TelegramDeliveryResult res = transport.sendMessage(botToken, chatId, textoHtml, null, null);
                if (res.sucesso()) {
                    log.info("Status Telegram ({}) enviado para empresa={} conversa={}", evento, empresa.getId(), conversa.getId());
                } else {
                    log.warn("Falha ao enviar status Telegram ({}) para empresa {}: [HTTP {}] {}",
                            evento, empresa.getId(), res.statusCode(), res.detalhe());
                }
            } catch (Exception e) {
                log.warn("Erro inesperado ao enviar status Telegram ({}) para empresa {}: {}",
                        evento, empresa.getId(), e.getMessage());
            }
        });
    }

    /**
     * Envia um alerta de teste síncrono para validar Bot Token + Chat ID.
     */
    public TelegramDeliveryResult enviarTeste(String botToken, String chatId, String nomeEmpresa) {
        String tokenValido = validarBotToken(botToken);
        String chatValido = validarChatId(chatId);

        String empresa = (nomeEmpresa != null && !nomeEmpresa.isBlank()) ? nomeEmpresa.trim() : "Sua Empresa";
        String linkPublico = obterLinkPublicoPainel();
        String textoBotao = linkPublico != null ? "🎧 Abrir painel de atendimento" : null;
        String textoHtml = "🔔 <b>Teste de alerta — " + escapeHtml(empresa) + "</b>\n"
                + "✅ Tudo certo! Você receberá um aviso aqui sempre que um cliente chamar atendimento humano.";

        return transport.sendMessage(tokenValido, chatValido, textoHtml, textoBotao, linkPublico);
    }

    /**
     * Consulta os últimos chats que enviaram mensagem (/start) para o bot,
     * facilitando a descoberta automática do Chat ID sem precisar de bots de terceiros.
     */
    public List<TelegramChatCandidate> descobrirChatsRecentes(String botToken) {
        String tokenValido = validarBotToken(botToken);
        try {
            String raw = transport.getUpdatesRaw(tokenValido);
            JsonNode root = objectMapper.readTree(raw);
            if (!root.path("ok").asBoolean(false)) {
                String desc = root.path("description").asText("Token inválido ou sem permissão.");
                throw new BusinessException("Telegram recusou a consulta: " + desc);
            }

            Map<String, TelegramChatCandidate> encontrados = new LinkedHashMap<>();
            JsonNode results = root.path("result");
            if (results.isArray()) {
                for (JsonNode update : results) {
                    JsonNode chat = extrairNoChat(update);
                    if (chat == null || chat.isMissingNode() || !chat.has("id")) {
                        continue;
                    }
                    String id = chat.path("id").asText();
                    String tipo = chat.path("type").asText("private");
                    String username = chat.path("username").asText("");
                    String nome = chat.hasNonNull("title")
                            ? chat.path("title").asText()
                            : (chat.path("first_name").asText("") + " " + chat.path("last_name").asText("")).trim();
                    if (nome.isBlank()) {
                        nome = !username.isBlank() ? "@" + username : "Chat " + id;
                    }
                    encontrados.put(id, new TelegramChatCandidate(id, nome, tipo, username));
                }
            }
            return new ArrayList<>(encontrados.values());
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("Não foi possível consultar o Telegram: " + e.getMessage());
        }
    }

    String montarMensagemTransbordo(Empresa empresa, Conversa conversa, String mensagemCliente) {
        return montarMensagemTransbordo(empresa, conversa, mensagemCliente, true);
    }

    String montarMensagemTransbordo(Empresa empresa, Conversa conversa, String mensagemCliente, boolean novaSolicitacao) {
        String clienteNome = extrairNomeCliente(conversa);
        String msgLimpa = mensagemCliente != null ? mensagemCliente.trim() : "";
        if (msgLimpa.length() > 300) {
            msgLimpa = msgLimpa.substring(0, 297) + "...";
        }

        String cabecalho = novaSolicitacao
                ? "🔔 <b>Novo atendimento — " + escapeHtml(clienteNome) + "</b>"
                : "💬 <b>Nova mensagem — " + escapeHtml(clienteNome) + "</b>";

        if (msgLimpa.isBlank()) {
            return cabecalho;
        }
        return cabecalho + ": " + escapeHtml(msgLimpa);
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

    String obterLinkPublicoConversa(Conversa conversa) {
        String base = obterLinkPublicoPainel();
        if (base == null) {
            return null;
        }
        if (conversa != null && conversa.getId() != null) {
            return base + "?conversaId=" + conversa.getId();
        }
        return base;
    }

    String obterLinkPublicoPainel() {
        String base = normalizarFrontendUrl();
        if (base.startsWith("https://") && !base.contains("localhost") && !base.contains("127.0.0.1")) {
            return base + "/dashboard/atendimento";
        }
        return null;
    }

    private JsonNode extrairNoChat(JsonNode update) {
        if (update.has("message")) return update.path("message").path("chat");
        if (update.has("edited_message")) return update.path("edited_message").path("chat");
        if (update.has("channel_post")) return update.path("channel_post").path("chat");
        if (update.has("my_chat_member")) return update.path("my_chat_member").path("chat");
        return null;
    }

    private String normalizarFrontendUrl() {
        String base = (frontendUrl != null && !frontendUrl.isBlank()) ? frontendUrl.trim() : "http://localhost:5173";
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    static String escapeHtml(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private TelegramTransport createDefaultTransport() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(8))
                .build();

        return new TelegramTransport() {
            @Override
            public TelegramDeliveryResult sendMessage(String botToken, String chatId, String htmlText, String buttonText, String buttonUrl) {
                try {
                    Map<String, Object> payload = new LinkedHashMap<>();
                    payload.put("chat_id", chatId);
                    payload.put("text", htmlText);
                    payload.put("parse_mode", "HTML");
                    payload.put("disable_web_page_preview", true);
                    if (buttonText != null && !buttonText.isBlank() && buttonUrl != null && !buttonUrl.isBlank()) {
                        payload.put("reply_markup", Map.of(
                                "inline_keyboard", List.of(
                                        List.of(Map.of("text", buttonText, "url", buttonUrl))
                                )
                        ));
                    }

                    String json = objectMapper.writeValueAsString(payload);
                    URI uri = URI.create(TELEGRAM_API_BASE + botToken + "/sendMessage");

                    HttpRequest request = HttpRequest.newBuilder(uri)
                            .timeout(Duration.ofSeconds(10))
                            .header("Content-Type", "application/json; charset=UTF-8")
                            .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                            .build();

                    HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                    int status = response.statusCode();
                    if (status >= 200 && status < 300) {
                        JsonNode body = objectMapper.readTree(response.body());
                        if (body.path("ok").asBoolean(false)) {
                            return new TelegramDeliveryResult(true, status, "OK");
                        }
                        String desc = body.path("description").asText("Erro retornado pelo Telegram");
                        return new TelegramDeliveryResult(false, status, traduzirErroTelegram(desc));
                    }

                    String detalhe = extrairDescricaoErro(response.body(), status);
                    return new TelegramDeliveryResult(false, status, traduzirErroTelegram(detalhe));
                } catch (Exception e) {
                    return new TelegramDeliveryResult(false, 0, "Falha de conexão com a API do Telegram: " + e.getMessage());
                }
            }

            @Override
            public String getUpdatesRaw(String botToken) throws Exception {
                URI uri = URI.create(TELEGRAM_API_BASE + botToken + "/getUpdates?limit=20");
                HttpRequest request = HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofSeconds(10))
                        .GET()
                        .build();
                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                return response.body();
            }
        };
    }

    private String extrairDescricaoErro(String body, int status) {
        try {
            JsonNode node = objectMapper.readTree(body);
            if (node.hasNonNull("description")) {
                return node.path("description").asText();
            }
        } catch (Exception ignored) {
            // fallback para status HTTP
        }
        return "HTTP " + status;
    }

    private String traduzirErroTelegram(String desc) {
        if (desc == null) return "Erro desconhecido no Telegram.";
        String lower = desc.toLowerCase(Locale.ROOT);
        if (lower.contains("unauthorized")) {
            return "Bot Token inválido ou revogado (Unauthorized). Verifique o token no @BotFather.";
        }
        if (lower.contains("chat not found")) {
            return "Chat ID não encontrado. Abra seu bot no Telegram e envie /start (ou adicione o bot ao grupo) antes de testar.";
        }
        if (lower.contains("bot was blocked")) {
            return "O bot foi bloqueado neste chat do Telegram.";
        }
        return desc;
    }
}
