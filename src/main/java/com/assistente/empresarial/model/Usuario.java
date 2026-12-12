package com.assistente.empresarial.model;

import com.assistente.empresarial.enuns.PermissaoFuncionario;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Entity
@Table(name = "usuario")
public class Usuario {

	@Id
	@GeneratedValue(strategy = GenerationType.AUTO)
	private UUID id;

	@Column(name = "empresa_id", nullable = false)
	private UUID empresaId;

	@Column(nullable = false)
	private String nome;

	@Column(nullable = false, unique = true)
	private String email;

	@Column(nullable = false, name = "senha")
	private String senha; // Em produção, armazenar criptografada (BCrypt)

	@Column(nullable = false)
	private String perfil; // ADMIN, FUNCIONARIO

	@Column(nullable = false)
	private boolean status = true;

	@Column(name = "email_verificado", nullable = false, columnDefinition = "boolean not null default true")
	private boolean emailVerificado = true;

	@Column(name = "permissoes_raw", columnDefinition = "TEXT")
	private String permissoesRaw;

	@Column(name = "acesso_todos_assistentes", nullable = false, columnDefinition = "boolean not null default true")
	private boolean acessoTodosAssistentes = true;

	@Column(name = "assistentes_permitidos_raw", columnDefinition = "TEXT")
	private String assistentesPermitidosRaw;

	@Column(name = "created_at", updatable = false)
	private LocalDateTime createdAt = LocalDateTime.now();

	@Column(name = "updated_at")
	private LocalDateTime updatedAt = LocalDateTime.now();

	// Construtores, Getters e Setters
	public Usuario() {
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

	public String getEmail() {
		return email;
	}

	public void setEmail(String email) {
		this.email = email;
	}

	public String getSenha() {
		return senha;
	}

	public void setSenha(String senha) {
		this.senha = senha;
	}

	public String getPerfil() {
		return perfil;
	}

	public void setPerfil(String perfil) {
		this.perfil = perfil;
	}

	public boolean isStatus() {
		return status;
	}

	public void setStatus(boolean status) {
		this.status = status;
	}

	public boolean isEmailVerificado() {
		return emailVerificado;
	}

	public void setEmailVerificado(boolean emailVerificado) {
		this.emailVerificado = emailVerificado;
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

	public String getPermissoesRaw() {
		return permissoesRaw;
	}

	public void setPermissoesRaw(String permissoesRaw) {
		this.permissoesRaw = permissoesRaw;
	}

	public boolean isAcessoTodosAssistentes() {
		return acessoTodosAssistentes;
	}

	public void setAcessoTodosAssistentes(boolean acessoTodosAssistentes) {
		this.acessoTodosAssistentes = acessoTodosAssistentes;
	}

	public String getAssistentesPermitidosRaw() {
		return assistentesPermitidosRaw;
	}

	public void setAssistentesPermitidosRaw(String assistentesPermitidosRaw) {
		this.assistentesPermitidosRaw = assistentesPermitidosRaw;
	}

	@Transient
	public List<String> getPermissoesList() {
		if (permissoesRaw == null || permissoesRaw.isBlank()) {
			return new ArrayList<>();
		}
		Set<String> set = new LinkedHashSet<>();
		for (String item : permissoesRaw.split(",")) {
			PermissaoFuncionario.fromString(item).ifPresent(p -> set.add(p.name()));
		}
		return new ArrayList<>(set);
	}

	public void setPermissoesList(List<String> permissoes) {
		if (permissoes == null || permissoes.isEmpty()) {
			this.permissoesRaw = null;
			return;
		}
		Set<String> validas = new LinkedHashSet<>();
		for (String raw : permissoes) {
			PermissaoFuncionario.fromString(raw).ifPresent(p -> validas.add(p.name()));
		}
		this.permissoesRaw = validas.isEmpty() ? null : String.join(",", validas);
	}

	@Transient
	public List<UUID> getAssistentesPermitidosList() {
		if (assistentesPermitidosRaw == null || assistentesPermitidosRaw.isBlank()) {
			return new ArrayList<>();
		}
		return Arrays.stream(assistentesPermitidosRaw.split(","))
				.map(String::trim)
				.filter(s -> !s.isEmpty())
				.map(s -> {
					try {
						return UUID.fromString(s);
					} catch (IllegalArgumentException e) {
						return null;
					}
				})
				.filter(Objects::nonNull)
				.distinct()
				.collect(Collectors.toCollection(ArrayList::new));
	}

	public void setAssistentesPermitidosList(List<UUID> ids) {
		if (ids == null || ids.isEmpty()) {
			this.assistentesPermitidosRaw = null;
			return;
		}
		String joined = ids.stream()
				.filter(Objects::nonNull)
				.map(UUID::toString)
				.distinct()
				.collect(Collectors.joining(","));
		this.assistentesPermitidosRaw = joined.isEmpty() ? null : joined;
	}
}