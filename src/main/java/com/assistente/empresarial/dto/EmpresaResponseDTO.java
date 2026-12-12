package com.assistente.empresarial.dto;

import com.assistente.empresarial.enuns.PlanoEmpresa;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class EmpresaResponseDTO {
	private UUID id;
	private String nome;
	private String razaoSocial;
	private String slug;
	private String email;
	private boolean status;
	private LocalDateTime createdAt;
	private String nomeBot;
	private PlanoEmpresa plano;
	private String planoNome;
	private BigDecimal precoMensalBrl;
	private long interacoesDisponiveis;
	private long interacoesConsumidasCiclo;
	private long interacoesConsumidasTotal;
	private long limiteInteracoesMensal;
	private LocalDateTime cicloRenovaEm;
	private boolean planoVencido;
	private boolean avisoVencimentoProximo;
	private Long diasParaVencimento;
	private String statusVencimento;
	private String mensagemVencimento;
	private int limiteAssistentes;
	private long creditosTokens;
	private long tokensConsumidos;
	private int maxArquivos;
	private long limiteArmazenamentoBytes;
	private String dominiosPermitidos;
	private String telegramChatId;
	private boolean telegramBotConfigurado;
	private boolean telegramAtivo;
	private String whatsappTransbordo;
	private boolean whatsappAtivo;
	private String chatwootUrl;
	private String chatwootAccountId;
	private String chatwootInboxId;
	private String chatwootTeamId;
	private boolean chatwootTokenConfigurado;
	private boolean chatwootAtivo;
	private String chatwootWebhookSecret;
	private String chatwootWebhookUrl;
	private boolean saasOwner;
	private String usuarioPerfil;
	private String usuarioNome;
	private String usuarioEmail;
	private List<String> permissoes = new ArrayList<>();
	private boolean acessoTodosAssistentes = true;
	private List<UUID> assistentesPermitidos = new ArrayList<>();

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

	public String getRazaoSocial() {
		return razaoSocial;
	}

	public void setRazaoSocial(String razaoSocial) {
		this.razaoSocial = razaoSocial;
	}

	public String getSlug() {
		return slug;
	}

	public void setSlug(String slug) {
		this.slug = slug;
	}

	public String getEmail() {
		return email;
	}

	public void setEmail(String email) {
		this.email = email;
	}

	public boolean isStatus() {
		return status;
	}

	public void setStatus(boolean status) {
		this.status = status;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(LocalDateTime createdAt) {
		this.createdAt = createdAt;
	}

	public String getNomeBot() {
		return nomeBot;
	}

	public void setNomeBot(String nomeBot) {
		this.nomeBot = nomeBot;
	}

	public PlanoEmpresa getPlano() {
		return plano;
	}

	public void setPlano(PlanoEmpresa plano) {
		this.plano = plano;
	}

	public long getCreditosTokens() {
		return creditosTokens;
	}

	public void setCreditosTokens(long creditosTokens) {
		this.creditosTokens = creditosTokens;
	}

	public long getTokensConsumidos() {
		return tokensConsumidos;
	}

	public void setTokensConsumidos(long tokensConsumidos) {
		this.tokensConsumidos = tokensConsumidos;
	}

	public int getMaxArquivos() {
		return maxArquivos;
	}

	public void setMaxArquivos(int maxArquivos) {
		this.maxArquivos = maxArquivos;
	}

	public long getLimiteArmazenamentoBytes() {
		return limiteArmazenamentoBytes;
	}

	public void setLimiteArmazenamentoBytes(long limiteArmazenamentoBytes) {
		this.limiteArmazenamentoBytes = limiteArmazenamentoBytes;
	}

	public String getDominiosPermitidos() {
		return dominiosPermitidos;
	}

	public void setDominiosPermitidos(String dominiosPermitidos) {
		this.dominiosPermitidos = dominiosPermitidos;
	}

	public String getTelegramChatId() {
		return telegramChatId;
	}

	public void setTelegramChatId(String telegramChatId) {
		this.telegramChatId = telegramChatId;
	}

	public boolean isTelegramBotConfigurado() {
		return telegramBotConfigurado;
	}

	public void setTelegramBotConfigurado(boolean telegramBotConfigurado) {
		this.telegramBotConfigurado = telegramBotConfigurado;
	}

	public boolean isTelegramAtivo() {
		return telegramAtivo;
	}

	public void setTelegramAtivo(boolean telegramAtivo) {
		this.telegramAtivo = telegramAtivo;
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

	public boolean isChatwootTokenConfigurado() {
		return chatwootTokenConfigurado;
	}

	public void setChatwootTokenConfigurado(boolean chatwootTokenConfigurado) {
		this.chatwootTokenConfigurado = chatwootTokenConfigurado;
	}

	public boolean isChatwootAtivo() {
		return chatwootAtivo;
	}

	public void setChatwootAtivo(boolean chatwootAtivo) {
		this.chatwootAtivo = chatwootAtivo;
	}

	public String getChatwootWebhookSecret() {
		return chatwootWebhookSecret;
	}

	public void setChatwootWebhookSecret(String chatwootWebhookSecret) {
		this.chatwootWebhookSecret = chatwootWebhookSecret;
	}

	public String getChatwootWebhookUrl() {
		return chatwootWebhookUrl;
	}

	public void setChatwootWebhookUrl(String chatwootWebhookUrl) {
		this.chatwootWebhookUrl = chatwootWebhookUrl;
	}

	public boolean isSaasOwner() {
		return saasOwner;
	}

	public void setSaasOwner(boolean saasOwner) {
		this.saasOwner = saasOwner;
	}

	public String getPlanoNome() {
		return planoNome;
	}

	public void setPlanoNome(String planoNome) {
		this.planoNome = planoNome;
	}

	public BigDecimal getPrecoMensalBrl() {
		return precoMensalBrl;
	}

	public void setPrecoMensalBrl(BigDecimal precoMensalBrl) {
		this.precoMensalBrl = precoMensalBrl;
	}

	public long getInteracoesDisponiveis() {
		return interacoesDisponiveis;
	}

	public void setInteracoesDisponiveis(long interacoesDisponiveis) {
		this.interacoesDisponiveis = interacoesDisponiveis;
	}

	public long getInteracoesConsumidasCiclo() {
		return interacoesConsumidasCiclo;
	}

	public void setInteracoesConsumidasCiclo(long interacoesConsumidasCiclo) {
		this.interacoesConsumidasCiclo = interacoesConsumidasCiclo;
	}

	public long getInteracoesConsumidasTotal() {
		return interacoesConsumidasTotal;
	}

	public void setInteracoesConsumidasTotal(long interacoesConsumidasTotal) {
		this.interacoesConsumidasTotal = interacoesConsumidasTotal;
	}

	public long getLimiteInteracoesMensal() {
		return limiteInteracoesMensal;
	}

	public void setLimiteInteracoesMensal(long limiteInteracoesMensal) {
		this.limiteInteracoesMensal = limiteInteracoesMensal;
	}

	public LocalDateTime getCicloRenovaEm() {
		return cicloRenovaEm;
	}

	public void setCicloRenovaEm(LocalDateTime cicloRenovaEm) {
		this.cicloRenovaEm = cicloRenovaEm;
	}

	public int getLimiteAssistentes() {
		return limiteAssistentes;
	}

	public void setLimiteAssistentes(int limiteAssistentes) {
		this.limiteAssistentes = limiteAssistentes;
	}

	public boolean isPlanoVencido() {
		return planoVencido;
	}

	public void setPlanoVencido(boolean planoVencido) {
		this.planoVencido = planoVencido;
	}

	public boolean isAvisoVencimentoProximo() {
		return avisoVencimentoProximo;
	}

	public void setAvisoVencimentoProximo(boolean avisoVencimentoProximo) {
		this.avisoVencimentoProximo = avisoVencimentoProximo;
	}

	public Long getDiasParaVencimento() {
		return diasParaVencimento;
	}

	public void setDiasParaVencimento(Long diasParaVencimento) {
		this.diasParaVencimento = diasParaVencimento;
	}

	public String getStatusVencimento() {
		return statusVencimento;
	}

	public void setStatusVencimento(String statusVencimento) {
		this.statusVencimento = statusVencimento;
	}

	public String getMensagemVencimento() {
		return mensagemVencimento;
	}

	public void setMensagemVencimento(String mensagemVencimento) {
		this.mensagemVencimento = mensagemVencimento;
	}

	public String getUsuarioPerfil() {
		return usuarioPerfil;
	}

	public void setUsuarioPerfil(String usuarioPerfil) {
		this.usuarioPerfil = usuarioPerfil;
	}

	public String getUsuarioNome() {
		return usuarioNome;
	}

	public void setUsuarioNome(String usuarioNome) {
		this.usuarioNome = usuarioNome;
	}

	public String getUsuarioEmail() {
		return usuarioEmail;
	}

	public void setUsuarioEmail(String usuarioEmail) {
		this.usuarioEmail = usuarioEmail;
	}

	public List<String> getPermissoes() {
		return permissoes;
	}

	public void setPermissoes(List<String> permissoes) {
		this.permissoes = permissoes != null ? permissoes : new ArrayList<>();
	}

	public boolean isAcessoTodosAssistentes() {
		return acessoTodosAssistentes;
	}

	public void setAcessoTodosAssistentes(boolean acessoTodosAssistentes) {
		this.acessoTodosAssistentes = acessoTodosAssistentes;
	}

	public List<UUID> getAssistentesPermitidos() {
		return assistentesPermitidos;
	}

	public void setAssistentesPermitidos(List<UUID> assistentesPermitidos) {
		this.assistentesPermitidos = assistentesPermitidos != null ? assistentesPermitidos : new ArrayList<>();
	}
}
