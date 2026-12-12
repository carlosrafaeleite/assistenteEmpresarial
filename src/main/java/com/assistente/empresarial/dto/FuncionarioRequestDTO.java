package com.assistente.empresarial.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import java.util.List;
import java.util.UUID;

public class FuncionarioRequestDTO {

    @NotBlank(message = "O nome é obrigatório")
    private String nome;

    @Email(message = "E-mail inválido")
    @NotBlank(message = "O e-mail é obrigatório")
    private String email;

    // Obrigatória na criação (validada no service), opcional na edição
    private String senha;

    private Boolean ativo;
    private List<String> permissoes;
    private Boolean acessoTodosAssistentes;
    private List<UUID> assistentesPermitidos;

    public FuncionarioRequestDTO() {
    }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getSenha() { return senha; }
    public void setSenha(String senha) { this.senha = senha; }

    public Boolean getAtivo() { return ativo; }
    public void setAtivo(Boolean ativo) { this.ativo = ativo; }

    public List<String> getPermissoes() { return permissoes; }
    public void setPermissoes(List<String> permissoes) { this.permissoes = permissoes; }

    public Boolean getAcessoTodosAssistentes() { return acessoTodosAssistentes; }
    public void setAcessoTodosAssistentes(Boolean acessoTodosAssistentes) { this.acessoTodosAssistentes = acessoTodosAssistentes; }

    public List<UUID> getAssistentesPermitidos() { return assistentesPermitidos; }
    public void setAssistentesPermitidos(List<UUID> assistentesPermitidos) { this.assistentesPermitidos = assistentesPermitidos; }
}
