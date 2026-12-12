package com.assistente.empresarial.model;

import com.assistente.empresarial.enuns.PermissaoFuncionario;
import jakarta.persistence.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Entity
@Table(name = "funcionarios")
public class Funcionario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String nome;

    @Column(unique = true, nullable = false)
    private String email;

    private String senha;

    private boolean ativo = true;

    @Column(name = "permissoes_raw", columnDefinition = "TEXT")
    private String permissoesRaw;

    @Column(name = "acesso_todos_assistentes", nullable = false, columnDefinition = "boolean not null default true")
    private boolean acessoTodosAssistentes = true;

    @Column(name = "assistentes_permitidos_raw", columnDefinition = "TEXT")
    private String assistentesPermitidosRaw;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "empresa_id", nullable = false)
    private Empresa empresa;

    public Funcionario() {
    }

    public Funcionario(Long id, String nome, String email, String senha, boolean ativo, Empresa empresa) {
        this.id = id;
        this.nome = nome;
        this.email = email;
        this.senha = senha;
        this.ativo = ativo;
        this.empresa = empresa;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getSenha() { return senha; }
    public void setSenha(String senha) { this.senha = senha; }

    public boolean isAtivo() { return ativo; }
    public void setAtivo(boolean ativo) { this.ativo = ativo; }

    public String getPermissoesRaw() { return permissoesRaw; }
    public void setPermissoesRaw(String permissoesRaw) { this.permissoesRaw = permissoesRaw; }

    public boolean isAcessoTodosAssistentes() { return acessoTodosAssistentes; }
    public void setAcessoTodosAssistentes(boolean acessoTodosAssistentes) { this.acessoTodosAssistentes = acessoTodosAssistentes; }

    public String getAssistentesPermitidosRaw() { return assistentesPermitidosRaw; }
    public void setAssistentesPermitidosRaw(String assistentesPermitidosRaw) { this.assistentesPermitidosRaw = assistentesPermitidosRaw; }

    public Empresa getEmpresa() { return empresa; }
    public void setEmpresa(Empresa empresa) { this.empresa = empresa; }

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
                .filter(java.util.Objects::nonNull)
                .distinct()
                .collect(Collectors.toCollection(ArrayList::new));
    }

    public void setAssistentesPermitidosList(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            this.assistentesPermitidosRaw = null;
            return;
        }
        String joined = ids.stream()
                .filter(java.util.Objects::nonNull)
                .map(UUID::toString)
                .distinct()
                .collect(Collectors.joining(","));
        this.assistentesPermitidosRaw = joined.isEmpty() ? null : joined;
    }
}
