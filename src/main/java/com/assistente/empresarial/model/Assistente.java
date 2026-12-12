package com.assistente.empresarial.model;

import com.assistente.empresarial.enuns.ModoIdentificacaoChat;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(
	name = "assistente",
	uniqueConstraints = @UniqueConstraint(name = "uk_assistente_empresa_slug", columnNames = {"empresa_id", "slug"})
)
public class Assistente {

	@Id
	@GeneratedValue(strategy = GenerationType.AUTO)
	private UUID id;

	@Column(name = "empresa_id", nullable = false)
	private UUID empresaId;

	@Column(nullable = false)
	private String nome;

	@Column(columnDefinition = "TEXT")
	private String descricao;

	@Column(name = "prompt_sistema", columnDefinition = "TEXT")
	private String promptSistema;

	@Column(name = "cor_primaria")
	private String corPrimaria = "#2563EB";

	@Column(name = "cor_secundaria")
	private String corSecundaria = "#1E40AF";

	@Column(name = "avatar_url")
	private String avatarUrl;

	@Column(name = "mensagem_boas_vindas", columnDefinition = "TEXT")
	private String mensagemBoasVindas = "Olá! Como posso ajudar você hoje?";

	@Column(name = "tom_voz")
	private String tomVoz = "AMIGAVEL"; // AMIGAVEL, FORMAL, TECNICO

	@Column(nullable = false)
	private boolean ativo = true;

	@Column(name = "created_at", updatable = false)
	private LocalDateTime createdAt = LocalDateTime.now();

	@Column(name = "updated_at")
	private LocalDateTime updatedAt = LocalDateTime.now();

	@Column(nullable = false)
	private String slug;

	@Column(name = "senha")
	private String senha;

	@Enumerated(EnumType.STRING)
	@Column(name = "modo_identificacao", length = 40, columnDefinition = "varchar(40) default 'NOME_CONTATO_OPCIONAL'")
	private ModoIdentificacaoChat modoIdentificacao = ModoIdentificacaoChat.NOME_CONTATO_OPCIONAL;

	@Column(name = "agenda_ativa", nullable = false, columnDefinition = "boolean default false")
	private Boolean agendaAtiva = false;

	@Column(name = "catalogo_ativa", nullable = false, columnDefinition = "boolean default false")
	private Boolean catalogoAtivo = false;

	@Column(name = "fuso_horario", length = 64, columnDefinition = "varchar(64) default 'America/Sao_Paulo'")
	private String fusoHorario = "America/Sao_Paulo";

	@Column(name = "google_access_token", columnDefinition = "TEXT")
	private String googleAccessToken;

	@Column(name = "google_refresh_token", columnDefinition = "TEXT")
	private String googleRefreshToken;

	@Column(name = "google_token_expira_em")
	private LocalDateTime googleTokenExpiraEm;

	@Column(name = "google_email_conectado", length = 255)
	private String googleEmailConectado;

	// Canais & Transbordo individuais por assistente (prevalecem sobre a configuração geral da empresa)
	@Column(name = "whatsapp_transbordo", length = 30)
	private String whatsappTransbordo;

	@Column(name = "whatsapp_ativo", nullable = false, columnDefinition = "boolean default false")
	private Boolean whatsappAtivo = false;

	@Column(name = "telegram_bot_token", length = 255)
	private String telegramBotToken;

	@Column(name = "telegram_chat_id", length = 100)
	private String telegramChatId;

	@Column(name = "telegram_ativo", nullable = false, columnDefinition = "boolean default false")
	private Boolean telegramAtivo = false;

	@Column(name = "chatwoot_url", length = 500)
	private String chatwootUrl;

	@Column(name = "chatwoot_account_id", length = 50)
	private String chatwootAccountId;

	@Column(name = "chatwoot_inbox_id", length = 50)
	private String chatwootInboxId;

	@Column(name = "chatwoot_api_token", length = 255)
	private String chatwootApiToken;

