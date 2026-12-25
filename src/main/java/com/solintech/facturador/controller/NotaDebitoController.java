package com.solintech.facturador.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.solintech.facturador.dto.DianFacturaSyncResultado;
import com.solintech.facturador.dto.NotaDebitoRequest;
import com.solintech.facturador.dto.NotaDebitoResponse;
import com.solintech.facturador.service.NotaDebitoService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/notas-debito")
@RequiredArgsConstructor
public class NotaDebitoController {
    private final NotaDebitoService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public NotaDebitoResponse crear(@Valid @RequestBody NotaDebitoRequest request) {
        return service.crear(request);
    }

    @PostMapping(value = "/{id}/generar-xml", produces = "application/xml")
    public String generarXml(@PathVariable Long id) { return service.generarXml(id); }

    @GetMapping(value = "/{id}/xml", produces = "application/xml")
    public String consultarXml(@PathVariable Long id) { return service.consultarXmlGenerado(id); }

    @PostMapping("/{id}/enviar-sync")
    public DianFacturaSyncResultado enviarSync(@PathVariable Long id) { return service.enviarSync(id); }

    @GetMapping("/{id}")
    public NotaDebitoResponse consultar(@PathVariable Long id) { return service.consultar(id); }

    @GetMapping("/por-factura/{facturaId}")
    public List<NotaDebitoResponse> listarPorFactura(@PathVariable Long facturaId) {
        return service.listarPorFactura(facturaId);
    }
}
