package com.assistente.empresarial.model;

import com.assistente.empresarial.enuns.PlanoEmpresa;
import jakarta.persistence.*;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "empresa")
public class Empresa {

	@Id
	@GeneratedValue(strategy = GenerationType.AUTO)
	private UUID id;

	@Column(nullable = false)
	private String nome;

	@Column(name = "razao_social")
	private String razaoSocial;

	@Column(nullable = false, unique = true)
	private String email;

	@Column(nullable = false, unique = true)
	private String slug;

	@Column(nullable = false)
	private boolean status = true;

	@Column(name = "created_at", updatable = false)
	private LocalDateTime createdAt = LocalDateTime.now();

	@Column(name = "updated_at")
	private LocalDateTime updatedAt = LocalDateTime.now();

	@Column(name = "limite_assistentes", nullable = false)
	private int limiteAssistentes = PlanoEmpresa.SIMPLES.getMaxAssistentes();

	@Column(name = "nome_bot")
	private String nomeBot = "Assistente IA";

	@Enumerated(EnumType.STRING)
	@Column(name = "plano", columnDefinition = "varchar(50) default 'SIMPLES'")
	private PlanoEmpresa plano = PlanoEmpresa.SIMPLES;

	@Column(name = "creditos_tokens", columnDefinition = "bigint default 100")
	private Long creditosTokens = PlanoEmpresa.SIMPLES.getLimiteInteracoesMensal();

	@Column(name = "tokens_consumidos", columnDefinition = "bigint default 0")
	private Long tokensConsumidos = 0L;

	@Column(name = "interacoes_disponiveis", columnDefinition = "bigint default 100")
	private Long interacoesDisponiveis = PlanoEmpresa.SIMPLES.getLimiteInteracoesMensal();

	@Column(name = "interacoes_consumidas_ciclo", columnDefinition = "bigint default 0")
	private Long interacoesConsumidasCiclo = 0L;

	@Column(name = "interacoes_consumidas_total", columnDefinition = "bigint default 0")
	private Long interacoesConsumidasTotal = 0L;

	@Column(name = "ciclo_renova_em")
	private LocalDateTime cicloRenovaEm;

	@Column(name = "dominios_permitidos", length = 1000)
	private String dominiosPermitidos;

	@Column(name = "telegram_bot_token", length = 255)
	private String telegramBotToken;

	@Column(name = "telegram_chat_id", length = 100)
	private String telegramChatId;

	@Column(name = "telegram_ativo", nullable = false, columnDefinition = "boolean default false")
	private Boolean telegramAtivo = false;

	@Column(name = "whatsapp_transbordo", length = 30)
	private String whatsappTransbordo;

	@Column(name = "whatsapp_ativo", nullable = false, columnDefinition = "boolean default false")
	private Boolean whatsappAtivo = false;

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

	// Construtores, Getters e Setters
	public Empresa() {
	}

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

	public String getEmail() {
		return email;
	}

	public void setEmail(String email) {
		this.email = email;
	}

	public String getSlug() {
		return slug;
	}

