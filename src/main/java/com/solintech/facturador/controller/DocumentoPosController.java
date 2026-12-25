package com.solintech.facturador.controller;

import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.solintech.facturador.entity.DocumentoPos;
import com.solintech.facturador.entity.DocumentoPosDetalle;
import com.solintech.facturador.service.DocumentoPosService;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/documentos-pos")
@RequiredArgsConstructor
public class DocumentoPosController {
    private final DocumentoPosService service;

    @PostMapping public ResponseEntity<DocumentoPos> crear(@RequestBody DocumentoPos documento) {
        return ResponseEntity.ok(service.crear(documento));
    }
    @GetMapping public List<DocumentoPos> listar() { return service.listar(); }
    @GetMapping("/{id}") public DocumentoPos obtener(@PathVariable Long id) { return service.obtener(id); }
    @PostMapping("/{id}/detalles") public DocumentoPos agregarDetalle(@PathVariable Long id, @RequestBody DocumentoPosDetalle detalle) {
        return service.agregarDetalle(id, detalle);
    }
    @DeleteMapping("/{id}") public ResponseEntity<Void> eliminar(@PathVariable Long id) {
        service.eliminar(id); return ResponseEntity.noContent().build();
    }
}
