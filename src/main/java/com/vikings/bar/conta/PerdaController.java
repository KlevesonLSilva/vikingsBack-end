package com.vikings.bar.conta;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.vikings.bar.common.exception.BusinessException;

/** Consulta de perdas (desperdicio/quebra). Restrito a ADMIN/GERENTE (SecurityConfig). */
@RestController
@RequestMapping("/api/perdas")
public class PerdaController {

    public record PerdaResponse(Long id, LocalDateTime dataRegistro, Long produtoId, String produtoNome,
            Integer quantidade, BigDecimal valorCustoRegistrado, BigDecimal custoTotal,
            BigDecimal valorVendaRegistrado, Long contaId, String usuarioNome, String motivo) {
    }

    private final PerdaEstoqueRepository repository;

    public PerdaController(PerdaEstoqueRepository repository) {
        this.repository = repository;
    }

    /** GET /api/perdas?de=2026-12-01&ate=2026-12-31 (padrao: ultimos 30 dias; datas inclusivas). */
    @GetMapping
    @Transactional(readOnly = true)
    public List<PerdaResponse> listar(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate) {
        LocalDate fim = ate != null ? ate : LocalDate.now();
        LocalDate inicio = de != null ? de : fim.minusDays(30);
        if (inicio.isAfter(fim)) {
            throw new BusinessException("Data inicial maior que a final.");
        }
        return repository.findPeriodo(inicio.atStartOfDay(), fim.plusDays(1).atStartOfDay()).stream()
                .map(p -> new PerdaResponse(p.getId(), p.getDataRegistro(), p.getProduto().getId(),
                        p.getProduto().getNome(), p.getQuantidade(), p.getValorCustoRegistrado(),
                        p.custoTotal().setScale(2, RoundingMode.HALF_EVEN), p.getValorVendaRegistrado(),
                        p.getConta().getId(), p.getUsuario().getNome(), p.getMotivo()))
                .toList();
    }
}
