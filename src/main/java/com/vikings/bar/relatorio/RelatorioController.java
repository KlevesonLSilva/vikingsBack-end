package com.vikings.bar.relatorio;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.vikings.bar.relatorio.RelatorioDtos.DreResponse;
import com.vikings.bar.relatorio.RelatorioDtos.PontoDiario;
import com.vikings.bar.relatorio.RelatorioDtos.ProdutoVendido;

/**
 * Relatorios financeiros — restritos a ADMIN/GERENTE (SecurityConfig).
 * Parametros opcionais ?de=AAAA-MM-DD&ate=AAAA-MM-DD (padrao: mes corrente; maximo 366 dias).
 */
@RestController
@RequestMapping("/api/relatorios")
public class RelatorioController {

    private final RelatorioService service;

    public RelatorioController(RelatorioService service) {
        this.service = service;
    }

    @GetMapping("/dre")
    public DreResponse dre(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate) {
        return service.dre(de, ate);
    }

    @GetMapping("/serie-diaria")
    public List<PontoDiario> serieDiaria(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate) {
        return service.serieDiaria(de, ate);
    }

    @GetMapping("/produtos")
    public List<ProdutoVendido> produtos(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate) {
        return service.produtos(de, ate);
    }
}