	@Column(name = "chatwoot_team_id", length = 50)
	private String chatwootTeamId;

	@Column(name = "chatwoot_webhook_secret", length = 120)
	private String chatwootWebhookSecret;

	@Column(name = "chatwoot_ativo", nullable = false, columnDefinition = "boolean default false")
	private Boolean chatwootAtivo = false;

	// Separação de Canais: Widget no Site vs IA Direto no WhatsApp (via Chatwoot Agent Bot)
	@Column(name = "widget_ativo", nullable = false, columnDefinition = "boolean default true")
	private Boolean widgetAtivo = true;

	@Column(name = "whatsapp_ia_direta_ativo", nullable = false, columnDefinition = "boolean default false")
	private Boolean whatsappIaDiretaAtivo = false;

	@Column(name = "whatsapp_mensagem_transbordo", length = 500)
	private String whatsappMensagemTransbordo;

	@Column(name = "whatsapp_debounce_segundos", nullable = false, columnDefinition = "integer default 4")
	private Integer whatsappDebounceSegundos = 4;

	@Column(name = "whatsapp_transbordo_team_id", length = 50)
	private String whatsappTransbordoTeamId;

	public Assistente() {
	}

	public UUID getId() {
		return id;
	}

	public void setId(UUID id) {
		this.id = id;
	}

	public UUID getEmpresaId() {
		return empresaId;
	}

	public void setEmpresaId(UUID empresaId) {
		this.empresaId = empresaId;
	}

	public String getNome() {
		return nome;
	}

	public void setNome(String nome) {
		this.nome = nome;
	}

	public String getDescricao() {
		return descricao;
	}

	public void setDescricao(String descricao) {
		this.descricao = descricao;
	}

	public String getPromptSistema() {
		return promptSistema;
	}

	public void setPromptSistema(String promptSistema) {
		this.promptSistema = promptSistema;
	}

	public String getCorPrimaria() {
		return corPrimaria;
	}

	public void setCorPrimaria(String corPrimaria) {
		this.corPrimaria = corPrimaria;
	}

	public String getCorSecundaria() {
		return corSecundaria;
	}

	public void setCorSecundaria(String corSecundaria) {
		this.corSecundaria = corSecundaria;
	}

	public String getAvatarUrl() {
		return avatarUrl;
	}

	public void setAvatarUrl(String avatarUrl) {
		this.avatarUrl = avatarUrl;
	}

	public String getMensagemBoasVindas() {
		return mensagemBoasVindas;
	}

	public void setMensagemBoasVindas(String mensagemBoasVindas) {
		this.mensagemBoasVindas = mensagemBoasVindas;
	}

	public String getTomVoz() {
		return tomVoz;
	}

	public void setTomVoz(String tomVoz) {
		this.tomVoz = tomVoz;
	}

	public boolean isAtivo() {
		return ativo;
	}

