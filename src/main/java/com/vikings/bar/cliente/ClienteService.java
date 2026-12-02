package com.vikings.bar.cliente;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vikings.bar.cliente.ClienteDtos.ClienteRequest;
import com.vikings.bar.cliente.ClienteDtos.ClienteResponse;
import com.vikings.bar.common.Cpf;
import com.vikings.bar.common.exception.BusinessException;
import com.vikings.bar.common.exception.ResourceNotFoundException;
import com.vikings.bar.conta.ContaRepository;

@Service
public class ClienteService {

    private final ClienteMembroRepository repository;
    private final ContaRepository contaRepository;

    public ClienteService(ClienteMembroRepository repository, ContaRepository contaRepository) {
        this.repository = repository;
        this.contaRepository = contaRepository;
    }

    @Transactional(readOnly = true)
    public List<ClienteResponse> listar() {
        return repository.findAllByOrderByNomeAsc().stream().map(ClienteResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public ClienteResponse buscar(Long id) {
        return ClienteResponse.from(buscarEntidade(id));
    }

    @Transactional
    public ClienteResponse criar(ClienteRequest req) {
        String cpf = validarCpf(req.cpf());
        if (repository.existsByCpf(cpf)) {
            throw new BusinessException("Já existe um cliente com este CPF.");
        }
        ClienteMembro c = new ClienteMembro(req.nome().trim(), cpf, telefone(req.telefone()));
        return ClienteResponse.from(repository.save(c));
    }

    @Transactional
    public ClienteResponse atualizar(Long id, ClienteRequest req) {
        ClienteMembro c = buscarEntidade(id);
        String cpf = validarCpf(req.cpf());
        if (repository.existsByCpfAndIdNot(cpf, id)) {
            throw new BusinessException("Já existe um cliente com este CPF.");
        }
        c.setNome(req.nome().trim());
        c.setCpf(cpf);
        c.setTelefone(telefone(req.telefone()));
        return ClienteResponse.from(c);
    }

    @Transactional
    public void excluir(Long id) {
        ClienteMembro c = buscarEntidade(id);
        if (c.getSaldoConta().signum() != 0) {
            throw new BusinessException("Não é possível excluir um cliente com saldo em conta diferente de zero.");
        }
        if (contaRepository.existsByClienteId(id)) {
            throw new BusinessException("Cliente possui contas registradas e não pode ser excluído.");
        }
        repository.delete(c);
        repository.flush();
    }

    public ClienteMembro buscarEntidade(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Cliente não encontrado: id " + id));
    }

    private static String validarCpf(String cpf) {
        if (!Cpf.valido(cpf)) {
            throw new BusinessException("CPF inválido.");
        }
        return Cpf.normalizar(cpf);
    }

    private static String telefone(String tel) {
        return tel == null || tel.isBlank() ? null : tel.trim();
    }
}
