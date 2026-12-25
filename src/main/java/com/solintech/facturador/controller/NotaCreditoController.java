package com.solintech.facturador.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.solintech.facturador.dto.NotaCreditoRequest;
import com.solintech.facturador.dto.DianFacturaSyncResultado;
import com.solintech.facturador.dto.NotaCreditoResponse;
import com.solintech.facturador.service.NotaCreditoService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/notas-credito")
@RequiredArgsConstructor
public class NotaCreditoController {

    private final NotaCreditoService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public NotaCreditoResponse crear(
            @Valid @RequestBody NotaCreditoRequest request) {
        return service.crear(request);
    }

    @PostMapping(value = "/{id}/generar-xml", produces = "application/xml")
    public String generarXml(@PathVariable Long id) {
        return service.generarXml(id);
    }

    @GetMapping(value = "/{id}/xml", produces = "application/xml")
    public String consultarXml(@PathVariable Long id) {
        return service.consultarXmlGenerado(id);
    }

    @PostMapping("/{id}/enviar-sync")
    public DianFacturaSyncResultado enviarSync(@PathVariable Long id) {
        return service.enviarSync(id);
    }

    @GetMapping("/{id}")
    public NotaCreditoResponse consultar(@PathVariable Long id) {
        return service.consultar(id);
    }

    @GetMapping("/por-factura/{facturaId}")
    public List<NotaCreditoResponse> listarPorFactura(
            @PathVariable Long facturaId) {
        return service.listarPorFactura(facturaId);
    }
}