	public void setAtivo(boolean ativo) {
		this.ativo = ativo;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(LocalDateTime createdAt) {
		this.createdAt = createdAt;
	}

	public LocalDateTime getUpdatedAt() {
		return updatedAt;
	}

	public void setUpdatedAt(LocalDateTime updatedAt) {
		this.updatedAt = updatedAt;
	}

	public String getSlug() {
		return slug;
	}

	public void setSlug(String slug) {
		this.slug = slug;
	}

	public String getSenha() {
		return senha;
	}

	public void setSenha(String senha) {
		this.senha = senha;
	}

	public boolean temSenha() {
		return senha != null && !senha.trim().isEmpty();
	}

	public ModoIdentificacaoChat getModoIdentificacao() {
		return modoIdentificacao != null ? modoIdentificacao : ModoIdentificacaoChat.NOME_CONTATO_OPCIONAL;
	}

	public void setModoIdentificacao(ModoIdentificacaoChat modoIdentificacao) {
		this.modoIdentificacao = modoIdentificacao != null ? modoIdentificacao : ModoIdentificacaoChat.NOME_CONTATO_OPCIONAL;
	}

	public boolean isAgendaAtiva() {
		return Boolean.TRUE.equals(agendaAtiva);
	}

	public Boolean getAgendaAtiva() {
		return Boolean.TRUE.equals(agendaAtiva);
	}

	public void setAgendaAtiva(Boolean agendaAtiva) {
		this.agendaAtiva = Boolean.TRUE.equals(agendaAtiva);
	}

	public boolean isCatalogoAtivo() {
		return Boolean.TRUE.equals(catalogoAtivo);
	}

	public Boolean getCatalogoAtivo() {
		return Boolean.TRUE.equals(catalogoAtivo);
	}

	public void setCatalogoAtivo(Boolean catalogoAtivo) {
		this.catalogoAtivo = Boolean.TRUE.equals(catalogoAtivo);
	}

	public String getFusoHorario() {
		return (fusoHorario != null && !fusoHorario.isBlank()) ? fusoHorario : "America/Sao_Paulo";
	}

	public void setFusoHorario(String fusoHorario) {
		this.fusoHorario = (fusoHorario != null && !fusoHorario.isBlank()) ? fusoHorario.trim() : "America/Sao_Paulo";
	}

	public String getGoogleAccessToken() {
		return googleAccessToken;
	}

	public void setGoogleAccessToken(String googleAccessToken) {
		this.googleAccessToken = googleAccessToken;
	}

	public String getGoogleRefreshToken() {
		return googleRefreshToken;
	}

	public void setGoogleRefreshToken(String googleRefreshToken) {
		this.googleRefreshToken = googleRefreshToken;
	}

	public LocalDateTime getGoogleTokenExpiraEm() {
		return googleTokenExpiraEm;
	}

	public void setGoogleTokenExpiraEm(LocalDateTime googleTokenExpiraEm) {
		this.googleTokenExpiraEm = googleTokenExpiraEm;
	}

	public String getGoogleEmailConectado() {
		return googleEmailConectado;
	}

	public void setGoogleEmailConectado(String googleEmailConectado) {
		this.googleEmailConectado = googleEmailConectado;
	}

	public boolean isGoogleConectado() {
		return (googleRefreshToken != null && !googleRefreshToken.isBlank())
				|| (googleAccessToken != null && !googleAccessToken.isBlank());
	}

	public String getWhatsappTransbordo() {
		return whatsappTransbordo;
	}

	public void setWhatsappTransbordo(String whatsappTransbordo) {
		this.whatsappTransbordo = whatsappTransbordo;
	}

	public boolean isWhatsappAtivo() {
		return Boolean.TRUE.equals(whatsappAtivo);
	}

	public void setWhatsappAtivo(boolean whatsappAtivo) {
		this.whatsappAtivo = whatsappAtivo;
	}

	public boolean hasWhatsappConfigurado() {
		return whatsappTransbordo != null && !whatsappTransbordo.isBlank();
	}

	public boolean isWhatsappProntoParaTransbordo() {
		return isWhatsappAtivo() && hasWhatsappConfigurado();
	}

	public String getTelegramBotToken() {
		return telegramBotToken;
	}

	public void setTelegramBotToken(String telegramBotToken) {
		this.telegramBotToken = telegramBotToken;
	}

	public String getTelegramChatId() {
		return telegramChatId;
	}

	public void setTelegramChatId(String telegramChatId) {
		this.telegramChatId = telegramChatId;
	}

	public boolean isTelegramAtivo() {
		return Boolean.TRUE.equals(telegramAtivo);
	}

	public void setTelegramAtivo(boolean telegramAtivo) {
		this.telegramAtivo = telegramAtivo;
	}

	public boolean hasTelegramConfigurado() {
		return telegramBotToken != null && !telegramBotToken.isBlank()
				&& telegramChatId != null && !telegramChatId.isBlank();
	}

	public boolean isTelegramProntoParaNotificar() {
		return isTelegramAtivo() && hasTelegramConfigurado();
	}

	public String getChatwootUrl() {
		return chatwootUrl;
	}

	public void setChatwootUrl(String chatwootUrl) {
		this.chatwootUrl = chatwootUrl;
	}

	public String getChatwootAccountId() {
		return chatwootAccountId;
	}

	public void setChatwootAccountId(String chatwootAccountId) {
		this.chatwootAccountId = chatwootAccountId;
	}

	public String getChatwootInboxId() {
		return chatwootInboxId;
	}

	public void setChatwootInboxId(String chatwootInboxId) {
		this.chatwootInboxId = chatwootInboxId;
	}

	public String getChatwootApiToken() {
		return chatwootApiToken;
	}

	public void setChatwootApiToken(String chatwootApiToken) {
		this.chatwootApiToken = chatwootApiToken;
	}

	public String getChatwootTeamId() {
		return chatwootTeamId;
	}

	public void setChatwootTeamId(String chatwootTeamId) {
		this.chatwootTeamId = chatwootTeamId;
	}

	public String getChatwootWebhookSecret() {
		return chatwootWebhookSecret;
	}

	public void setChatwootWebhookSecret(String chatwootWebhookSecret) {
		this.chatwootWebhookSecret = chatwootWebhookSecret;
	}

	public boolean isChatwootAtivo() {
		return Boolean.TRUE.equals(chatwootAtivo);
	}

	public void setChatwootAtivo(boolean chatwootAtivo) {
		this.chatwootAtivo = chatwootAtivo;
	}

	public boolean hasChatwootConfigurado() {
		return chatwootUrl != null && !chatwootUrl.isBlank()
				&& chatwootAccountId != null && !chatwootAccountId.isBlank()
				&& chatwootApiToken != null && !chatwootApiToken.isBlank();
	}

	public boolean isChatwootPronto() {
		return isChatwootAtivo() && hasChatwootConfigurado();
	}

	public boolean isWidgetAtivo() {
		return !Boolean.FALSE.equals(widgetAtivo);
	}

	public Boolean getWidgetAtivo() {
		return isWidgetAtivo();
	}

	public void setWidgetAtivo(Boolean widgetAtivo) {
		this.widgetAtivo = !Boolean.FALSE.equals(widgetAtivo);
	}

	public boolean isWhatsappTransbordoAtivo() {
		return isWhatsappAtivo();
	}

	public boolean isWhatsappIaDiretaAtivo() {
		return Boolean.TRUE.equals(whatsappIaDiretaAtivo);
	}

	public Boolean getWhatsappIaDiretaAtivo() {
		return isWhatsappIaDiretaAtivo();
	}

	public void setWhatsappIaDiretaAtivo(Boolean whatsappIaDiretaAtivo) {
		this.whatsappIaDiretaAtivo = Boolean.TRUE.equals(whatsappIaDiretaAtivo);
	}

	public String getWhatsappMensagemTransbordo() {
		return whatsappMensagemTransbordo;
	}

	public void setWhatsappMensagemTransbordo(String whatsappMensagemTransbordo) {
		this.whatsappMensagemTransbordo = whatsappMensagemTransbordo;
	}

	public Integer getWhatsappDebounceSegundos() {
		return whatsappDebounceSegundos != null ? whatsappDebounceSegundos : 4;
	}

	public int getWhatsappDebounceSegundosEfetivo() {
		int v = getWhatsappDebounceSegundos();
		return Math.max(0, Math.min(15, v));
	}

	public void setWhatsappDebounceSegundos(Integer whatsappDebounceSegundos) {
		if (whatsappDebounceSegundos == null) {
			this.whatsappDebounceSegundos = 4;
		} else {
			this.whatsappDebounceSegundos = Math.max(0, Math.min(15, whatsappDebounceSegundos));
		}
	}

	public String getWhatsappTransbordoTeamId() {
		return whatsappTransbordoTeamId;
	}

	public void setWhatsappTransbordoTeamId(String whatsappTransbordoTeamId) {
		this.whatsappTransbordoTeamId = whatsappTransbordoTeamId;
	}
}