package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.FuncionarioPermissoesRequestDTO;
import com.assistente.empresarial.dto.FuncionarioRequestDTO;
import com.assistente.empresarial.dto.FuncionarioResponseDTO;
import com.assistente.empresarial.enuns.PermissaoFuncionario;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.exception.ResourceNotFoundException;
import com.assistente.empresarial.model.Assistente;
import com.assistente.empresarial.model.Empresa;
import com.assistente.empresarial.model.Funcionario;
import com.assistente.empresarial.model.Usuario;
import com.assistente.empresarial.repository.AssistenteRepository;
import com.assistente.empresarial.repository.EmpresaRepository;
import com.assistente.empresarial.repository.FuncionarioRepository;
import com.assistente.empresarial.repository.UsuarioRepository;
import com.assistente.empresarial.security.TenantContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class FuncionarioService {

    private final FuncionarioRepository funcionarioRepository;
    private final EmpresaRepository empresaRepository;
    private final UsuarioRepository usuarioRepository;
    private final AssistenteRepository assistenteRepository;
    private final PasswordEncoder passwordEncoder;

    @Autowired
    public FuncionarioService(FuncionarioRepository funcionarioRepository,
                              EmpresaRepository empresaRepository,
                              @Autowired(required = false) UsuarioRepository usuarioRepository,
                              @Autowired(required = false) AssistenteRepository assistenteRepository,
                              PasswordEncoder passwordEncoder) {
        this.funcionarioRepository = funcionarioRepository;
        this.empresaRepository = empresaRepository;
        this.usuarioRepository = usuarioRepository;
        this.assistenteRepository = assistenteRepository;
        this.passwordEncoder = passwordEncoder;
    }

    private Empresa getEmpresaAtual() {
        UUID tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            throw new BusinessException("Contexto da empresa não identificado.");
        }
        return empresaRepository.findById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa do tenant atual não encontrada."));
    }

    public List<FuncionarioResponseDTO> listarDaEmpresa() {
        Empresa empresaAtual = getEmpresaAtual();
        return funcionarioRepository.findByEmpresa(empresaAtual)
                .stream()
                .map(this::toResponseDTO)
                .collect(Collectors.toList());
    }

    public FuncionarioResponseDTO buscarDtoPorId(Long id) {
        return toResponseDTO(buscarPorId(id));
    }

    public Funcionario buscarPorId(Long id) {
        Empresa empresaAtual = getEmpresaAtual();
        return funcionarioRepository.findById(id)
                .filter(f -> f.getEmpresa().getId().equals(empresaAtual.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Funcionário não encontrado ou não pertence a esta empresa."));
    }

    public List<Map<String, String>> listarPermissoesDisponiveis() {
        List<Map<String, String>> lista = new ArrayList<>();
        for (PermissaoFuncionario p : PermissaoFuncionario.values()) {
            Map<String, String> item = new LinkedHashMap<>();
            item.put("codigo", p.name());
            item.put("titulo", p.getTitulo());
            item.put("descricao", p.getDescricao());
            lista.add(item);
        }
        return lista;
    }

    @Transactional
    public FuncionarioResponseDTO criar(FuncionarioRequestDTO dto) {
        Empresa empresaAtual = getEmpresaAtual();
        if (dto.getSenha() == null || dto.getSenha().trim().isEmpty()) {
            throw new BusinessException("A senha é obrigatória para cadastrar um novo funcionário.");
        }

        String emailNorm = dto.getEmail().trim().toLowerCase();
        validarEmailDisponivel(emailNorm, null);

        String senhaHash = passwordEncoder.encode(dto.getSenha().trim());

        Funcionario funcionario = new Funcionario();
        funcionario.setNome(dto.getNome().trim());
        funcionario.setEmail(emailNorm);
        funcionario.setSenha(senhaHash);
        funcionario.setEmpresa(empresaAtual);
        funcionario.setAtivo(dto.getAtivo() == null || dto.getAtivo());

        // Permissão inicial padrão: Atendimento Humano se nenhuma foi informada
        if (dto.getPermissoes() != null) {
            funcionario.setPermissoesList(dto.getPermissoes());
        } else {
            funcionario.setPermissoesList(List.of(PermissaoFuncionario.ATENDIMENTO_HUMANO.name()));
        }

        boolean todos = dto.getAcessoTodosAssistentes() == null || dto.getAcessoTodosAssistentes();
        funcionario.setAcessoTodosAssistentes(todos);
        if (!todos) {
            funcionario.setAssistentesPermitidosList(filtrarAssistentesDaEmpresa(empresaAtual.getId(), dto.getAssistentesPermitidos()));
        } else {
            funcionario.setAssistentesPermitidosList(null);
        }

        Funcionario salvo = funcionarioRepository.save(funcionario);
        sincronizarUsuarioLogin(salvo, null);
        return toResponseDTO(salvo);
    }

    @Transactional
    public FuncionarioResponseDTO atualizar(Long id, FuncionarioRequestDTO dto) {
        Funcionario funcionario = buscarPorId(id);
        String emailAnterior = funcionario.getEmail();
        String emailNovo = dto.getEmail().trim().toLowerCase();

        if (!emailNovo.equalsIgnoreCase(emailAnterior)) {
            validarEmailDisponivel(emailNovo, emailAnterior);
        }

        funcionario.setNome(dto.getNome().trim());
        funcionario.setEmail(emailNovo);

        if (dto.getSenha() != null && !dto.getSenha().trim().isEmpty()) {
            funcionario.setSenha(passwordEncoder.encode(dto.getSenha().trim()));
        }
        if (dto.getAtivo() != null) {
            funcionario.setAtivo(dto.getAtivo());
        }
        if (dto.getPermissoes() != null) {
            funcionario.setPermissoesList(dto.getPermissoes());
        }
        if (dto.getAcessoTodosAssistentes() != null) {
            boolean todos = dto.getAcessoTodosAssistentes();
            funcionario.setAcessoTodosAssistentes(todos);
            if (!todos) {
                funcionario.setAssistentesPermitidosList(
                        filtrarAssistentesDaEmpresa(funcionario.getEmpresa().getId(), dto.getAssistentesPermitidos())
                );
            } else {
                funcionario.setAssistentesPermitidosList(null);
            }
        } else if (dto.getAssistentesPermitidos() != null && !funcionario.isAcessoTodosAssistentes()) {
            funcionario.setAssistentesPermitidosList(
                    filtrarAssistentesDaEmpresa(funcionario.getEmpresa().getId(), dto.getAssistentesPermitidos())
            );
        }

        Funcionario salvo = funcionarioRepository.save(funcionario);
        sincronizarUsuarioLogin(salvo, emailAnterior);
        return toResponseDTO(salvo);
    }

    @Transactional
    public FuncionarioResponseDTO atualizarPermissoes(Long id, FuncionarioPermissoesRequestDTO request) {
        Funcionario funcionario = buscarPorId(id);
        if (request == null) {
            throw new BusinessException("Dados de permissões não informados.");
        }

        if (request.getPermissoes() != null) {
            funcionario.setPermissoesList(request.getPermissoes());
        }
        if (request.getAtivo() != null) {
            funcionario.setAtivo(request.getAtivo());
        }
        boolean todos = request.getAcessoTodosAssistentes() == null
                ? funcionario.isAcessoTodosAssistentes()
                : request.getAcessoTodosAssistentes();
        funcionario.setAcessoTodosAssistentes(todos);

        if (!todos) {
            List<UUID> validos = filtrarAssistentesDaEmpresa(
                    funcionario.getEmpresa().getId(),
                    request.getAssistentesPermitidos()
            );
            funcionario.setAssistentesPermitidosList(validos);
        } else {
            funcionario.setAssistentesPermitidosList(null);
        }

        Funcionario salvo = funcionarioRepository.save(funcionario);
        sincronizarUsuarioLogin(salvo, salvo.getEmail());
        return toResponseDTO(salvo);
    }

    @Transactional
    public void excluir(Long id) {
        Funcionario funcionario = buscarPorId(id);
        String email = funcionario.getEmail();
        UUID empresaId = funcionario.getEmpresa().getId();

        funcionarioRepository.delete(funcionario);

        if (usuarioRepository != null && email != null) {
            buscarUsuarioPorEmail(email)
                    .filter(u -> empresaId.equals(u.getEmpresaId()) && !"ADMIN".equalsIgnoreCase(u.getPerfil()))
                    .ifPresent(usuarioRepository::delete);
        }
    }

    private void validarEmailDisponivel(String emailNovo, String emailAtualIgnorar) {
        if (usuarioRepository != null) {
            Optional<Usuario> existente = buscarUsuarioPorEmail(emailNovo);
            if (existente.isPresent()
                    && (emailAtualIgnorar == null || !existente.get().getEmail().equalsIgnoreCase(emailAtualIgnorar))) {
                throw new BusinessException("Já existe um usuário cadastrado com este e-mail.");
            }
        }
    }

    private void sincronizarUsuarioLogin(Funcionario funcionario, String emailAnterior) {
        if (usuarioRepository == null || funcionario == null || funcionario.getEmpresa() == null) {
            return;
        }
        UUID empresaId = funcionario.getEmpresa().getId();
        Optional<Usuario> usuarioOpt = Optional.empty();
        if (emailAnterior != null && !emailAnterior.isBlank()) {
            usuarioOpt = buscarUsuarioPorEmail(emailAnterior)
                    .filter(u -> empresaId.equals(u.getEmpresaId()) && !"ADMIN".equalsIgnoreCase(u.getPerfil()));
        }
        if (usuarioOpt.isEmpty()) {
            usuarioOpt = buscarUsuarioPorEmail(funcionario.getEmail())
                    .filter(u -> empresaId.equals(u.getEmpresaId()) && !"ADMIN".equalsIgnoreCase(u.getPerfil()));
        }

        Usuario usuario = usuarioOpt.orElseGet(Usuario::new);
        usuario.setEmpresaId(empresaId);
        usuario.setNome(funcionario.getNome());
        usuario.setEmail(funcionario.getEmail());
        usuario.setSenha(funcionario.getSenha());
        usuario.setPerfil("FUNCIONARIO");
        usuario.setStatus(funcionario.isAtivo());
        usuario.setEmailVerificado(true);
        usuario.setPermissoesRaw(funcionario.getPermissoesRaw());
        usuario.setAcessoTodosAssistentes(funcionario.isAcessoTodosAssistentes());
        usuario.setAssistentesPermitidosRaw(funcionario.getAssistentesPermitidosRaw());
        usuario.setUpdatedAt(LocalDateTime.now());
        usuarioRepository.save(usuario);
    }

    private Optional<Usuario> buscarUsuarioPorEmail(String email) {
        if (usuarioRepository == null || email == null || email.isBlank()) {
            return Optional.empty();
        }
        Optional<Usuario> found = usuarioRepository.findByEmailIgnoreCase(email.trim());
        return found.isPresent() ? found : usuarioRepository.findByEmail(email.trim());
    }

    private List<UUID> filtrarAssistentesDaEmpresa(UUID empresaId, List<UUID> solicitados) {
        if (solicitados == null || solicitados.isEmpty()) {
            return new ArrayList<>();
        }
        if (assistenteRepository == null) {
            return new ArrayList<>(solicitados);
        }
        Set<UUID> validosEmpresa = assistenteRepository.findByEmpresaId(empresaId)
                .stream()
                .map(Assistente::getId)
                .collect(Collectors.toSet());
        return solicitados.stream()
                .filter(validosEmpresa::contains)
                .distinct()
                .collect(Collectors.toList());
    }

    private FuncionarioResponseDTO toResponseDTO(Funcionario f) {
        FuncionarioResponseDTO dto = new FuncionarioResponseDTO();
        dto.setId(f.getId());
        dto.setNome(f.getNome());
        dto.setEmail(f.getEmail());
        dto.setAtivo(f.isAtivo());
        dto.setPermissoes(f.getPermissoesList());
        dto.setAcessoTodosAssistentes(f.isAcessoTodosAssistentes());
        dto.setAssistentesPermitidos(f.getAssistentesPermitidosList());
        return dto;
    }
}
