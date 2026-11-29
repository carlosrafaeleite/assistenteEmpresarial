package com.assistente.empresarial.service;

import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.model.Assistente;
import com.assistente.empresarial.model.Conversa;
import com.assistente.empresarial.model.Empresa;
import com.assistente.empresarial.model.Mensagem;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.output.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Serviço de Transbordo Humano via link direto do WhatsApp (wa.me)
 * com geração automática de resumo da conversa via LLM (Gemini) e fallback determinístico.
 */
@Service
public class WhatsAppTransbordoService {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppTransbordoService.class);
    private static final int MAX_HISTORICO_MENSAGENS = 12;
    private static final int MAX_RESUMO_CHARS = 380;

    public record WhatsAppTransbordoResult(String whatsappUrl, String resumo, String protocoloCurto) {}

    private final ChatLanguageModel chatLanguageModel;

    @Autowired
    public WhatsAppTransbordoService(@Autowired(required = false) ChatLanguageModel chatLanguageModel) {
        this.chatLanguageModel = chatLanguageModel;
    }

    public WhatsAppTransbordoService() {
        this(null);
    }

    /**
     * Remove máscara/caracteres não numéricos e valida o número no formato internacional (DDI + DDD + número).
     * Números brasileiros de 10 ou 11 dígitos sem DDI recebem automaticamente o prefixo 55.
     */
    public String normalizarEValidarNumero(String rawNumero) {
        if (rawNumero == null || rawNumero.trim().isEmpty()) {
            throw new BusinessException("Informe o número de WhatsApp com DDD.");
        }
        String digits = rawNumero.replaceAll("\\D", "");
        // Remove zeros à esquerda eventuais (ex: 011999999999)
        while (digits.startsWith("0") && digits.length() > 10) {
            digits = digits.substring(1);
        }
        if (digits.length() == 10 || digits.length() == 11) {
            digits = "55" + digits;
        }
        if (digits.length() < 12 || digits.length() > 15) {
            throw new BusinessException(
                    "Número de WhatsApp inválido. Informe DDI + DDD + número (ex: 5511999999999 ou (11) 99999-9999).");
        }
        return digits;
    }

    /**
     * Gera o resumo da conversa (via Gemini, com fallback seguro) e monta o link wa.me completo.
     */
    public WhatsAppTransbordoResult gerarTransbordoWhatsapp(Empresa empresa,
                                                            Conversa conversa,
                                                            List<Mensagem> historico,
                                                            String mensagemAtual) {
        return gerarTransbordoWhatsapp(empresa, null, conversa, historico, mensagemAtual);
    }

    /**
     * Gera o transbordo para WhatsApp respeitando precedência:
     * configuração individual do Assistente prevalece sobre a configuração geral da Empresa.
     */
    public WhatsAppTransbordoResult gerarTransbordoWhatsapp(Empresa empresa,
                                                            Assistente assistente,
                                                            Conversa conversa,
                                                            List<Mensagem> historico,
                                                            String mensagemAtual) {
        boolean usarAssistenteWhatsapp = assistente != null && assistente.isWhatsappProntoParaTransbordo();
        boolean usarEmpresaWhatsapp = empresa != null && empresa.isWhatsappProntoParaTransbordo();
        if (!usarAssistenteWhatsapp && !usarEmpresaWhatsapp) {
            throw new BusinessException("O transbordo para WhatsApp não está ativo para este assistente ou empresa.");
        }

        String numeroRaw = usarAssistenteWhatsapp
                ? assistente.getWhatsappTransbordo()
                : empresa.getWhatsappTransbordo();
        boolean chatwootPronto = (assistente != null && assistente.isChatwootPronto())
                || (empresa != null && empresa.isChatwootPronto());

        String numeroValido = normalizarEValidarNumero(numeroRaw);
        String protocoloCurto = extrairProtocoloCurto(conversa);
        String resumo = gerarResumoConversa(empresa, conversa, historico, mensagemAtual);
        String url = chatwootPronto
                ? montarUrlWhatsappParaChatwoot(numeroValido, protocoloCurto)
                : montarUrlWhatsapp(numeroValido, protocoloCurto, resumo);

        return new WhatsAppTransbordoResult(url, resumo, protocoloCurto);
    }

    public String gerarResumoConversa(Empresa empresa,
                                      Conversa conversa,
                                      List<Mensagem> historico,
                                      String mensagemAtual) {
        String nomeCliente = extrairNomeCliente(conversa);
        String transcricao = montarTranscricaoRecente(historico, mensagemAtual);

        if (chatLanguageModel != null && !transcricao.isBlank()) {
            try {
                String systemPrompt = "Você é um assistente que resume atendimentos para um atendente humano no WhatsApp. "
                        + "Escreva um resumo objetivo de 2 a 3 linhas em português contendo: nome do cliente (se informado), "
                        + "principal dúvida/interesse e o que já foi respondido pela IA. "
                        + "Não use saudação, não use markdown e não invente informações.";

                String userPrompt = "Empresa: " + (empresa != null && empresa.getNome() != null ? empresa.getNome() : "Loja")
                        + "\nCliente: " + nomeCliente
                        + "\nHistórico recente:\n" + transcricao
                        + "\n\nResumo objetivo em até 3 linhas:";

                List<ChatMessage> prompt = List.of(
                        SystemMessage.from(systemPrompt),
                        UserMessage.from(userPrompt)
                );

                Response<dev.langchain4j.data.message.AiMessage> response = chatLanguageModel.generate(prompt);
                if (response != null && response.content() != null && response.content().text() != null) {
                    String resumoLlm = limparResumo(response.content().text());
                    if (!resumoLlm.isBlank()) {
                        return limitarTamanho(resumoLlm, MAX_RESUMO_CHARS);
                    }
                }
            } catch (Exception e) {
                log.warn("Falha ao gerar resumo via LLM para WhatsApp (usando fallback determinístico): {}", e.getMessage());
            }
        }

        return montarResumoFallback(nomeCliente, historico, mensagemAtual);
    }

    public String montarUrlWhatsapp(String numeroDigits, String protocoloCurto, String resumo) {
        StringBuilder texto = new StringBuilder();
        texto.append("Olá! Vim do atendimento online (Protocolo #").append(protocoloCurto).append(").");
        if (resumo != null && !resumo.isBlank()) {
            texto.append("\nResumo do atendimento: ").append(resumo.trim());
        }

        String encoded = URLEncoder.encode(texto.toString(), StandardCharsets.UTF_8)
                .replace("+", "%20");
        return "https://wa.me/" + numeroDigits + "?text=" + encoded;
    }

    /**
     * Quando o Chatwoot está ativo junto com o WhatsApp Cloud API, o link wa.me leva uma mensagem limpa
     * contendo o código de protocolo (#XXXXXXXX). Assim que o cliente envia a mensagem no WhatsApp,
     * o webhook do Chatwoot recebe o protocolo e injeta automaticamente o resumo + histórico completo
     * do widget como Nota Privada para a equipe de atendentes.
     */
    public String montarUrlWhatsappParaChatwoot(String numeroDigits, String protocoloCurto) {
        String texto = "Olá! Vim do atendimento online e gostaria de continuar com um atendente. "
                + "(Protocolo #" + protocoloCurto + ")";
        String encoded = URLEncoder.encode(texto, StandardCharsets.UTF_8)
                .replace("+", "%20");
        return "https://wa.me/" + numeroDigits + "?text=" + encoded;
    }

    public String extrairProtocoloCurto(Conversa conversa) {
        if (conversa == null || conversa.getId() == null) {
            return "ATEND";
        }
        String raw = conversa.getId().toString().replace("-", "");
        return raw.length() >= 8 ? raw.substring(0, 8) : raw;
    }

    private String montarTranscricaoRecente(List<Mensagem> historico, String mensagemAtual) {
        List<String> linhas = new ArrayList<>();
        if (historico != null && !historico.isEmpty()) {
            int inicio = Math.max(0, historico.size() - MAX_HISTORICO_MENSAGENS);
            for (int i = inicio; i < historico.size(); i++) {
                Mensagem m = historico.get(i);
                if (m == null || m.getConteudo() == null || m.getConteudo().isBlank()) continue;
                String papel = "USUARIO".equalsIgnoreCase(m.getRemetente()) ? "Cliente" : "IA";
                linhas.add(papel + ": " + m.getConteudo().trim());
            }
        }
        if (mensagemAtual != null && !mensagemAtual.isBlank()) {
            String ultimaLinha = "Cliente: " + mensagemAtual.trim();
            if (linhas.isEmpty() || !linhas.get(linhas.size() - 1).equals(ultimaLinha)) {
                linhas.add(ultimaLinha);
            }
        }
        return String.join("\n", linhas);
    }

    private String montarResumoFallback(String nomeCliente, List<Mensagem> historico, String mensagemAtual) {
        List<String> duvidasCliente = new ArrayList<>();
        if (historico != null) {
            for (Mensagem m : historico) {
                if (m != null && "USUARIO".equalsIgnoreCase(m.getRemetente())
                        && m.getConteudo() != null && !m.getConteudo().isBlank()) {
                    duvidasCliente.add(m.getConteudo().trim());
                }
            }
        }
        if (mensagemAtual != null && !mensagemAtual.isBlank()
                && (duvidasCliente.isEmpty() || !duvidasCliente.get(duvidasCliente.size() - 1).equals(mensagemAtual.trim()))) {
            duvidasCliente.add(mensagemAtual.trim());
        }

        // Pega até as 2 últimas mensagens úteis do cliente
        StringBuilder sb = new StringBuilder();
        if (!"Visitante".equalsIgnoreCase(nomeCliente)) {
            sb.append("Cliente ").append(nomeCliente).append(" solicitou atendimento humano.");
        } else {
            sb.append("Cliente solicitou atendimento humano.");
        }

        if (!duvidasCliente.isEmpty()) {
            int from = Math.max(0, duvidasCliente.size() - 2);
            String trecho = String.join(" | ", duvidasCliente.subList(from, duvidasCliente.size()));
            sb.append(" Mensagem recente: ").append(trecho);
        }

        return limitarTamanho(sb.toString(), MAX_RESUMO_CHARS);
    }

    private String extrairNomeCliente(Conversa conversa) {
        if (conversa == null) return "Visitante";
        if (conversa.getClienteNome() != null && !conversa.getClienteNome().isBlank()) {
            return conversa.getClienteNome().trim();
        }
        if (conversa.getClienteIdentificador() != null && !conversa.getClienteIdentificador().isBlank()) {
            return conversa.getClienteIdentificador().trim();
        }
        return "Visitante";
    }

    private String limparResumo(String texto) {
        return texto.replaceAll("[*_`#]+", "")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private String limitarTamanho(String texto, int max) {
        if (texto == null) return "";
        String limpo = texto.trim();
        return limpo.length() <= max ? limpo : limpo.substring(0, max - 3) + "...";
    }
}
