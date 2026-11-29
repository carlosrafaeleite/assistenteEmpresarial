package com.assistente.empresarial.service;

import com.assistente.empresarial.model.Assistente;
import com.assistente.empresarial.model.Conversa;
import com.assistente.empresarial.model.Empresa;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class TransbordoIndividualAssistenteTest {

    @Test
    void whatsappIndividualDoAssistenteDevePrevalecerSobreGeralDaEmpresa() {
        WhatsAppTransbordoService service = new WhatsAppTransbordoService();

        Empresa empresa = new Empresa();
        empresa.setId(UUID.randomUUID());
        empresa.setNome("Empresa Geral");
        empresa.setWhatsappTransbordo("5511911111111");
        empresa.setWhatsappAtivo(true);

        Assistente assistente = new Assistente();
        assistente.setId(UUID.randomUUID());
        assistente.setNome("Assistente Vendas");
        assistente.setWhatsappTransbordo("5511999999999");
        assistente.setWhatsappAtivo(true);

        Conversa conversa = new Conversa();
        conversa.setId(UUID.randomUUID());
        conversa.setClienteNome("João");

        // 1. Com WhatsApp individual ativo -> prevalece número do assistente
        WhatsAppTransbordoService.WhatsAppTransbordoResult resIndividual =
                service.gerarTransbordoWhatsapp(empresa, assistente, conversa, List.of(), "Quero falar com humano");
        assertTrue(resIndividual.whatsappUrl().startsWith("https://wa.me/5511999999999?text="));

        // 2. Com WhatsApp individual desligado -> herda o número geral da empresa
        assistente.setWhatsappAtivo(false);
        WhatsAppTransbordoService.WhatsAppTransbordoResult resHerdado =
                service.gerarTransbordoWhatsapp(empresa, assistente, conversa, List.of(), "Quero falar com humano");
        assertTrue(resHerdado.whatsappUrl().startsWith("https://wa.me/5511911111111?text="));
    }

    @Test
    void telegramIndividualDoAssistenteDevePrevalecerSobreGeralDaEmpresa() throws Exception {
        CountDownLatch latch = new CountDownLatch(2);
        AtomicReference<String> primeiroChatId = new AtomicReference<>();
        AtomicReference<String> segundoChatId = new AtomicReference<>();

        TelegramNotificationService.TelegramTransport fakeTransport = new TelegramNotificationService.TelegramTransport() {
            @Override
            public TelegramNotificationService.TelegramDeliveryResult sendMessage(
                    String botToken, String chatId, String htmlText, String buttonText, String buttonUrl) {
                if (primeiroChatId.get() == null) {
                    primeiroChatId.set(chatId);
                } else {
                    segundoChatId.set(chatId);
                }
                latch.countDown();
                return new TelegramNotificationService.TelegramDeliveryResult(true, 200, "OK");
            }

            @Override
            public String getUpdatesRaw(String botToken) {
                return "{\"ok\":true,\"result\":[]}";
            }
        };

        TelegramNotificationService telegramService = new TelegramNotificationService(fakeTransport);

        Empresa empresa = new Empresa();
        empresa.setId(UUID.randomUUID());
        empresa.setTelegramBotToken("111111111:AAAAAAAAAAAAAAAAAAAAAAAAA");
        empresa.setTelegramChatId("-1001111111");
        empresa.setTelegramAtivo(true);

        Assistente assistente = new Assistente();
        assistente.setId(UUID.randomUUID());
        assistente.setTelegramBotToken("222222222:BBBBBBBBBBBBBBBBBBBBBBBBB");
        assistente.setTelegramChatId("-1002222222");
        assistente.setTelegramAtivo(true);

        Conversa conversa = new Conversa();
        conversa.setId(UUID.randomUUID());
        conversa.setClienteNome("Maria");

        // 1. Individual ativo -> envia para chatId do assistente
        telegramService.notificarTransbordoAssincrono(empresa, assistente, conversa, "Ajuda", true);
        Thread.sleep(80);

        // 2. Individual desligado -> herda chatId geral da empresa
        assistente.setTelegramAtivo(false);
        telegramService.notificarTransbordoAssincrono(empresa, assistente, conversa, "Ajuda 2", true);

        assertTrue(latch.await(5, TimeUnit.SECONDS));
        assertEquals("-1002222222", primeiroChatId.get());
        assertEquals("-1001111111", segundoChatId.get());
    }
}
