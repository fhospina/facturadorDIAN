package com.solintech.facturador.controller;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.solintech.facturador.dto.DocumentoPosContingenciaRequest;
import com.solintech.facturador.entity.DocumentoPosContingencia;
import com.solintech.facturador.service.DocumentoPosContingenciaService;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/documentos-pos/contingencias")
@RequiredArgsConstructor
public class DocumentoPosContingenciaController {
    private final DocumentoPosContingenciaService service;

    @PostMapping("/{documentoPosId}")
    public ResponseEntity<DocumentoPosContingencia> registrar(
            @PathVariable Long documentoPosId, @RequestBody DocumentoPosContingenciaRequest request) {
        return ResponseEntity.ok(service.registrar(documentoPosId, request));
    }

    @GetMapping("/pendientes")
    public List<DocumentoPosContingencia> pendientes() { return service.pendientes(); }

    @GetMapping("/{id}")
    public DocumentoPosContingencia obtener(@PathVariable Long id) { return service.obtener(id); }

    @PostMapping("/{id}/entregada")
    public DocumentoPosContingencia marcarEntregada(@PathVariable Long id) { return service.marcarEntregada(id); }

    @PostMapping("/{id}/restablecimiento")
    public DocumentoPosContingencia restablecimiento(
            @PathVariable Long id, @RequestParam(required = false) String fecha) {
        LocalDateTime value = fecha == null || fecha.isBlank() ? null : LocalDateTime.parse(fecha);
        return service.registrarRestablecimiento(id, value);
    }

    @PostMapping("/{id}/transmitida")
    public DocumentoPosContingencia marcarTransmitida(
            @PathVariable Long id, @RequestBody(required = false) String respuestaDian) {
        return service.marcarTransmitida(id, respuestaDian);
    }
}
