package com.assistente.empresarial.service;

import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.model.Empresa;
import com.assistente.empresarial.repository.EmpresaRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Valida a Whitelist de Domínios Permitidos para incorporação do Widget público.
 * - Impede que terceiros copiem o data-slug de uma empresa e drenem seus créditos em outro site.
 * - Se a empresa não configurou domínios permitidos (nulo/vazio), permite qualquer origem (compatibilidade).
 * - Suporta correspondência exata (ex: minhaloja.com.br) e wildcard de subdomínio (ex: *.minhaloja.com.br).
 */
@Service
public class WidgetOriginValidatorService {

    private static final Pattern DOMAIN_PATTERN = Pattern.compile(
            "^(\\*\\.)?([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)*[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$"
    );

    private final EmpresaRepository empresaRepository;

    @Autowired
    public WidgetOriginValidatorService(@Autowired(required = false) EmpresaRepository empresaRepository) {
        this.empresaRepository = empresaRepository;
    }

    public WidgetOriginValidatorService() {
        this(null);
    }

    /**
     * Normaliza e valida uma lista de domínios (separados por vírgula ou quebra de linha) para persistência.
     */
    public String normalizarEValidarDominios(String dominiosRaw) {
        if (dominiosRaw == null || dominiosRaw.trim().isEmpty()) {
            return null;
        }

        List<String> dominiosLimpos = Arrays.stream(dominiosRaw.split("[,\\n;]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(this::extrairHostDeEntrada)
                .distinct()
                .collect(Collectors.toList());

        if (dominiosLimpos.isEmpty()) {
            return null;
        }
        if (dominiosLimpos.size() > 25) {
            throw new BusinessException("Limite máximo de 25 domínios autorizados por empresa.");
        }

        for (String dominio : dominiosLimpos) {
            if (!DOMAIN_PATTERN.matcher(dominio).matches()) {
                throw new BusinessException("Domínio inválido na whitelist: '" + dominio
                        + "'. Exemplos válidos: minhaloja.com.br ou *.minhaloja.com.br");
            }
        }

        return String.join(", ", dominiosLimpos);
    }

    /**
     * Valida se a requisição HTTP do widget para a empresa informada tem Origin/Referer autorizado.
     */
    public void validarOrigemPorSlug(String empresaSlug, HttpServletRequest request) {
        if (empresaRepository == null || empresaSlug == null || empresaSlug.isBlank()) {
            return;
        }
        Optional<Empresa> empresaOpt = empresaRepository.findBySlug(empresaSlug);
        empresaOpt.ifPresent(empresa -> validarOrigem(empresa, request));
    }

    /**
     * Valida se a requisição HTTP está autorizada para a empresa fornecida.
     */
    public void validarOrigem(Empresa empresa, HttpServletRequest request) {
        if (empresa == null || empresa.getDominiosPermitidos() == null || empresa.getDominiosPermitidos().isBlank()) {
            return;
        }

        String originHeader = request != null ? request.getHeader("Origin") : null;
        String refererHeader = request != null ? request.getHeader("Referer") : null;

        String origemCandidata = (originHeader != null && !originHeader.isBlank()) ? originHeader : refererHeader;
        if (origemCandidata == null || origemCandidata.isBlank()) {
            throw new AccessDeniedException("Acesso negado: este widget exige cabeçalho Origin ou Referer de um domínio autorizado.");
        }

        String hostOrigem = extrairHostDeUrl(origemCandidata);
        if (hostOrigem == null || hostOrigem.isBlank()) {
            throw new AccessDeniedException("Acesso negado: origem da requisição inválida para este widget.");
        }

        List<String> permitidos = Arrays.stream(empresa.getDominiosPermitidos().split("[,\\n;]+"))
                .map(String::trim)
                .map(String::toLowerCase)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());

        boolean autorizado = permitidos.stream().anyMatch(regra -> correspondeDominio(hostOrigem, regra));
        if (!autorizado) {
            throw new AccessDeniedException("Domínio '" + hostOrigem + "' não está autorizado a utilizar este assistente.");
        }
    }

    public boolean correspondeDominio(String hostOrigem, String regra) {
        if (hostOrigem == null || regra == null) {
            return false;
        }
        String host = hostOrigem.trim().toLowerCase();
        String pattern = regra.trim().toLowerCase();

        if (pattern.startsWith("*.")) {
            String sufixo = pattern.substring(2);
            return host.equals(sufixo) || host.endsWith("." + sufixo);
        }
        return host.equals(pattern);
    }

    private String extrairHostDeEntrada(String entrada) {
        String s = entrada.trim().toLowerCase();
        if (s.startsWith("http://") || s.startsWith("https://")) {
            String host = extrairHostDeUrl(s);
            if (host == null) {
                throw new BusinessException("URL de domínio inválida: " + entrada);
            }
            return host;
        }
        int slashIdx = s.indexOf('/');
        if (slashIdx > 0) {
            s = s.substring(0, slashIdx);
        }
        int portIdx = s.indexOf(':');
        if (portIdx > 0) {
            s = s.substring(0, portIdx);
        }
        return s;
    }

    private String extrairHostDeUrl(String url) {
        try {
            URI uri = URI.create(url.trim());
            return uri.getHost() != null ? uri.getHost().toLowerCase() : null;
        } catch (Exception e) {
            return null;
        }
    }
}
