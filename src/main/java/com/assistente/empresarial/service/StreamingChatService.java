package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.FallbackResult;
import com.assistente.empresarial.dto.StreamChunkDTO;
import com.assistente.empresarial.enuns.LlmProvider;
import com.assistente.empresarial.model.Conversa;
import com.assistente.empresarial.model.Mensagem;
import com.assistente.empresarial.repository.ConversaRepository;
import com.assistente.empresarial.repository.MensagemRepository;
import com.assistente.empresarial.service.llm.LlmRouterService;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.model.StreamingResponseHandler;
import dev.langchain4j.model.chat.StreamingChatLanguageModel;
import dev.langchain4j.model.ollama.OllamaStreamingChatModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import dev.langchain4j.model.output.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Serviço de Streaming de Respostas (Server-Sent Events - SSE).
 * - Transmissão token-a-token em tempo real para o widget web e chat.
 * - Integração nativa com StreamingChatLanguageModel (OpenAI e Ollama) e fallback resiliente multi-provedor.
 * - Encerramento ordenado e persistência do histórico completo ao final da transmissão.
 */
@Service
public class StreamingChatService {

    private static final Logger log = LoggerFactory.getLogger(StreamingChatService.class);

    @Value("${openai.api-key:}")
    private String openAiApiKey;

    @Value("${openai.chat-model:gpt-4o-mini}")
    private String openAiChatModel;

    @Value("${ollama.base-url:http://localhost:11434}")
    private String ollamaBaseUrl;

    @Value("${ollama.chat-model:llama3.2}")
    private String ollamaChatModel;

    @Value("${ollama.num-ctx:4096}")
    private Integer ollamaNumCtx;

    private final LlmRouterService routerService;
    private final MensagemRepository mensagemRepository;
    private final ConversaRepository conversaRepository;
    private final ResilientLlmService resilientLlmService;

    @Autowired
    public StreamingChatService(LlmRouterService routerService,
                                MensagemRepository mensagemRepository,
                                ConversaRepository conversaRepository,
                                @Autowired(required = false) ResilientLlmService resilientLlmService) {
        this.routerService = routerService;
        this.mensagemRepository = mensagemRepository;
        this.conversaRepository = conversaRepository;
        this.resilientLlmService = resilientLlmService;
    }

    public StreamingChatService(LlmRouterService routerService,
                                MensagemRepository mensagemRepository,
                                ConversaRepository conversaRepository) {
        this(routerService, mensagemRepository, conversaRepository, null);
    }

    /**
     * Executa streaming de resposta da LLM diretamente no SseEmitter fornecido.
     */
    public void streamResponse(List<ChatMessage> messages,
                               Conversa conversa,
                               List<String> fontes,
                               SseEmitter emitter) {
        streamResponse(messages, conversa, fontes, emitter, null);
    }

    /**
     * Executa streaming de resposta da LLM com callback ao concluir (para contabilização de tokens de saída e cache).
     */
    public void streamResponse(List<ChatMessage> messages,
                               Conversa conversa,
                               List<String> fontes,
                               SseEmitter emitter,
                               Consumer<String> onCompleteCallback) {

        StreamingChatLanguageModel streamingModel = resolveStreamingModel();

        if (streamingModel == null) {
            log.debug("Nenhum modelo de streaming nativo ativo para o provedor atual. Utilizando streaming resiliente por chunks.");
            streamSimulado(messages, conversa, fontes, emitter, onCompleteCallback);
            return;
        }

        StringBuilder fullTextBuilder = new StringBuilder();

        // Envia evento inicial de fontes recuperadas no RAG
        if (fontes != null && !fontes.isEmpty()) {
            sendSseEvent(emitter, "fontes", StreamChunkDTO.fontes(Map.of("fontes", fontes)));
        }

        try {
            streamingModel.generate(messages, new StreamingResponseHandler<AiMessage>() {
                @Override
                public void onNext(String token) {
                    fullTextBuilder.append(token);
                    sendSseEvent(emitter, "token", StreamChunkDTO.token(token));
                }

                @Override
                public void onComplete(Response<AiMessage> response) {
                    String fullResponse = fullTextBuilder.toString().trim();
                    log.info("Streaming concluído com sucesso. Tamanho gerado: {} chars", fullResponse.length());

                    salvarRespostaIA(conversa, fullResponse, fontes);
                    notificarConclusao(onCompleteCallback, fullResponse);

                    sendSseEvent(emitter, "done", StreamChunkDTO.done(Map.of(
                            "conversaId", conversa.getId(),
                            "status", conversa.getStatus().name()
                    )));
                    emitter.complete();
                }

                @Override
                public void onError(Throwable error) {
                    log.warn("Erro no streaming nativo: {}. Acionando fallback resiliente...", error.getMessage());
                    if (fullTextBuilder.isEmpty() && resilientLlmService != null) {
                        streamSimulado(messages, conversa, fontes, emitter, onCompleteCallback);
                    } else {
                        sendSseEvent(emitter, "error", StreamChunkDTO.error("Ocorreu uma instabilidade na transmissão."));
                        emitter.completeWithError(error);
                    }
                }
            });
        } catch (Exception e) {
            log.warn("Falha ao iniciar streaming nativo: {}. Acionando fallback resiliente...", e.getMessage());
            streamSimulado(messages, conversa, fontes, emitter, onCompleteCallback);
        }
    }

