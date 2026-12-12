package com.assistente.empresarial.dto;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class UsuarioResponseDTO {
	private UUID id;
	private UUID empresaId;
	private String nome;
	private String email;
	private String perfil;
	private boolean status;
	private LocalDateTime createdAt;
	private boolean saasOwner;
	private List<String> permissoes = new ArrayList<>();
	private boolean acessoTodosAssistentes = true;
	private List<UUID> assistentesPermitidos = new ArrayList<>();

	// Getters e Setters necessários para o ModelMapper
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

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(LocalDateTime createdAt) {
		this.createdAt = createdAt;
	}

	public boolean isSaasOwner() {
		return saasOwner;
	}

	public void setSaasOwner(boolean saasOwner) {
		this.saasOwner = saasOwner;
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