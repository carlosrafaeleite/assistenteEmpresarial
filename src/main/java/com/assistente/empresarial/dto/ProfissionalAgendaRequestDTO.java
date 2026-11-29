package com.assistente.empresarial.dto;

import jakarta.validation.constraints.*;
import java.time.LocalTime;

public class ProfissionalAgendaRequestDTO {

    @NotBlank(message = "O nome do profissional é obrigatório.")
    @Size(max = 160, message = "O nome deve ter no máximo 160 caracteres.")
    private String nome;

    @Size(max = 160, message = "A especialidade deve ter no máximo 160 caracteres.")
    private String especialidade;

    @Size(max = 255, message = "O ID do Google Calendar deve ter no máximo 255 caracteres.")
    private String googleCalendarId = "primary";

    private Boolean criarAgendaGoogleAutomatica = false;

    @Pattern(regexp = "^([1-9]|1[0-1])$", message = "A cor do evento Google deve ser um valor entre '1' e '11'.")
    private String corEventoGoogle = "1";

    @NotNull(message = "A duração em minutos é obrigatória.")
    @Min(value = 5, message = "A duração mínima é de 5 minutos.")
    @Max(value = 480, message = "A duração máxima é de 480 minutos.")
    private Integer duracaoMinutos = 30;

    @NotNull(message = "O horário de início é obrigatório.")
    private LocalTime horarioInicio;

    @NotNull(message = "O horário de fim é obrigatório.")
    private LocalTime horarioFim;

    private LocalTime intervaloInicio;

    private LocalTime intervaloFim;

    @NotBlank(message = "Informe ao menos um dia de atendimento (ex: MON,TUE,WED,THU,FRI).")
    private String diasAtendimento = "MON,TUE,WED,THU,FRI";

    private Boolean ativo = true;

    public ProfissionalAgendaRequestDTO() {
    }

    public String getNome() {
        return nome;
    }

    public void setNome(String nome) {
        this.nome = nome;
    }

    public String getEspecialidade() {
        return especialidade;
    }

    public void setEspecialidade(String especialidade) {
        this.especialidade = especialidade;
    }

    public String getGoogleCalendarId() {
        return googleCalendarId;
    }

    public void setGoogleCalendarId(String googleCalendarId) {
        this.googleCalendarId = googleCalendarId;
    }

    public Boolean getCriarAgendaGoogleAutomatica() {
        return criarAgendaGoogleAutomatica;
    }

    public void setCriarAgendaGoogleAutomatica(Boolean criarAgendaGoogleAutomatica) {
        this.criarAgendaGoogleAutomatica = criarAgendaGoogleAutomatica;
    }

    public String getCorEventoGoogle() {
        return corEventoGoogle;
    }

    public void setCorEventoGoogle(String corEventoGoogle) {
        this.corEventoGoogle = corEventoGoogle;
    }

    public Integer getDuracaoMinutos() {
        return duracaoMinutos;
    }

    public void setDuracaoMinutos(Integer duracaoMinutos) {
        this.duracaoMinutos = duracaoMinutos;
    }

    public LocalTime getHorarioInicio() {
        return horarioInicio;
    }

    public void setHorarioInicio(LocalTime horarioInicio) {
        this.horarioInicio = horarioInicio;
    }

    public LocalTime getHorarioFim() {
        return horarioFim;
    }

    public void setHorarioFim(LocalTime horarioFim) {
        this.horarioFim = horarioFim;
    }

    public LocalTime getIntervaloInicio() {
        return intervaloInicio;
    }

    public void setIntervaloInicio(LocalTime intervaloInicio) {
        this.intervaloInicio = intervaloInicio;
    }

    public LocalTime getIntervaloFim() {
        return intervaloFim;
    }

    public void setIntervaloFim(LocalTime intervaloFim) {
        this.intervaloFim = intervaloFim;
    }

    public String getDiasAtendimento() {
        return diasAtendimento;
    }

    public void setDiasAtendimento(String diasAtendimento) {
        this.diasAtendimento = diasAtendimento;
    }

    public Boolean getAtivo() {
        return ativo;
    }

    public void setAtivo(Boolean ativo) {
        this.ativo = ativo;
    }
}
