package com.assistente.empresarial.repository;

import com.assistente.empresarial.model.ChatTrace;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Repositório híbrido (Banco PostgreSQL + Buffer L1 em memória) para armazenamento e consulta
 * persistente de traces de execução de IA (ChatTrace).
 */
@Repository
public class ChatTraceRepository {

    private static final Logger log = LoggerFactory.getLogger(ChatTraceRepository.class);
    private static final int MAX_TRACES_HISTORY = 500;

    private final Deque<ChatTrace> traceBuffer = new ConcurrentLinkedDeque<>();
    private final ChatTraceJpaRepository jpaRepository;

    @Autowired
    public ChatTraceRepository(@Autowired(required = false) ChatTraceJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    public ChatTraceRepository() {
        this.jpaRepository = null;
    }

    public void save(ChatTrace trace) {
        if (trace == null) return;
        traceBuffer.addFirst(trace);
        while (traceBuffer.size() > MAX_TRACES_HISTORY) {
            traceBuffer.pollLast();
        }
        if (jpaRepository != null) {
            try {
                jpaRepository.save(trace);
            } catch (Exception e) {
                log.warn("Não foi possível persistir ChatTrace no banco PostgreSQL: {}", e.getMessage());
            }
        }
    }

    public List<ChatTrace> findRecent(int limit) {
        int max = limit > 0 ? limit : 50;
        if (jpaRepository != null) {
            try {
                List<ChatTrace> fromDb = jpaRepository.findAllByOrderByTimestampDesc(PageRequest.of(0, max));
                if (fromDb != null && !fromDb.isEmpty()) {
                    return fromDb;
                }
            } catch (Exception e) {
                log.debug("Fallback para buffer em memória ao consultar traces recentes: {}", e.getMessage());
            }
        }
        int count = Math.min(max, traceBuffer.size());
        List<ChatTrace> list = new ArrayList<>(count);
        int i = 0;
        for (ChatTrace t : traceBuffer) {
            if (i++ >= count) break;
            list.add(t);
        }
        return list;
    }

    public Collection<ChatTrace> findAll() {
        if (jpaRepository != null) {
            try {
                List<ChatTrace> fromDb = jpaRepository.findAllByOrderByTimestampDesc(PageRequest.of(0, 5000));
                if (fromDb != null && !fromDb.isEmpty()) {
                    return fromDb;
                }
            } catch (Exception e) {
                log.debug("Fallback para buffer em memória ao consultar todos os traces: {}", e.getMessage());
            }
        }
        return traceBuffer;
    }

    public List<ChatTrace> findRecentByEmpresaId(UUID empresaId, int limit) {
        if (empresaId == null) {
            return Collections.emptyList();
        }
        int max = limit > 0 ? limit : 50;
        if (jpaRepository != null) {
            try {
                List<ChatTrace> fromDb = jpaRepository.findByEmpresaIdOrderByTimestampDesc(empresaId, PageRequest.of(0, max));
                if (fromDb != null && !fromDb.isEmpty()) {
                    return fromDb;
                }
            } catch (Exception e) {
                log.debug("Fallback para buffer em memória ao consultar traces da empresa {}: {}", empresaId, e.getMessage());
            }
        }
        List<ChatTrace> list = new ArrayList<>();
        for (ChatTrace t : traceBuffer) {
            if (empresaId.equals(t.getEmpresaId())) {
                list.add(t);
                if (list.size() >= max) break;
            }
        }
        return list;
    }

    public List<ChatTrace> findAllByEmpresaId(UUID empresaId) {
        return findRecentByEmpresaId(empresaId, MAX_TRACES_HISTORY);
    }

    public List<ChatTrace> findByPeriod(UUID empresaId, java.time.LocalDateTime inicio, java.time.LocalDateTime fim) {
        if (jpaRepository != null) {
            try {
                List<ChatTrace> fromDb = (empresaId != null)
                        ? jpaRepository.findByEmpresaIdAndTimestampBetweenOrderByTimestampAsc(empresaId, inicio, fim)
                        : jpaRepository.findByTimestampBetweenOrderByTimestampAsc(inicio, fim);
                if (fromDb != null && !fromDb.isEmpty()) {
                    return fromDb;
                }
            } catch (Exception e) {
                log.debug("Fallback para buffer em memória ao consultar traces por período: {}", e.getMessage());
            }
        }
        List<ChatTrace> result = new ArrayList<>();
        for (ChatTrace t : traceBuffer) {
            if (t.getTimestamp() == null) continue;
            if (empresaId != null && !empresaId.equals(t.getEmpresaId())) continue;
            if (!t.getTimestamp().isBefore(inicio) && !t.getTimestamp().isAfter(fim)) {
                result.add(t);
            }
        }
        result.sort(java.util.Comparator.comparing(ChatTrace::getTimestamp));
        return result;
    }
}
