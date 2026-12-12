package com.assistente.empresarial.dto;

import com.assistente.empresarial.enuns.ModoIdentificacaoChat;

import java.util.UUID;

public class WidgetConfigResponseDTO {

    private UUID assistenteId;
    private String assistenteNome;
    private String empresaNome;
    private String empresaSlug;
    private String corPrimaria;
    private String corSecundaria;
    private String avatarUrl;
    private String mensagemBoasVindas;
    private String tomVoz;
    private String nomeBot;
    private boolean protegidoPorSenha;
    private ModoIdentificacaoChat modoIdentificacao;
    private boolean whatsappTransbordoAtivo;
    private boolean catalogoAtivo;
    private boolean widgetAtivo = true;

    public WidgetConfigResponseDTO() {
    }

    public UUID getAssistenteId() {
        return assistenteId;
    }

    public void setAssistenteId(UUID assistenteId) {
        this.assistenteId = assistenteId;
    }

    public String getAssistenteNome() {
        return assistenteNome;
    }

    public void setAssistenteNome(String assistenteNome) {
        this.assistenteNome = assistenteNome;
    }

    public String getEmpresaNome() {
        return empresaNome;
    }

    public void setEmpresaNome(String empresaNome) {
        this.empresaNome = empresaNome;
    }

    public String getEmpresaSlug() {
        return empresaSlug;
    }

    public void setEmpresaSlug(String empresaSlug) {
        this.empresaSlug = empresaSlug;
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

    public String getNomeBot() {
        return nomeBot;
    }

    public void setNomeBot(String nomeBot) {
        this.nomeBot = nomeBot;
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

    public boolean isWhatsappTransbordoAtivo() {
        return whatsappTransbordoAtivo;
    }

    public void setWhatsappTransbordoAtivo(boolean whatsappTransbordoAtivo) {
        this.whatsappTransbordoAtivo = whatsappTransbordoAtivo;
    }

    public boolean isCatalogoAtivo() {
        return catalogoAtivo;
    }

    public void setCatalogoAtivo(boolean catalogoAtivo) {
        this.catalogoAtivo = catalogoAtivo;
    }

    public boolean isWidgetAtivo() {
        return widgetAtivo;
    }

    public void setWidgetAtivo(boolean widgetAtivo) {
        this.widgetAtivo = widgetAtivo;
    }
}
