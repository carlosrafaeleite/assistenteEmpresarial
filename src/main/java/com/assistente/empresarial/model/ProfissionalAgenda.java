package com.assistente.empresarial.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.UUID;

@Entity
@Table(name = "profissional_agenda")
public class ProfissionalAgenda {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @Column(name = "empresa_id", nullable = false)
    private UUID empresaId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assistente_id", nullable = false)
    private Assistente assistente;

    @Column(nullable = false, length = 160)
    private String nome;

    @Column(length = 160)
    private String especialidade;

    @Column(name = "google_calendar_id", nullable = false, length = 255)
    private String googleCalendarId = "primary";

    @Column(name = "cor_evento_google", nullable = false, length = 10)
    private String corEventoGoogle = "1";

    @Column(name = "duracao_minutos", nullable = false)
    private Integer duracaoMinutos = 30;

    @Column(name = "horario_inicio", nullable = false)
    private LocalTime horarioInicio = LocalTime.of(8, 0);

    @Column(name = "horario_fim", nullable = false)
    private LocalTime horarioFim = LocalTime.of(18, 0);

    @Column(name = "intervalo_inicio")
    private LocalTime intervaloInicio;

    @Column(name = "intervalo_fim")
    private LocalTime intervaloFim;

    @Column(name = "dias_atendimento", nullable = false, length = 60)
    private String diasAtendimento = "MON,TUE,WED,THU,FRI";

    @Column(nullable = false)
    private Boolean ativo = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    public ProfissionalAgenda() {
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

    public Assistente getAssistente() {
        return assistente;
    }

    public void setAssistente(Assistente assistente) {
        this.assistente = assistente;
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
        return (googleCalendarId != null && !googleCalendarId.isBlank()) ? googleCalendarId : "primary";
    }

    public void setGoogleCalendarId(String googleCalendarId) {
        this.googleCalendarId = (googleCalendarId != null && !googleCalendarId.isBlank())
                ? googleCalendarId.trim()
                : "primary";
    }

    public String getCorEventoGoogle() {
        return (corEventoGoogle != null && !corEventoGoogle.isBlank()) ? corEventoGoogle : "1";
    }

    public void setCorEventoGoogle(String corEventoGoogle) {
        this.corEventoGoogle = (corEventoGoogle != null && !corEventoGoogle.isBlank())
                ? corEventoGoogle.trim()
                : "1";
    }

    public Integer getDuracaoMinutos() {
        return duracaoMinutos != null && duracaoMinutos > 0 ? duracaoMinutos : 30;
    }

    public void setDuracaoMinutos(Integer duracaoMinutos) {
        this.duracaoMinutos = duracaoMinutos != null && duracaoMinutos > 0 ? duracaoMinutos : 30;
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

    public boolean isAtivo() {
        return Boolean.TRUE.equals(ativo);
    }

    public Boolean getAtivo() {
        return Boolean.TRUE.equals(ativo);
    }

    public void setAtivo(Boolean ativo) {
        this.ativo = Boolean.TRUE.equals(ativo);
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
}
