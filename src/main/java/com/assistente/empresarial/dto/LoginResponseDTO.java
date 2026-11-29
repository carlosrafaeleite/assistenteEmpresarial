package com.assistente.empresarial.dto;

public class LoginResponseDTO {

    private String token;
    private String refreshToken;
    private UsuarioResponseDTO usuario;

    public LoginResponseDTO() {}

    public LoginResponseDTO(String token, UsuarioResponseDTO usuario) {
        this.token = token;
        this.usuario = usuario;
    }

    public LoginResponseDTO(String token, String refreshToken, UsuarioResponseDTO usuario) {
        this.token = token;
        this.refreshToken = refreshToken;
        this.usuario = usuario;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getRefreshToken() {
        return refreshToken;
    }

    public void setRefreshToken(String refreshToken) {
        this.refreshToken = refreshToken;
    }

    public UsuarioResponseDTO getUsuario() {
        return usuario;
    }

    public void setUsuario(UsuarioResponseDTO usuario) {
        this.usuario = usuario;
    }
}