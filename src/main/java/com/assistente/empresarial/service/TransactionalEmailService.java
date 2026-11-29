package com.assistente.empresarial.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Serviço de E-mail Transacional (compatível com Resend SMTP, AWS SES, Postmark, SendGrid ou Gmail).
 * - Quando app.mail.enabled=false (dev/testes), registra apenas o evento com segurança sem falhar o fluxo.
 */
@Service
public class TransactionalEmailService {

    private static final Logger log = LoggerFactory.getLogger(TransactionalEmailService.class);

    private final JavaMailSender mailSender;

    @Value("${app.mail.enabled:false}")
    private boolean mailEnabled = false;

    @Value("${app.mail.from:no-reply@aifast.com.br}")
    private String fromAddress = "no-reply@aifast.com.br";

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendBaseUrl = "http://localhost:5173";

    @Autowired
    public TransactionalEmailService(@Autowired(required = false) JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    public TransactionalEmailService() {
        this(null);
    }

    public void enviarVerificacaoEmail(String destinoEmail, String nomeUsuario, String tokenPlano) {
        String link = frontendBaseUrl + "/verificar-email?token=" + urlEncode(tokenPlano);
        String assunto = "Confirme seu e-mail no aifast";
        String corpo = String.format(
                "Olá %s,\n\n" +
                "Bem-vindo ao aifast! Para ativar completamente sua conta, confirme seu e-mail clicando no link abaixo (válido por 24 horas):\n\n" +
                "%s\n\n" +
                "Se você não solicitou este cadastro, ignore esta mensagem.\n\n" +
                "Equipe aifast",
                nomeUsuario != null ? nomeUsuario : "",
                link
        );
        enviar(destinoEmail, assunto, corpo, "VERIFICACAO_EMAIL");
    }

    public void enviarRecuperacaoSenha(String destinoEmail, String nomeUsuario, String tokenPlano) {
        String link = frontendBaseUrl + "/redefinir-senha?token=" + urlEncode(tokenPlano);
        String assunto = "Redefinição de senha — aifast";
        String corpo = String.format(
                "Olá %s,\n\n" +
                "Recebemos uma solicitação para redefinir a senha da sua conta no aifast.\n" +
                "Use o link abaixo em até 30 minutos para criar uma nova senha:\n\n" +
                "%s\n\n" +
                "Se você não solicitou a troca de senha, ignore este e-mail — sua senha atual permanece segura.\n\n" +
                "Equipe aifast",
                nomeUsuario != null ? nomeUsuario : "",
                link
        );
        enviar(destinoEmail, assunto, corpo, "RECUPERACAO_SENHA");
    }

    public void enviarAlertaCreditosBaixos(String destinoEmail, String nomeEmpresa, long creditosRestantes) {
        String link = frontendBaseUrl + "/dashboard/plano";
        String assunto = "Aviso: créditos de tokens baixos — " + (nomeEmpresa != null ? nomeEmpresa : "aifast");
        String corpo = String.format(
                "Olá,\n\n" +
                "O saldo de créditos de tokens da empresa %s atingiu %d tokens restantes.\n" +
                "Recarregue seus créditos para evitar interrupções no atendimento do chat:\n\n" +
                "%s\n\n" +
                "Equipe aifast",
                nomeEmpresa != null ? nomeEmpresa : "",
                creditosRestantes,
                link
        );
        enviar(destinoEmail, assunto, corpo, "ALERTA_CREDITOS_BAIXOS");
    }

    private void enviar(String destino, String assunto, String corpo, String tipo) {
        if (destino == null || destino.isBlank()) {
            return;
        }
        if (!mailEnabled || mailSender == null) {
            log.info("[MAIL-SIMULADO] tipo={} destino={} assunto='{}' (defina app.mail.enabled=true e credenciais SMTP para envio real)",
                    tipo, destino, assunto);
            return;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(destino.trim());
            message.setSubject(assunto);
            message.setText(corpo);
            mailSender.send(message);
            log.info("E-mail transacional enviado com sucesso: tipo={} destino={}", tipo, destino);
        } catch (Exception e) {
            log.error("Falha ao enviar e-mail transacional tipo={} para {}: {}", tipo, destino, e.getMessage());
        }
    }

    private String urlEncode(String val) {
        return URLEncoder.encode(val != null ? val : "", StandardCharsets.UTF_8);
    }
}
