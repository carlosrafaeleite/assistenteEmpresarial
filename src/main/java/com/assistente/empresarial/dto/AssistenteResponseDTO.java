package com.assistente.empresarial.dto;

import com.assistente.empresarial.enuns.ModoIdentificacaoChat;
import jakarta.validation.constraints.NotBlank;

import java.time.LocalDateTime;
import java.util.UUID;

public class AssistenteResponseDTO {
	private UUID id;
	private String nome;
	private String descricao;
	private String promptSistema;
	private String corPrimaria;
	private String corSecundaria;
	private String avatarUrl;
	private String mensagemBoasVindas;
	private String tomVoz;
	private boolean ativo;
	private LocalDateTime createdAt;
	@NotBlank(message = "O slug é obrigatório")
	private String slug;
	private boolean protegidoPorSenha;
	private ModoIdentificacaoChat modoIdentificacao;
	private boolean agendaAtiva;
	private boolean catalogoAtivo;
	private String fusoHorario;
	private boolean googleConectado;
	private String googleEmailConectado;
	private LocalDateTime googleTokenExpiraEm;
	private String whatsappTransbordo;
	private boolean whatsappAtivo;
	private String telegramChatId;
	private boolean telegramAtivo;
	private boolean telegramBotConfigurado;
	private String chatwootUrl;
	private String chatwootAccountId;
	private String chatwootInboxId;
	private String chatwootTeamId;
	private boolean chatwootAtivo;
	private boolean chatwootTokenConfigurado;
	private String chatwootWebhookUrl;
	private boolean widgetAtivo = true;
	private boolean whatsappTransbordoAtivo;
	private boolean whatsappIaDiretaAtivo;
	private String whatsappMensagemTransbordo;
	private Integer whatsappDebounceSegundos;
	private String whatsappTransbordoTeamId;
	private String chatwootAgentBotUrl;
	private boolean chatwootConectadoEfetivo;
	private String chatwootOrigemConexao;
	private String chatwootInboxIdEfetivo;
	private String chatwootTeamIdEfetivo;

	public AssistenteResponseDTO() {}

	public UUID getId() {
		return id;
	}

