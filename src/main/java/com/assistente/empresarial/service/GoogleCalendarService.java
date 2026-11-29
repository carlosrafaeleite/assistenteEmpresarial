package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.GoogleCalendarItemDTO;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.exception.ResourceNotFoundException;
import com.assistente.empresarial.model.Agendamento;
import com.assistente.empresarial.model.Assistente;
import com.assistente.empresarial.model.ProfissionalAgenda;
import com.assistente.empresarial.repository.AssistenteRepository;
import com.assistente.empresarial.security.TokenCryptoService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class GoogleCalendarService {

    private static final Logger log = LoggerFactory.getLogger(GoogleCalendarService.class);

    private static final String GOOGLE_AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String GOOGLE_TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token";
    private static final String GOOGLE_REVOKE_ENDPOINT = "https://oauth2.googleapis.com/revoke";
    private static final String GOOGLE_USERINFO_ENDPOINT = "https://www.googleapis.com/oauth2/v2/userinfo";
    private static final String GOOGLE_CALENDAR_API_BASE = "https://www.googleapis.com/calendar/v3";
    private static final String OAUTH_SCOPES = "https://www.googleapis.com/auth/calendar https://www.googleapis.com/auth/userinfo.email";
    private static final long STATE_TTL_MS = 10 * 60 * 1000L; // 10 minutos
    private static final long REFRESH_SAFETY_MARGIN_SECONDS = 60L;

    private static final Map<String, String> EVENT_COLOR_HEX = Map.ofEntries(
            Map.entry("1", "#7986CB"),
            Map.entry("2", "#33B679"),
            Map.entry("3", "#8E24AA"),
            Map.entry("4", "#E67C73"),
            Map.entry("5", "#F6BF26"),
            Map.entry("6", "#F4511E"),
            Map.entry("7", "#039BE5"),
            Map.entry("8", "#616161"),
            Map.entry("9", "#3F51B5"),
            Map.entry("10", "#0B8043"),
            Map.entry("11", "#D50000")
    );

    public record IntervaloOcupado(LocalDateTime inicio, LocalDateTime fim) {}

    public record OAuthStatePayload(UUID assistenteId, UUID empresaId) {}

    private final AssistenteRepository assistenteRepository;
    private final TokenCryptoService tokenCryptoService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    private final String clientId;
    private final String clientSecret;
    private final String redirectUri;
    private final String stateSecret;
    private final String frontendUrl;

    @Autowired
    public GoogleCalendarService(
            AssistenteRepository assistenteRepository,
            TokenCryptoService tokenCryptoService,
            ObjectMapper objectMapper,
            @Value("${google.oauth.client-id:}") String clientId,
            @Value("${google.oauth.client-secret:}") String clientSecret,
            @Value("${google.oauth.redirect-uri:http://localhost:8080/api/integracoes/google/callback}") String redirectUri,
            @Value("${google.oauth.state-secret:${api.security.token.secret:}}") String stateSecret,
            @Value("${app.frontend.url:http://localhost:5173}") String frontendUrl) {
        this(
                assistenteRepository,
                tokenCryptoService,
                objectMapper,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build(),
                clientId,
                clientSecret,
                redirectUri,
                stateSecret,
                frontendUrl
        );
    }

    public GoogleCalendarService(
            AssistenteRepository assistenteRepository,
            TokenCryptoService tokenCryptoService,
            ObjectMapper objectMapper,
            HttpClient httpClient,
            String clientId,
            String clientSecret,
            String redirectUri,
            String stateSecret,
            String frontendUrl) {
        this.assistenteRepository = assistenteRepository;
        this.tokenCryptoService = tokenCryptoService;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
        this.clientId = clientId != null ? clientId.trim() : "";
        this.clientSecret = clientSecret != null ? clientSecret.trim() : "";
        this.redirectUri = redirectUri != null ? redirectUri.trim() : "";
        this.stateSecret = stateSecret != null ? stateSecret.trim() : "";
        this.frontendUrl = (frontendUrl != null && !frontendUrl.isBlank())
                ? frontendUrl.trim().replaceAll("/+$", "")
                : "http://localhost:5173";
    }

    // =========================================================================
    // OAuth2: Auth URL, State Assinado, Callback, Desconexão e Refresh Token
    // =========================================================================

    public String gerarAuthUrl(UUID assistenteId, UUID empresaId) {
        validarCredenciaisOAuthConfiguradas();

        assistenteRepository.findByIdAndEmpresaId(assistenteId, empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Assistente não encontrado ou não pertence à empresa."));

        String state = gerarStateAssinado(assistenteId, empresaId);

        return GOOGLE_AUTH_ENDPOINT
                + "?client_id=" + encode(clientId)
                + "&redirect_uri=" + encode(redirectUri)
                + "&response_type=code"
                + "&scope=" + encode(OAUTH_SCOPES)
                + "&access_type=offline"
                + "&prompt=consent"
                + "&include_granted_scopes=true"
                + "&state=" + encode(state);
    }

    public String gerarStateAssinado(UUID assistenteId, UUID empresaId) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .subject("google_calendar_oauth")
                .claim("assistenteId", assistenteId.toString())
                .claim("empresaId", empresaId.toString())
                .claim("nonce", UUID.randomUUID().toString())
                .issuedAt(new Date(now))
                .expiration(new Date(now + STATE_TTL_MS))
                .signWith(getStateSigningKey())
                .compact();
    }

    public OAuthStatePayload validarStateAssinado(String state) {
        if (state == null || state.isBlank()) {
            throw new BusinessException("Parâmetro state do OAuth Google ausente.");
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(getStateSigningKey())
                    .build()
                    .parseSignedClaims(state)
                    .getPayload();

            if (!"google_calendar_oauth".equals(claims.getSubject())) {
                throw new BusinessException("Parâmetro state inválido para integração Google Calendar.");
            }
            UUID assistenteId = UUID.fromString(claims.get("assistenteId", String.class));
            UUID empresaId = UUID.fromString(claims.get("empresaId", String.class));
            return new OAuthStatePayload(assistenteId, empresaId);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("Parâmetro state expirado ou inválido. Tente conectar novamente.");
        }
    }

    public String processarCallback(String code, String state, String error) {
        OAuthStatePayload statePayload;
        try {
            statePayload = validarStateAssinado(state);
        } catch (Exception e) {
            log.warn("Callback OAuth Google rejeitado (state inválido): {}", e.getMessage());
            return frontendUrl + "/dashboard/arquivos?googleAuth=error&motivo=" + encode("Sessão de autorização expirada ou inválida.");
        }

        UUID assistenteId = statePayload.assistenteId();
        UUID empresaId = statePayload.empresaId();

        if (error != null && !error.isBlank()) {
            log.info("Autorização Google Calendar cancelada/recusada para assistente {}: {}", assistenteId, error);
            return montarUrlRetornoFrontend(assistenteId, false, "Autorização cancelada no Google (" + error + ").");
        }

        if (code == null || code.isBlank()) {
            return montarUrlRetornoFrontend(assistenteId, false, "Código de autorização não recebido do Google.");
        }

        try {
            validarCredenciaisOAuthConfiguradas();

            Assistente assistente = assistenteRepository.findByIdAndEmpresaId(assistenteId, empresaId)
                    .orElseThrow(() -> new ResourceNotFoundException("Assistente não encontrado."));

            JsonNode tokenResponse = trocarCodigoPorTokens(code);
            String accessToken = tokenResponse.path("access_token").asText(null);
            String refreshToken = tokenResponse.path("refresh_token").asText(null);
            long expiresIn = tokenResponse.path("expires_in").asLong(3600L);
            String grantedScopes = tokenResponse.path("scope").asText("");

            if (accessToken == null || accessToken.isBlank()) {
                return montarUrlRetornoFrontend(assistenteId, false, "O Google não retornou um access_token válido.");
            }

            if (!grantedScopes.isBlank() && !grantedScopes.contains("googleapis.com/auth/calendar")) {
                log.warn("Callback OAuth Google rejeitado para assistente {}: escopo de Calendar não concedido (scope='{}')",
                        assistenteId, grantedScopes);
                return montarUrlRetornoFrontend(
                        assistenteId,
                        false,
                        "A permissão do Google Agenda não foi concedida. Clique em Conectar novamente e marque a caixa de acesso ao Google Agenda na tela do Google."
                );
            }

            String emailConectado = buscarEmailUsuarioGoogle(accessToken);

            assistente.setGoogleAccessToken(tokenCryptoService.encrypt(accessToken));
            if (refreshToken != null && !refreshToken.isBlank()) {
                assistente.setGoogleRefreshToken(tokenCryptoService.encrypt(refreshToken));
            }
            assistente.setGoogleTokenExpiraEm(LocalDateTime.now().plusSeconds(expiresIn));
            if (emailConectado != null && !emailConectado.isBlank()) {
                assistente.setGoogleEmailConectado(emailConectado);
            }
            assistente.setUpdatedAt(LocalDateTime.now());
            assistenteRepository.save(assistente);

            log.info("Google Calendar conectado com sucesso para assistente {} (conta: {}).", assistenteId, emailConectado);
            return montarUrlRetornoFrontend(assistenteId, true, null);
        } catch (Exception e) {
            log.error("Erro no callback OAuth Google para assistente {}: {}", assistenteId, e.getMessage(), e);
            return montarUrlRetornoFrontend(assistenteId, false, "Falha ao concluir conexão com o Google Calendar: " + e.getMessage());
        }
    }

    public Assistente desconectarGoogle(Assistente assistente) {
        String tokenParaRevogar = null;
        try {
            if (assistente.getGoogleRefreshToken() != null && !assistente.getGoogleRefreshToken().isBlank()) {
                tokenParaRevogar = tokenCryptoService.decrypt(assistente.getGoogleRefreshToken());
            } else if (assistente.getGoogleAccessToken() != null && !assistente.getGoogleAccessToken().isBlank()) {
                tokenParaRevogar = tokenCryptoService.decrypt(assistente.getGoogleAccessToken());
            }
        } catch (Exception e) {
            log.warn("Não foi possível descriptografar token para revogação no Google (assistente {}): {}", assistente.getId(), e.getMessage());
        }

        if (tokenParaRevogar != null && !tokenParaRevogar.isBlank()) {
            try {
                String body = "token=" + encode(tokenParaRevogar);
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(GOOGLE_REVOKE_ENDPOINT))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .timeout(Duration.ofSeconds(10))
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build();
                httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            } catch (Exception e) {
                log.warn("Falha não-bloqueante ao revogar token no Google (assistente {}): {}", assistente.getId(), e.getMessage());
            }
        }

        assistente.setGoogleAccessToken(null);
        assistente.setGoogleRefreshToken(null);
        assistente.setGoogleTokenExpiraEm(null);
        assistente.setGoogleEmailConectado(null);
        assistente.setUpdatedAt(LocalDateTime.now());
        return assistenteRepository.save(assistente);
    }

    public String obterAccessTokenValido(Assistente assistente) {
        if (!assistente.isGoogleConectado()) {
            throw new BusinessException("Google Agenda não está conectado neste assistente.");
        }

        String accessTokenCifrado = assistente.getGoogleAccessToken();
        LocalDateTime expiraEm = assistente.getGoogleTokenExpiraEm();

        boolean tokenAindaValido = accessTokenCifrado != null
                && !accessTokenCifrado.isBlank()
                && expiraEm != null
                && expiraEm.isAfter(LocalDateTime.now().plusSeconds(REFRESH_SAFETY_MARGIN_SECONDS));

        if (tokenAindaValido) {
            return tokenCryptoService.decrypt(accessTokenCifrado);
        }

        return renovarAccessToken(assistente);
    }

    public String renovarAccessToken(Assistente assistente) {
        validarCredenciaisOAuthConfiguradas();

        if (assistente.getGoogleRefreshToken() == null || assistente.getGoogleRefreshToken().isBlank()) {
            throw new BusinessException("Token do Google expirado e sem refresh_token salvo. Reconecte o Google Agenda.");
        }

        String refreshToken = tokenCryptoService.decrypt(assistente.getGoogleRefreshToken());
        String formBody = "client_id=" + encode(clientId)
                + "&client_secret=" + encode(clientSecret)
                + "&refresh_token=" + encode(refreshToken)
                + "&grant_type=refresh_token";

        JsonNode json = enviarFormPost(GOOGLE_TOKEN_ENDPOINT, formBody, "Erro ao renovar access token do Google Calendar");

        String novoAccessToken = json.path("access_token").asText(null);
        long expiresIn = json.path("expires_in").asLong(3600L);
        String novoRefreshToken = json.path("refresh_token").asText(null);

        if (novoAccessToken == null || novoAccessToken.isBlank()) {
            throw new BusinessException("O Google não retornou um novo access_token ao renovar a sessão. Reconecte o Google Agenda.");
        }

        assistente.setGoogleAccessToken(tokenCryptoService.encrypt(novoAccessToken));
        if (novoRefreshToken != null && !novoRefreshToken.isBlank()) {
            assistente.setGoogleRefreshToken(tokenCryptoService.encrypt(novoRefreshToken));
        }
        assistente.setGoogleTokenExpiraEm(LocalDateTime.now().plusSeconds(expiresIn));
        assistente.setUpdatedAt(LocalDateTime.now());
        assistenteRepository.save(assistente);

        log.info("Access token do Google Calendar renovado automaticamente para assistente {}.", assistente.getId());
        return novoAccessToken;
    }

    // =========================================================================
    // Google Calendar API v3: Calendários, FreeBusy e Eventos
    // =========================================================================

    public List<GoogleCalendarItemDTO> listarCalendarios(Assistente assistente) {
        String accessToken = obterAccessTokenValido(assistente);
        String url = GOOGLE_CALENDAR_API_BASE + "/users/me/calendarList?minAccessRole=writer";

        JsonNode root = enviarGetJson(url, accessToken, "Erro ao listar agendas do Google Calendar");
        List<GoogleCalendarItemDTO> result = new ArrayList<>();

        JsonNode items = root.path("items");
        if (items.isArray()) {
            for (JsonNode item : items) {
                result.add(new GoogleCalendarItemDTO(
                        item.path("id").asText(""),
                        item.path("summary").asText(item.path("id").asText("Agenda")),
                        item.path("primary").asBoolean(false),
                        item.path("accessRole").asText(""),
                        item.path("backgroundColor").asText("#4285F4"),
                        item.path("timeZone").asText(assistente.getFusoHorario())
                ));
            }
        }
        return result;
    }

    /**
     * Cria uma sub-agenda secundária dedicada no Google Calendar para um profissional,
     * permitindo filtro individual na barra lateral ("Minhas agendas") e evitando bloqueio cruzado de horários.
     */
    public GoogleCalendarItemDTO criarCalendarioSecundario(
            Assistente assistente,
            String nomeProfissional,
            String especialidade,
            String corEventoGoogle) {
        if (nomeProfissional == null || nomeProfissional.isBlank()) {
            throw new BusinessException("Nome do profissional é obrigatório para criar uma agenda no Google Calendar.");
        }

        String accessToken = obterAccessTokenValido(assistente);
        ZoneId zoneId = resolverZoneId(assistente.getFusoHorario());

        String summary = (especialidade != null && !especialidade.isBlank())
                ? nomeProfissional.trim() + " — " + especialidade.trim()
                : nomeProfissional.trim();

        String descricao = "Agenda exclusiva de " + nomeProfissional.trim()
                + " gerenciada pelo AIFast"
                + (assistente.getNome() != null && !assistente.getNome().isBlank()
                ? " (" + assistente.getNome().trim() + ")"
                : "")
                + ".";

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("summary", summary);
        payload.put("description", descricao);
        payload.put("timeZone", zoneId.getId());

        JsonNode created = enviarJson(
                "POST",
                GOOGLE_CALENDAR_API_BASE + "/calendars",
                accessToken,
                payload,
                "Erro ao criar agenda dedicada no Google Calendar"
        );

        String calendarId = created.path("id").asText(null);
        if (calendarId == null || calendarId.isBlank()) {
            throw new BusinessException("Google Calendar não retornou o identificador da nova agenda criada.");
        }

        String hexCor = resolverHexCorEvento(corEventoGoogle);
        atualizarCorCalendarioListaInterno(accessToken, calendarId, hexCor);

        log.info("Sub-agenda dedicada '{}' criada no Google Calendar (id={}) para assistente {}.",
                summary, calendarId, assistente.getId());

        return new GoogleCalendarItemDTO(
                calendarId,
                created.path("summary").asText(summary),
                false,
                "owner",
                hexCor,
                created.path("timeZone").asText(zoneId.getId())
        );
    }

    /**
     * Atualiza a cor do marcador na barra lateral ("Minhas agendas") para uma sub-agenda dedicada.
     * Operação best-effort (não bloqueia a edição do profissional) e ignora a agenda principal.
     */
    public void atualizarCorCalendarioLista(Assistente assistente, String googleCalendarId, String corEventoGoogle) {
        if (assistente == null || !assistente.isGoogleConectado()) {
            return;
        }
        if (googleCalendarId == null || googleCalendarId.isBlank() || "primary".equalsIgnoreCase(googleCalendarId.trim())) {
            return;
        }
        if (assistente.getGoogleEmailConectado() != null
                && assistente.getGoogleEmailConectado().equalsIgnoreCase(googleCalendarId.trim())) {
            return;
        }
        try {
            String accessToken = obterAccessTokenValido(assistente);
            atualizarCorCalendarioListaInterno(accessToken, googleCalendarId.trim(), resolverHexCorEvento(corEventoGoogle));
        } catch (Exception e) {
            log.warn("Não foi possível atualizar cor da sub-agenda '{}' na lista do Google Calendar: {}",
                    googleCalendarId, e.getMessage());
        }
    }

    private void atualizarCorCalendarioListaInterno(String accessToken, String calendarId, String hexCor) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("backgroundColor", hexCor);
            body.put("foregroundColor", "#F6BF26".equalsIgnoreCase(hexCor) ? "#1d1d1d" : "#ffffff");
            body.put("selected", true);

            enviarJson(
                    "PATCH",
                    GOOGLE_CALENDAR_API_BASE + "/users/me/calendarList/" + encode(calendarId) + "?colorRgbFormat=true",
                    accessToken,
                    body,
                    "Erro ao aplicar cor na lista de agendas do Google Calendar"
            );
        } catch (Exception e) {
            log.warn("Sub-agenda '{}' criada/localizada, mas não foi possível aplicar cor {} na barra lateral: {}",
                    calendarId, hexCor, e.getMessage());
        }
    }

    private String resolverHexCorEvento(String corEventoGoogle) {
        if (corEventoGoogle == null) {
            return "#4285F4";
        }
        return EVENT_COLOR_HEX.getOrDefault(corEventoGoogle.trim(), "#4285F4");
    }

    public List<IntervaloOcupado> consultarIntervalosOcupados(
            Assistente assistente,
            String googleCalendarId,
            LocalDateTime inicio,
            LocalDateTime fim) {
        return consultarIntervalosOcupados(assistente, googleCalendarId, inicio, fim, null);
    }

    /**
     * Consulta eventos ocupados no Google Calendar via events.list com singleEvents=true,
     * expandindo eventos recorrentes, tratando eventos de dia inteiro e ignorando eventos cancelados/transparentes.
     */
    public List<IntervaloOcupado> consultarIntervalosOcupados(
            Assistente assistente,
            String googleCalendarId,
            LocalDateTime inicio,
            LocalDateTime fim,
            String ignorarGoogleEventId) {
        String accessToken = obterAccessTokenValido(assistente);
        ZoneId zoneId = resolverZoneId(assistente.getFusoHorario());
        String calendarId = encode((googleCalendarId != null && !googleCalendarId.isBlank()) ? googleCalendarId : "primary");
        String timeMin = encode(inicio.atZone(zoneId).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        String timeMax = encode(fim.atZone(zoneId).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));

        String url = GOOGLE_CALENDAR_API_BASE
                + "/calendars/" + calendarId + "/events"
                + "?singleEvents=true"
                + "&orderBy=startTime"
                + "&timeMin=" + timeMin
                + "&timeMax=" + timeMax;

        JsonNode root = enviarGetJson(url, accessToken, "Erro ao consultar eventos (events.list) no Google Calendar");

        List<IntervaloOcupado> ocupados = new ArrayList<>();
        JsonNode items = root.path("items");
        if (items.isArray()) {
            for (JsonNode event : items) {
                String eventId = event.path("id").asText("");
                if (ignorarGoogleEventId != null && !ignorarGoogleEventId.isBlank() && ignorarGoogleEventId.equals(eventId)) {
                    continue;
                }
                if ("cancelled".equalsIgnoreCase(event.path("status").asText(""))) {
                    continue;
                }
                if ("transparent".equalsIgnoreCase(event.path("transparency").asText(""))) {
                    continue;
                }

                JsonNode startNode = event.path("start");
                JsonNode endNode = event.path("end");

                LocalDateTime busyStart = parseGoogleEventDateTime(startNode, zoneId, false);
                LocalDateTime busyEnd = parseGoogleEventDateTime(endNode, zoneId, true);

                if (busyStart != null && busyEnd != null && busyEnd.isAfter(busyStart)) {
                    ocupados.add(new IntervaloOcupado(busyStart, busyEnd));
                }
            }
        }
        return ocupados;
    }

    private LocalDateTime parseGoogleEventDateTime(JsonNode dateNode, ZoneId zoneId, boolean isEnd) {
        if (dateNode == null || dateNode.isMissingNode()) {
            return null;
        }
        String dateTimeStr = dateNode.path("dateTime").asText(null);
        if (dateTimeStr != null && !dateTimeStr.isBlank()) {
            return OffsetDateTime.parse(dateTimeStr).atZoneSameInstant(zoneId).toLocalDateTime();
        }
        String dateStr = dateNode.path("date").asText(null);
        if (dateStr != null && !dateStr.isBlank()) {
            LocalDate date = LocalDate.parse(dateStr);
            return isEnd ? date.atStartOfDay() : date.atStartOfDay();
        }
        return null;
    }

    public String criarEvento(Assistente assistente, ProfissionalAgenda profissional, Agendamento agendamento) {
        String accessToken = obterAccessTokenValido(assistente);
        String calendarId = encode(profissional.getGoogleCalendarId());
        Map<String, Object> eventBody = montarPayloadEvento(assistente, profissional, agendamento);

        JsonNode response = enviarJson(
                "POST",
                GOOGLE_CALENDAR_API_BASE + "/calendars/" + calendarId + "/events",
                accessToken,
                eventBody,
                "Erro ao criar evento no Google Calendar"
        );

        String eventId = response.path("id").asText(null);
        if (eventId == null || eventId.isBlank()) {
            throw new BusinessException("Google Calendar não retornou o identificador do evento criado.");
        }
        return eventId;
    }

    public void atualizarEvento(Assistente assistente, ProfissionalAgenda profissional, Agendamento agendamento) {
        if (agendamento.getGoogleEventId() == null || agendamento.getGoogleEventId().isBlank()) {
            String novoId = criarEvento(assistente, profissional, agendamento);
            agendamento.setGoogleEventId(novoId);
            return;
        }
        String accessToken = obterAccessTokenValido(assistente);
        String calendarId = encode(profissional.getGoogleCalendarId());
        String eventId = encode(agendamento.getGoogleEventId());
        Map<String, Object> eventBody = montarPayloadEvento(assistente, profissional, agendamento);

        enviarJson(
                "PATCH",
                GOOGLE_CALENDAR_API_BASE + "/calendars/" + calendarId + "/events/" + eventId,
                accessToken,
                eventBody,
                "Erro ao reagendar evento no Google Calendar"
        );
    }

    public void cancelarEvento(Assistente assistente, ProfissionalAgenda profissional, String googleEventId) {
        if (googleEventId == null || googleEventId.isBlank()) {
            return;
        }
        String accessToken = obterAccessTokenValido(assistente);
        String calendarId = encode(profissional.getGoogleCalendarId());
        String eventId = encode(googleEventId);
        String url = GOOGLE_CALENDAR_API_BASE + "/calendars/" + calendarId + "/events/" + eventId;

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Authorization", "Bearer " + accessToken)
                    .timeout(Duration.ofSeconds(15))
                    .DELETE()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status >= 200 && status < 300) {
                return;
            }
            if (status == 404 || status == 410) {
                log.info("Evento Google Calendar {} já estava removido (HTTP {}).", googleEventId, status);
                return;
            }
            throw new BusinessException("Erro ao cancelar evento no Google Calendar (HTTP " + status + "): " + resumirErroGoogle(response.body()));
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("Falha de comunicação ao cancelar evento no Google Calendar: " + e.getMessage());
        }
    }

    // =========================================================================
    // Helpers internos
    // =========================================================================

    private Map<String, Object> montarPayloadEvento(Assistente assistente, ProfissionalAgenda profissional, Agendamento agendamento) {
        ZoneId zoneId = resolverZoneId(assistente.getFusoHorario());
        String startIso = agendamento.getDataHoraInicio().atZone(zoneId).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        String endIso = agendamento.getDataHoraFim().atZone(zoneId).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);

        StringBuilder descricao = new StringBuilder();
        descricao.append("Protocolo: ").append(agendamento.getProtocolo()).append("\n");
        descricao.append("Profissional: ").append(profissional.getNome());
        if (profissional.getEspecialidade() != null && !profissional.getEspecialidade().isBlank()) {
            descricao.append(" (").append(profissional.getEspecialidade()).append(")");
        }
        descricao.append("\n");
        descricao.append("Cliente: ").append(agendamento.getClienteNome()).append("\n");
        descricao.append("Telefone: ").append(agendamento.getClienteTelefone()).append("\n");
        if (agendamento.getClienteEmail() != null && !agendamento.getClienteEmail().isBlank()) {
            descricao.append("E-mail: ").append(agendamento.getClienteEmail()).append("\n");
        }
        if (agendamento.getObservacoes() != null && !agendamento.getObservacoes().isBlank()) {
            descricao.append("Observações: ").append(agendamento.getObservacoes()).append("\n");
        }
        descricao.append("Gerado via aifast.");

        String titulo = String.format("[%s] %s - %s",
                agendamento.getProtocolo(),
                profissional.getNome(),
                agendamento.getClienteNome());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("summary", titulo);
        body.put("description", descricao.toString());
        body.put("colorId", profissional.getCorEventoGoogle());
        body.put("start", Map.of("dateTime", startIso, "timeZone", zoneId.getId()));
        body.put("end", Map.of("dateTime", endIso, "timeZone", zoneId.getId()));

        Map<String, String> privateProps = new LinkedHashMap<>();
        privateProps.put("aifast_protocolo", agendamento.getProtocolo() != null ? agendamento.getProtocolo() : "");
        privateProps.put("cliente_telefone", agendamento.getClienteTelefone() != null ? agendamento.getClienteTelefone() : "");
        privateProps.put("profissional_id", profissional.getId() != null ? profissional.getId().toString() : "");
        body.put("extendedProperties", Map.of("private", privateProps));

        if (agendamento.getClienteEmail() != null && !agendamento.getClienteEmail().isBlank()) {
            body.put("attendees", List.of(Map.of(
                    "email", agendamento.getClienteEmail().trim(),
                    "displayName", agendamento.getClienteNome()
            )));
        }

        return body;
    }

    private JsonNode trocarCodigoPorTokens(String code) {
        String formBody = "code=" + encode(code)
                + "&client_id=" + encode(clientId)
                + "&client_secret=" + encode(clientSecret)
                + "&redirect_uri=" + encode(redirectUri)
                + "&grant_type=authorization_code";

        return enviarFormPost(GOOGLE_TOKEN_ENDPOINT, formBody, "Erro ao trocar código OAuth por tokens do Google");
    }

    private String buscarEmailUsuarioGoogle(String accessToken) {
        try {
            JsonNode userInfo = enviarGetJson(GOOGLE_USERINFO_ENDPOINT, accessToken, "Erro ao buscar e-mail da conta Google");
            String email = userInfo.path("email").asText(null);
            if (email != null && !email.isBlank()) {
                return email;
            }
        } catch (Exception e) {
            log.warn("Não foi possível consultar userinfo.email do Google; tentando calendário primary: {}", e.getMessage());
        }

        try {
            JsonNode primaryCal = enviarGetJson(GOOGLE_CALENDAR_API_BASE + "/calendars/primary", accessToken, "Erro ao ler calendário primário");
            return primaryCal.path("id").asText(null);
        } catch (Exception e) {
            log.warn("Não foi possível obter e-mail pelo calendário primário: {}", e.getMessage());
            return null;
        }
    }

    private JsonNode enviarFormPost(String url, String formBody, String errorContext) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .timeout(Duration.ofSeconds(15))
                    .POST(HttpRequest.BodyPublishers.ofString(formBody))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new BusinessException(errorContext + " (HTTP " + response.statusCode() + "): " + resumirErroGoogle(response.body()));
            }
            return objectMapper.readTree(response.body());
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(errorContext + ": " + e.getMessage());
        }
    }

    private JsonNode enviarGetJson(String url, String accessToken, String errorContext) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Accept", "application/json")
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new BusinessException(errorContext + " (HTTP " + response.statusCode() + "): " + resumirErroGoogle(response.body()));
            }
            return objectMapper.readTree(response.body());
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(errorContext + ": " + e.getMessage());
        }
    }

    private JsonNode enviarJson(String method, String url, String accessToken, Object bodyObj, String errorContext) {
        try {
            String jsonBody = objectMapper.writeValueAsString(bodyObj);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .timeout(Duration.ofSeconds(15))
                    .method(method, HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new BusinessException(errorContext + " (HTTP " + response.statusCode() + "): " + resumirErroGoogle(response.body()));
            }
            if (response.body() == null || response.body().isBlank()) {
                return objectMapper.createObjectNode();
            }
            return objectMapper.readTree(response.body());
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(errorContext + ": " + e.getMessage());
        }
    }

    private void validarCredenciaisOAuthConfiguradas() {
        if (clientId.isBlank() || clientSecret.isBlank() || redirectUri.isBlank()) {
            throw new BusinessException(
                    "Integração com Google Calendar não configurada no servidor. Defina GOOGLE_OAUTH_CLIENT_ID, GOOGLE_OAUTH_CLIENT_SECRET e GOOGLE_OAUTH_REDIRECT_URI."
            );
        }
    }

    private SecretKey getStateSigningKey() {
        if (stateSecret.isBlank()) {
            throw new IllegalStateException("Segredo de assinatura OAuth state não configurado.");
        }
        try {
            byte[] keyBytes = stateSecret.getBytes(StandardCharsets.UTF_8);
            if (keyBytes.length < 32) {
                keyBytes = MessageDigest.getInstance("SHA-256").digest(keyBytes);
            }
            return Keys.hmacShaKeyFor(keyBytes);
        } catch (Exception e) {
            throw new IllegalStateException("Erro ao derivar chave HMAC para OAuth state.", e);
        }
    }

    private String montarUrlRetornoFrontend(UUID assistenteId, boolean sucesso, String motivo) {
        String base = frontendUrl + "/dashboard/assistentes/" + assistenteId + "?aba=agenda&googleAuth=" + (sucesso ? "success" : "error");
        if (motivo != null && !motivo.isBlank()) {
            base += "&motivo=" + encode(motivo);
        }
        return base;
    }

    private String resumirErroGoogle(String body) {
        if (body == null || body.isBlank()) {
            return "sem detalhes";
        }
        try {
            JsonNode node = objectMapper.readTree(body);
            String msg = null;
            if (node.has("error_description")) {
                msg = node.path("error_description").asText();
            } else if (node.path("error").has("message")) {
                msg = node.path("error").path("message").asText();
            } else if (node.has("error")) {
                msg = node.path("error").asText();
            }
            if (msg != null) {
                if (msg.toLowerCase(Locale.ROOT).contains("insufficient authentication scopes")) {
                    return "Permissão do Google Agenda ausente no token conectado (insufficient authentication scopes). Desconecte e reconecte o Google Agenda no painel marcando a caixa de permissão de acesso às agendas.";
                }
                return msg;
            }
        } catch (Exception ignored) {
        }
        return body.length() > 220 ? body.substring(0, 220) + "..." : body;
    }

    public ZoneId resolverZoneId(String fusoHorario) {
        try {
            if (fusoHorario != null && !fusoHorario.isBlank()) {
                return ZoneId.of(fusoHorario.trim());
            }
        } catch (Exception ignored) {
        }
        return ZoneId.of("America/Sao_Paulo");
    }

    private String encode(String value) {
        return URLEncoder.encode(value != null ? value : "", StandardCharsets.UTF_8);
    }
}
