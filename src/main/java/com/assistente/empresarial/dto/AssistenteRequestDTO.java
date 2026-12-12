package com.assistente.empresarial.dto;

import com.assistente.empresarial.enuns.ModoIdentificacaoChat;
import jakarta.validation.constraints.NotBlank;

public class AssistenteRequestDTO {

	@NotBlank(message = "O nome do assistente é obrigatório.")
	private String nome;

	private String descricao;

	private String promptSistema;

	private String corPrimaria = "#2563EB";

	private String corSecundaria = "#1E40AF";

	private String avatarUrl;

	private String mensagemBoasVindas = "Olá! Como posso ajudar você hoje?";

	private String tomVoz = "AMIGAVEL";

	private boolean ativo = true;

	@NotBlank(message = "O slug é obrigatório")
	private String slug;

	private String senha;

	private ModoIdentificacaoChat modoIdentificacao;

	private Boolean agendaAtiva;

	private Boolean catalogoAtivo;

	private String fusoHorario;

	private Boolean widgetAtivo;

	private Boolean whatsappIaDiretaAtivo;

	private String whatsappMensagemTransbordo;

	private Integer whatsappDebounceSegundos;

	private String whatsappTransbordoTeamId;

	public AssistenteRequestDTO() {}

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

	public @NotBlank(message = "O slug é obrigatório") String getSlug() {
		return slug;
	}

	public void setSlug(@NotBlank(message = "O slug é obrigatório") String slug) {
		this.slug = slug;
	}

	public String getSenha() {
		return senha;
	}

	public void setSenha(String senha) {
		this.senha = senha;
	}

	public ModoIdentificacaoChat getModoIdentificacao() {
		return modoIdentificacao;
	}

	public void setModoIdentificacao(ModoIdentificacaoChat modoIdentificacao) {
		this.modoIdentificacao = modoIdentificacao;
	}

	public Boolean getAgendaAtiva() {
		return agendaAtiva;
	}

	public void setAgendaAtiva(Boolean agendaAtiva) {
		this.agendaAtiva = agendaAtiva;
	}

	public Boolean getCatalogoAtivo() {
		return catalogoAtivo;
	}

	public void setCatalogoAtivo(Boolean catalogoAtivo) {
		this.catalogoAtivo = catalogoAtivo;
	}

	public String getFusoHorario() {
		return fusoHorario;
	}

	public void setFusoHorario(String fusoHorario) {
		this.fusoHorario = fusoHorario;
	}

	public Boolean getWidgetAtivo() {
		return widgetAtivo;
	}

	public void setWidgetAtivo(Boolean widgetAtivo) {
		this.widgetAtivo = widgetAtivo;
	}

	public Boolean getWhatsappIaDiretaAtivo() {
		return whatsappIaDiretaAtivo;
	}

	public void setWhatsappIaDiretaAtivo(Boolean whatsappIaDiretaAtivo) {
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
}