	public void setSlug(String slug) {
		this.slug = slug;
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

	public LocalDateTime getUpdatedAt() {
		return updatedAt;
	}

	public void setUpdatedAt(LocalDateTime updatedAt) {
		this.updatedAt = updatedAt;
	}

	public int getLimiteAssistentes() {
		return limiteAssistentes;
	}

	public void setLimiteAssistentes(int limiteAssistentes) {
		this.limiteAssistentes = limiteAssistentes;
	}

	public String getNomeBot() {
		return nomeBot;
	}

	public void setNomeBot(String nomeBot) {
		this.nomeBot = nomeBot;
	}

	public PlanoEmpresa getPlano() {
		return plano != null ? plano : PlanoEmpresa.SIMPLES;
	}

	public void setPlano(PlanoEmpresa plano) {
		this.plano = plano != null ? plano : PlanoEmpresa.SIMPLES;
	}

	public long getCreditosTokens() {
		return getInteracoesDisponiveis();
	}

	public void setCreditosTokens(long creditosTokens) {
		long safe = Math.max(0L, creditosTokens);
		this.creditosTokens = safe;
		this.interacoesDisponiveis = safe;
	}

	public long getTokensConsumidos() {
		return tokensConsumidos != null ? tokensConsumidos : 0L;
	}

	public void setTokensConsumidos(long tokensConsumidos) {
		this.tokensConsumidos = Math.max(0L, tokensConsumidos);
	}

	public long getInteracoesDisponiveis() {
		if (interacoesDisponiveis != null) {
			return interacoesDisponiveis;
		}
		if (creditosTokens != null) {
			return creditosTokens;
		}
		return getPlano().getLimiteInteracoesMensal();
	}

	public void setInteracoesDisponiveis(long interacoesDisponiveis) {
		long safe = Math.max(0L, interacoesDisponiveis);
		this.interacoesDisponiveis = safe;
		this.creditosTokens = safe;
	}

	public long getInteracoesConsumidasCiclo() {
		return interacoesConsumidasCiclo != null ? interacoesConsumidasCiclo : 0L;
	}

	public void setInteracoesConsumidasCiclo(long interacoesConsumidasCiclo) {
		this.interacoesConsumidasCiclo = Math.max(0L, interacoesConsumidasCiclo);
	}

	public long getInteracoesConsumidasTotal() {
		return interacoesConsumidasTotal != null ? interacoesConsumidasTotal : 0L;
	}

	public void setInteracoesConsumidasTotal(long interacoesConsumidasTotal) {
		this.interacoesConsumidasTotal = Math.max(0L, interacoesConsumidasTotal);
	}

	public LocalDateTime getCicloRenovaEm() {
		return cicloRenovaEm;
	}

	public void setCicloRenovaEm(LocalDateTime cicloRenovaEm) {
		this.cicloRenovaEm = cicloRenovaEm;
	}

	public static final int DIAS_AVISO_VENCIMENTO = 5;

	/**
	 * Mantido por compatibilidade de assinatura, mas desativado por regra de negócio:
	 * a renovação do ciclo mensal agora exige confirmação de pagamento (ou liberação administrativa),
	 * impedindo renovação gratuita automática após o vencimento.
	 */
	public boolean verificarERenovarCicloSeVencido() {
		return false;
	}

	/**
	 * Indica se o prazo de vigência do ciclo atual (cicloRenovaEm) já venceu.
	 */
	public boolean isPlanoVencido() {
		return cicloRenovaEm != null && LocalDateTime.now().isAfter(cicloRenovaEm);
	}

	/**
	 * Calcula quantos dias faltam para o vencimento do ciclo atual.
	 * Retorna null se não houver data configurada, 0 se já estiver vencido, ou >= 1 dia se ainda vigente.
	 */
	public Long calcularDiasParaVencimento() {
		if (cicloRenovaEm == null) {
			return null;
		}
		LocalDateTime agora = LocalDateTime.now();
		if (agora.isAfter(cicloRenovaEm)) {
			return 0L;
		}
		long horasRestantes = Duration.between(agora, cicloRenovaEm).toHours();
		return Math.max(1L, (horasRestantes + 23L) / 24L);
	}

	/**
	 * Retorna true quando o plano ainda está ativo, mas faltam entre 1 e 5 dias para vencer.
	 */
	public boolean isAvisoVencimentoProximo() {
		if (isPlanoVencido()) {
			return false;
		}
		Long dias = calcularDiasParaVencimento();
		return dias != null && dias <= DIAS_AVISO_VENCIMENTO;
	}

	public String getStatusVencimento() {
		if (isPlanoVencido()) {
			return "VENCIDO";
		}
		if (isAvisoVencimentoProximo()) {
			return "VENCENDO";
		}
		return "ATIVO";
	}

	public String getDominiosPermitidos() {
		return dominiosPermitidos;
	}

	public void setDominiosPermitidos(String dominiosPermitidos) {
		this.dominiosPermitidos = dominiosPermitidos;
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

	public int getMaxArquivosPermitidos() {
		return getPlano().getMaxArquivos();
	}

	public long getLimiteArmazenamentoBytes() {
		return getPlano().getMaxBytesTotal();
	}

	/**
	 * Registra 1 interação consumida no chat e acumula os tokens reais na telemetria interna.
	 */
	public void consumirInteracaoChat(long tokensReais) {
		long saldoAtual = getInteracoesDisponiveis();
		setInteracoesDisponiveis(Math.max(0L, saldoAtual - 1L));
		this.interacoesConsumidasCiclo = getInteracoesConsumidasCiclo() + 1L;
		this.interacoesConsumidasTotal = getInteracoesConsumidasTotal() + 1L;
		if (tokensReais > 0) {
			this.tokensConsumidos = getTokensConsumidos() + tokensReais;
		}
		this.updatedAt = LocalDateTime.now();
	}

	/**
	 * Mantido por compatibilidade — delega para consumo por interação registrando os tokens reais.
	 */
	public void debitarTokensChat(long tokens) {
		consumirInteracaoChat(Math.max(0L, tokens));
	}
}