    private void streamSimulado(List<ChatMessage> messages,
                                Conversa conversa,
                                List<String> fontes,
                                SseEmitter emitter,
                                Consumer<String> onCompleteCallback) {
        CompletableFuture.runAsync(() -> {
            try {
                if (fontes != null && !fontes.isEmpty()) {
                    sendSseEvent(emitter, "fontes", StreamChunkDTO.fontes(Map.of("fontes", fontes)));
                }

                String text;
                if (resilientLlmService != null) {
                    FallbackResult fallbackResult = resilientLlmService.generateWithFallback(messages);
                    text = fallbackResult.getResponse().content().text();
                } else {
                    Response<AiMessage> response = routerService.getActiveModel().generate(messages);
                    text = response.content().text();
                }

                // Divide em pequenas palavras simulando fluidez rápida de streaming
                String[] words = text.split("(?<=\\s)");
                for (String word : words) {
                    sendSseEvent(emitter, "token", StreamChunkDTO.token(word));
                    Thread.sleep(20);
                }

                salvarRespostaIA(conversa, text, fontes);
                notificarConclusao(onCompleteCallback, text);

                sendSseEvent(emitter, "done", StreamChunkDTO.done(Map.of(
                        "conversaId", conversa.getId(),
                        "status", conversa.getStatus().name()
                )));
                emitter.complete();
            } catch (Exception e) {
                log.error("Erro no streaming simulado: {}", e.getMessage(), e);
                sendSseEvent(emitter, "error", StreamChunkDTO.error("Ocorreu uma instabilidade temporária ao processar a resposta."));
                emitter.completeWithError(e);
            }
        });
    }

    private void notificarConclusao(Consumer<String> onCompleteCallback, String fullResponse) {
        if (onCompleteCallback == null) {
            return;
        }
        try {
            onCompleteCallback.accept(fullResponse);
        } catch (Exception e) {
            log.warn("Falha ao executar pós-processamento de streaming: {}", e.getMessage());
        }
    }

    private void salvarRespostaIA(Conversa conversa, String respostaTexto, List<String> fontes) {
        try {
            Mensagem msgAssistente = new Mensagem(conversa.getId(), "ASSISTENTE", respostaTexto);
            if (fontes != null && !fontes.isEmpty()) {
                msgAssistente.setFontes(String.join(", ", fontes));
            }
            mensagemRepository.save(msgAssistente);

            conversa.setUpdatedAt(LocalDateTime.now());
            conversaRepository.save(conversa);
        } catch (Exception e) {
            log.error("Erro ao salvar mensagem gerada por streaming no banco: {}", e.getMessage(), e);
        }
    }

    private StreamingChatLanguageModel resolveStreamingModel() {
        LlmProvider active = routerService.getActiveProvider();

        if (active == LlmProvider.OPENAI && openAiApiKey != null && !openAiApiKey.trim().isEmpty() && !openAiApiKey.equalsIgnoreCase("sua-chave-aqui")) {
            return OpenAiStreamingChatModel.builder()
                    .apiKey(openAiApiKey.trim())
                    .modelName(openAiChatModel)
                    .timeout(Duration.ofSeconds(60))
                    .build();
        }

        if (active == LlmProvider.OLLAMA && ollamaBaseUrl != null && !ollamaBaseUrl.trim().isEmpty()) {
            int ctx = (ollamaNumCtx != null && ollamaNumCtx > 0) ? ollamaNumCtx : 4096;
            return OllamaStreamingChatModel.builder()
                    .baseUrl(ollamaBaseUrl)
                    .modelName(ollamaChatModel)
                    .numCtx(ctx)
                    .timeout(Duration.ofSeconds(120))
                    .build();
        }

        return null;
    }

    private void sendSseEvent(SseEmitter emitter, String eventName, Object data) {
        try {
            emitter.send(SseEmitter.event().name(eventName).data(data));
        } catch (IOException e) {
            log.warn("Falha de I/O no envio de evento SSE (cliente pode ter desconectado): {}", e.getMessage());
        }
    }
}