	public void setId(UUID id) {
		this.id = id;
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


	public @NotBlank(message = "O slug é obrigatório") String getSlug() {
		return slug;
	}

	public void setSlug(@NotBlank(message = "O slug é obrigatório") String slug) {
		this.slug = slug;
	}

	public boolean isProtegidoPorSenha() {
		return protegidoPorSenha;
	}

	public void setProtegidoPorSenha(boolean protegidoPorSenha) {
		this.protegidoPorSenha = protegidoPorSenha;
	}

	public ModoIdentificacaoChat getModoIdentificacao() {
		return modoIdentificacao;
	}

	public void setModoIdentificacao(ModoIdentificacaoChat modoIdentificacao) {
		this.modoIdentificacao = modoIdentificacao;
	}

	public boolean isAgendaAtiva() {
		return agendaAtiva;
	}

	public void setAgendaAtiva(boolean agendaAtiva) {
		this.agendaAtiva = agendaAtiva;
	}

	public boolean isCatalogoAtivo() {
		return catalogoAtivo;
	}

	public void setCatalogoAtivo(boolean catalogoAtivo) {
		this.catalogoAtivo = catalogoAtivo;
	}

	public String getFusoHorario() {
		return fusoHorario;
	}

	public void setFusoHorario(String fusoHorario) {
		this.fusoHorario = fusoHorario;
	}

	public boolean isGoogleConectado() {
		return googleConectado;
	}

	public void setGoogleConectado(boolean googleConectado) {
		this.googleConectado = googleConectado;
	}

	public String getGoogleEmailConectado() {
		return googleEmailConectado;
	}

	public void setGoogleEmailConectado(String googleEmailConectado) {
		this.googleEmailConectado = googleEmailConectado;
	}

	public LocalDateTime getGoogleTokenExpiraEm() {
		return googleTokenExpiraEm;
	}

	public void setGoogleTokenExpiraEm(LocalDateTime googleTokenExpiraEm) {
		this.googleTokenExpiraEm = googleTokenExpiraEm;
	}

	public String getWhatsappTransbordo() {
		return whatsappTransbordo;
	}

	public void setWhatsappTransbordo(String whatsappTransbordo) {
		this.whatsappTransbordo = whatsappTransbordo;
	}

	public boolean isWhatsappAtivo() {
		return whatsappAtivo;
	}

	public void setWhatsappAtivo(boolean whatsappAtivo) {
		this.whatsappAtivo = whatsappAtivo;
	}

	public String getTelegramChatId() {
		return telegramChatId;
	}

	public void setTelegramChatId(String telegramChatId) {
		this.telegramChatId = telegramChatId;
	}

	public boolean isTelegramAtivo() {
		return telegramAtivo;
	}

	public void setTelegramAtivo(boolean telegramAtivo) {
		this.telegramAtivo = telegramAtivo;
	}

	public boolean isTelegramBotConfigurado() {
		return telegramBotConfigurado;
	}

	public void setTelegramBotConfigurado(boolean telegramBotConfigurado) {
		this.telegramBotConfigurado = telegramBotConfigurado;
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

	public String getChatwootTeamId() {
		return chatwootTeamId;
	}

	public void setChatwootTeamId(String chatwootTeamId) {
		this.chatwootTeamId = chatwootTeamId;
	}

	public boolean isChatwootAtivo() {
		return chatwootAtivo;
	}

	public void setChatwootAtivo(boolean chatwootAtivo) {
		this.chatwootAtivo = chatwootAtivo;
	}

	public boolean isChatwootTokenConfigurado() {
		return chatwootTokenConfigurado;
	}

	public void setChatwootTokenConfigurado(boolean chatwootTokenConfigurado) {
		this.chatwootTokenConfigurado = chatwootTokenConfigurado;
	}

	public String getChatwootWebhookUrl() {
		return chatwootWebhookUrl;
	}

	public void setChatwootWebhookUrl(String chatwootWebhookUrl) {
		this.chatwootWebhookUrl = chatwootWebhookUrl;
	}

	public boolean isWidgetAtivo() {
		return widgetAtivo;
	}

	public void setWidgetAtivo(boolean widgetAtivo) {
		this.widgetAtivo = widgetAtivo;
	}

	public boolean isWhatsappTransbordoAtivo() {
		return whatsappTransbordoAtivo;
	}

	public void setWhatsappTransbordoAtivo(boolean whatsappTransbordoAtivo) {
		this.whatsappTransbordoAtivo = whatsappTransbordoAtivo;
	}

	public boolean isWhatsappIaDiretaAtivo() {
		return whatsappIaDiretaAtivo;
	}

	public void setWhatsappIaDiretaAtivo(boolean whatsappIaDiretaAtivo) {
		this.whatsappIaDiretaAtivo = whatsappIaDiretaAtivo;
	}

	public String getWhatsappMensagemTransbordo() {
		return whatsappMensagemTransbordo;
	}

	public void setWhatsappMensagemTransbordo(String whatsappMensagemTransbordo) {
		this.whatsappMensagemTransbordo = whatsappMensagemTransbordo;
	}

	public Integer getWhatsappDebounceSegundos() {
		return whatsappDebounceSegundos;
	}

	public void setWhatsappDebounceSegundos(Integer whatsappDebounceSegundos) {
		this.whatsappDebounceSegundos = whatsappDebounceSegundos;
	}

	public String getWhatsappTransbordoTeamId() {
		return whatsappTransbordoTeamId;
	}

	public void setWhatsappTransbordoTeamId(String whatsappTransbordoTeamId) {
		this.whatsappTransbordoTeamId = whatsappTransbordoTeamId;
	}

	public String getChatwootAgentBotUrl() {
		return chatwootAgentBotUrl;
	}

	public void setChatwootAgentBotUrl(String chatwootAgentBotUrl) {
		this.chatwootAgentBotUrl = chatwootAgentBotUrl;
	}

	public boolean isChatwootConectadoEfetivo() {
		return chatwootConectadoEfetivo;
	}

	public void setChatwootConectadoEfetivo(boolean chatwootConectadoEfetivo) {
		this.chatwootConectadoEfetivo = chatwootConectadoEfetivo;
	}

	public String getChatwootOrigemConexao() {
		return chatwootOrigemConexao;
	}

	public void setChatwootOrigemConexao(String chatwootOrigemConexao) {
		this.chatwootOrigemConexao = chatwootOrigemConexao;
	}

	public String getChatwootInboxIdEfetivo() {
		return chatwootInboxIdEfetivo;
	}

	public void setChatwootInboxIdEfetivo(String chatwootInboxIdEfetivo) {
		this.chatwootInboxIdEfetivo = chatwootInboxIdEfetivo;
	}

	public String getChatwootTeamIdEfetivo() {
		return chatwootTeamIdEfetivo;
	}

	public void setChatwootTeamIdEfetivo(String chatwootTeamIdEfetivo) {
		this.chatwootTeamIdEfetivo = chatwootTeamIdEfetivo;
	}
}