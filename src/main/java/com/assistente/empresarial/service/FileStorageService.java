package com.assistente.empresarial.service;

import com.assistente.empresarial.exception.BusinessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/**
 * Serviço de armazenamento de arquivos com suporte a:
 * - Disco local (app.storage.provider=local) para desenvolvimento;
 * - Object Storage compatível com S3 (app.storage.provider=s3): AWS S3, Cloudflare R2 e MinIO.
 * Inclui proteção estrita contra path traversal.
 */
@Service
public class FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);
    private static final String S3_SCHEME = "s3://";

    private final Path rootLocation;
    private final Path s3CacheDir;
    private final String provider;
    private final String s3Bucket;
    private final S3Client s3Client;

    @Autowired
    public FileStorageService(
            @Value("${app.upload.dir:./uploads}") String uploadDir,
            @Value("${app.storage.provider:local}") String storageProvider,
            @Value("${app.storage.s3.bucket:}") String s3Bucket,
            @Value("${app.storage.s3.region:us-east-1}") String s3Region,
            @Value("${app.storage.s3.endpoint:}") String s3Endpoint,
            @Value("${app.storage.s3.access-key:}") String s3AccessKey,
            @Value("${app.storage.s3.secret-key:}") String s3SecretKey) {
        this.rootLocation = Paths.get(uploadDir).toAbsolutePath().normalize();
        this.s3CacheDir = this.rootLocation.resolve(".s3-cache").normalize();
        this.provider = storageProvider != null ? storageProvider.trim().toLowerCase() : "local";
        this.s3Bucket = s3Bucket != null ? s3Bucket.trim() : "";

        try {
            Files.createDirectories(this.rootLocation);
        } catch (IOException e) {
            throw new BusinessException("Não foi possível inicializar o diretório de armazenamento de arquivos: " + e.getMessage());
        }

        if ("s3".equals(this.provider)) {
            if (this.s3Bucket.isBlank()) {
                throw new IllegalStateException("app.storage.provider=s3 exige a definição de app.storage.s3.bucket (S3_BUCKET).");
            }
            this.s3Client = buildS3Client(s3Region, s3Endpoint, s3AccessKey, s3SecretKey);
            log.info("FileStorageService inicializado em modo Object Storage S3/R2 (bucket={}, region={})", this.s3Bucket, s3Region);
        } else {
            this.s3Client = null;
        }
    }

    /**
     * Construtor de compatibilidade para testes unitários em modo local.
     */
    public FileStorageService(String uploadDir) {
        this(uploadDir, "local", "", "us-east-1", "", "", "");
    }

    /**
     * Construtor para testes unitários com S3Client mockado.
     */
    FileStorageService(String uploadDir, String s3Bucket, S3Client s3Client) {
        this.rootLocation = Paths.get(uploadDir).toAbsolutePath().normalize();
        this.s3CacheDir = this.rootLocation.resolve(".s3-cache").normalize();
        this.provider = "s3";
        this.s3Bucket = s3Bucket;
        this.s3Client = s3Client;
        try {
            Files.createDirectories(this.rootLocation);
        } catch (IOException e) {
            throw new BusinessException("Não foi possível inicializar o diretório local de cache: " + e.getMessage());
        }
    }

    public String armazenar(MultipartFile file, UUID empresaId, String nomeSalvo) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Não é permitido enviar arquivo vazio.");
        }
        if (empresaId == null) {
            throw new BusinessException("Identificador da empresa obrigatório para armazenamento.");
        }

        String nomeSeguro = sanitizarNomeArquivo(nomeSalvo);

        if (isS3Enabled()) {
            return armazenarEmS3(file, empresaId, nomeSeguro);
        }

        try {
            Path tenantDir = this.rootLocation.resolve(empresaId.toString()).normalize();
            if (!tenantDir.startsWith(this.rootLocation)) {
                throw new BusinessException("Diretório de destino inválido.");
            }
            if (!Files.exists(tenantDir)) {
                Files.createDirectories(tenantDir);
            }

            Path destino = tenantDir.resolve(nomeSeguro).normalize();
            if (!destino.startsWith(tenantDir)) {
                throw new BusinessException("Nome de arquivo inválido (tentativa de path traversal bloqueada).");
            }
            try (InputStream inputStream = file.getInputStream()) {
                Files.copy(inputStream, destino, StandardCopyOption.REPLACE_EXISTING);
            }

            return destino.toString();
        } catch (IOException e) {
            throw new BusinessException("Falha ao gravar arquivo em disco: " + e.getMessage());
        }
    }

    public Path carregar(String caminhoArquivo) {
        if (caminhoArquivo == null || caminhoArquivo.isBlank()) {
            throw new BusinessException("Caminho de arquivo inválido.");
        }
        if (caminhoArquivo.startsWith(S3_SCHEME)) {
            return baixarDeS3ParaCacheLocal(caminhoArquivo);
        }
        Path path = Paths.get(caminhoArquivo).toAbsolutePath().normalize();
        if (!path.startsWith(this.rootLocation)) {
            throw new BusinessException("Acesso a arquivo fora do diretório permitido bloqueado.");
        }
        return path;
    }

    public void excluir(String caminhoArquivo) {
        if (caminhoArquivo == null || caminhoArquivo.isBlank()) {
            return;
        }
        if (caminhoArquivo.startsWith(S3_SCHEME)) {
            excluirDeS3(caminhoArquivo);
            return;
        }
        try {
            Path path = Paths.get(caminhoArquivo).toAbsolutePath().normalize();
            if (!path.startsWith(this.rootLocation)) {
                return;
            }
            Files.deleteIfExists(path);
        } catch (IOException e) {
            log.debug("Falha ao excluir arquivo local {}: {}", caminhoArquivo, e.getMessage());
        }
    }

    public boolean isS3Enabled() {
        return "s3".equals(this.provider) && this.s3Client != null;
    }

    private String armazenarEmS3(MultipartFile file, UUID empresaId, String nomeSeguro) {
        String key = empresaId + "/" + nomeSeguro;
        try {
            PutObjectRequest request = PutObjectRequest.builder()
                    .bucket(s3Bucket)
                    .key(key)
                    .contentType(file.getContentType() != null ? file.getContentType() : "application/octet-stream")
                    .build();
            s3Client.putObject(request, RequestBody.fromBytes(file.getBytes()));
            return S3_SCHEME + s3Bucket + "/" + key;
        } catch (Exception e) {
            throw new BusinessException("Falha ao enviar arquivo para Object Storage S3/R2: " + e.getMessage());
        }
    }

    private Path baixarDeS3ParaCacheLocal(String s3Uri) {
        if (s3Client == null) {
            throw new BusinessException("Object Storage S3/R2 não configurado para leitura do arquivo.");
        }
        String[] bucketAndKey = parseS3Uri(s3Uri);
        try {
            Files.createDirectories(s3CacheDir);
            String nomeCache = sanitizarNomeArquivo(bucketAndKey[1].replace("/", "_"));
            Path destino = s3CacheDir.resolve(nomeCache).normalize();
            if (!destino.startsWith(s3CacheDir)) {
                throw new BusinessException("Caminho de cache S3 inválido.");
            }
            GetObjectRequest getReq = GetObjectRequest.builder()
                    .bucket(bucketAndKey[0])
                    .key(bucketAndKey[1])
                    .build();
            try (InputStream is = s3Client.getObject(getReq)) {
                Files.copy(is, destino, StandardCopyOption.REPLACE_EXISTING);
            }
            return destino;
        } catch (Exception e) {
            throw new BusinessException("Falha ao baixar arquivo do Object Storage S3/R2: " + e.getMessage());
        }
    }

    private void excluirDeS3(String s3Uri) {
        if (s3Client == null) {
            return;
        }
        try {
            String[] bucketAndKey = parseS3Uri(s3Uri);
            s3Client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(bucketAndKey[0])
                    .key(bucketAndKey[1])
                    .build());
        } catch (Exception e) {
            log.warn("Falha ao excluir objeto S3 {}: {}", s3Uri, e.getMessage());
        }
    }

    private String[] parseS3Uri(String s3Uri) {
        String semPrefixo = s3Uri.substring(S3_SCHEME.length());
        int slash = semPrefixo.indexOf('/');
        if (slash <= 0 || slash >= semPrefixo.length() - 1) {
            throw new BusinessException("URI S3 inválida: " + s3Uri);
        }
        return new String[]{semPrefixo.substring(0, slash), semPrefixo.substring(slash + 1)};
    }

    private S3Client buildS3Client(String region, String endpoint, String accessKey, String secretKey) {
        S3ClientBuilder builder = S3Client.builder()
                .region(Region.of(region != null && !region.isBlank() ? region.trim() : "us-east-1"));

        if (accessKey != null && !accessKey.isBlank() && secretKey != null && !secretKey.isBlank()) {
            builder.credentialsProvider(StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(accessKey.trim(), secretKey.trim())));
        } else {
            builder.credentialsProvider(DefaultCredentialsProvider.create());
        }

        if (endpoint != null && !endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint.trim()))
                    .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build());
        }

        return builder.build();
    }

    private String sanitizarNomeArquivo(String nome) {
        if (nome == null || nome.isBlank()) {
            return UUID.randomUUID() + "_arquivo";
        }
        String apenasNome = Paths.get(nome).getFileName().toString();
        String limpo = apenasNome.replaceAll("[^a-zA-Z0-9._-]", "_").replaceAll("\\.\\.+", ".");
        if (limpo.isBlank() || limpo.equals(".") || limpo.equals("..")) {
            return UUID.randomUUID() + "_arquivo";
        }
        return limpo;
    }
}
