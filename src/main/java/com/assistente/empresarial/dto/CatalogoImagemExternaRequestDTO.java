package com.assistente.empresarial.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class CatalogoImagemExternaRequestDTO {

    @NotBlank(message = "A URL da imagem é obrigatória.")
    @Size(max = 1000, message = "A URL da imagem deve ter no máximo 1000 caracteres.")
    private String url;

    @Size(max = 255, message = "A legenda/nome deve ter no máximo 255 caracteres.")
    private String nomeOriginal;

    private Integer ordem;

    private Boolean principal;

    public CatalogoImagemExternaRequestDTO() {
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getNomeOriginal() {
        return nomeOriginal;
    }

    public void setNomeOriginal(String nomeOriginal) {
        this.nomeOriginal = nomeOriginal;
    }

    public Integer getOrdem() {
        return ordem;
    }

    public void setOrdem(Integer ordem) {
        this.ordem = ordem;
    }

    public Boolean getPrincipal() {
        return principal;
    }

    public void setPrincipal(Boolean principal) {
        this.principal = principal;
    }
}
