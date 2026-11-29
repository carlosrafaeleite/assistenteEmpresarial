package com.assistente.empresarial.enuns;

import java.math.BigDecimal;

public enum PlanoEmpresa {
    SIMPLES(
            "Teste Grátis",
            1,
            30L * 1024 * 1024,
            1,
            100L,
            BigDecimal.ZERO
    ),
    START(
            "Start",
            3,
            30L * 1024 * 1024,
            1,
            1_000L,
            new BigDecimal("89.90")
    ),
    PROFISSIONAL(
            "Profissional",
            10,
            100L * 1024 * 1024,
            3,
            3_000L,
            new BigDecimal("179.90")
    ),
    EMPRESARIAL(
            "Empresarial",
            30,
            300L * 1024 * 1024,
            10,
            10_000L,
            new BigDecimal("379.90")
    );

    private final String nomeExibicao;
    private final int maxArquivos;
    private final long maxBytesTotal;
    private final int maxAssistentes;
    private final long limiteInteracoesMensal;
    private final BigDecimal precoMensalBrl;

    PlanoEmpresa(String nomeExibicao,
                 int maxArquivos,
                 long maxBytesTotal,
                 int maxAssistentes,
                 long limiteInteracoesMensal,
                 BigDecimal precoMensalBrl) {
        this.nomeExibicao = nomeExibicao;
        this.maxArquivos = maxArquivos;
        this.maxBytesTotal = maxBytesTotal;
        this.maxAssistentes = maxAssistentes;
        this.limiteInteracoesMensal = limiteInteracoesMensal;
        this.precoMensalBrl = precoMensalBrl;
    }

    public String getNomeExibicao() {
        return nomeExibicao;
    }

    public int getMaxArquivos() {
        return maxArquivos;
    }

    public long getMaxBytesTotal() {
        return maxBytesTotal;
    }

    public long getMaxMegabytes() {
        return maxBytesTotal / (1024 * 1024);
    }

    public int getMaxAssistentes() {
        return maxAssistentes;
    }

    public long getLimiteInteracoesMensal() {
        return limiteInteracoesMensal;
    }

    public BigDecimal getPrecoMensalBrl() {
        return precoMensalBrl;
    }

    /**
     * Mantido por compatibilidade interna — representa a franquia mensal de interações do plano.
     */
    public long getCreditosIniciais() {
        return limiteInteracoesMensal;
    }

    public boolean isSuperiorA(PlanoEmpresa outro) {
        if (outro == null) {
            return true;
        }
        return this.ordinal() > outro.ordinal();
    }

    public static PlanoEmpresa fromString(String valor) {
        if (valor == null || valor.trim().isEmpty()) {
            return SIMPLES;
        }
        String norm = valor.trim().toUpperCase();
        if ("TRIAL".equals(norm) || "GRATIS".equals(norm) || "GRATUITO".equals(norm)) {
            return SIMPLES;
        }
        if ("PRO".equals(norm)) {
            return PROFISSIONAL;
        }
        try {
            return PlanoEmpresa.valueOf(norm);
        } catch (IllegalArgumentException e) {
            return SIMPLES;
        }
    }
}
