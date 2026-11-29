package com.assistente.empresarial.service;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

@Service
public class LocalStorageService {

    // Diretório base na máquina/servidor onde os ficheiros serão guardados
    private final Path raizUploads = Paths.get("uploads").toAbsolutePath().normalize();

    public LocalStorageService() {
        try {
            Files.createDirectories(raizUploads);
        } catch (IOException e) {
            throw new RuntimeException("Não foi possível inicializar a pasta de armazenamento local!", e);
        }
    }

    public String fazerUpload(UUID empresaId, MultipartFile file) {
        try {
            // Cria a pasta da empresa caso não exista: uploads/{empresaId}/
            Path pastaEmpresa = raizUploads.resolve(empresaId.toString()).normalize();
            if (!pastaEmpresa.startsWith(raizUploads)) {
                throw new SecurityException("Diretório da empresa inválido.");
            }
            Files.createDirectories(pastaEmpresa);

            String nomeOriginal = file.getOriginalFilename();
            String apenasNome = (nomeOriginal != null && !nomeOriginal.isBlank())
                    ? Paths.get(nomeOriginal).getFileName().toString()
                    : "arquivo.pdf";
            String nomeSanitizado = apenasNome.replaceAll("[^a-zA-Z0-9._-]", "_").replaceAll("\\.\\.+", ".");
            String nomeUnico = UUID.randomUUID() + "_" + nomeSanitizado;

            Path caminhoCompleto = pastaEmpresa.resolve(nomeUnico).normalize();
            if (!caminhoCompleto.startsWith(pastaEmpresa)) {
                throw new SecurityException("Tentativa de path traversal bloqueada.");
            }

            // Copia o ficheiro para o destino
            try (InputStream inputStream = file.getInputStream()) {
                Files.copy(inputStream, caminhoCompleto, StandardCopyOption.REPLACE_EXISTING);
            }

            // Retorna o caminho relativo que será guardado na base de dados
            return empresaId.toString() + "/" + nomeUnico;

        } catch (Exception e) {
            throw new RuntimeException("Erro ao guardar o ficheiro localmente: " + e.getMessage(), e);
        }
    }

    public InputStream descarregar(String caminhoRelativo) {
        try {
            Path caminhoCompleto = raizUploads.resolve(caminhoRelativo).normalize();
            if (!caminhoCompleto.startsWith(raizUploads)) {
                throw new SecurityException("Acesso fora do diretório de uploads bloqueado.");
            }
            return Files.newInputStream(caminhoCompleto);
        } catch (IOException e) {
            throw new RuntimeException("Erro ao ler o ficheiro do disco: " + e.getMessage(), e);
        }
    }

    public void excluir(String caminhoRelativo) {
        try {
            Path caminhoCompleto = raizUploads.resolve(caminhoRelativo).normalize();
            if (!caminhoCompleto.startsWith(raizUploads)) {
                throw new SecurityException("Exclusão fora do diretório de uploads bloqueada.");
            }
            Files.deleteIfExists(caminhoCompleto);
        } catch (IOException e) {
            throw new RuntimeException("Erro ao eliminar o ficheiro do disco: " + e.getMessage(), e);
        }
    }
}