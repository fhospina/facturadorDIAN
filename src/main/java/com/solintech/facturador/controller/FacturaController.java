package com.solintech.facturador.controller;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.solintech.facturador.entity.Factura;
import com.solintech.facturador.service.FacturaService;
import com.solintech.facturador.service.FirmaService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/facturas")
@RequiredArgsConstructor
public class FacturaController {

    private final FacturaService service;
    private final FirmaService firmaService;

    @PostMapping
    public Factura crear(@RequestBody Factura factura) {
        return service.crear(factura);
    }

    @GetMapping("/{id}/xml")
    public ResponseEntity<String> generarXml(@PathVariable Long id) {
        return ResponseEntity.ok(service.generarXml(id));
    }
    
    @GetMapping("/test-firma")
    public String firmar() throws Exception {

        String xml = service.generarXml(1L);

        String firmado = firmaService.firmar(xml);

        Files.write(Path.of("factura-firmada.xml"), firmado.getBytes(StandardCharsets.UTF_8));

        return "XML FIRMADO";
    }

    @GetMapping
    public List<Factura> listar() {
        return service.listar();
    }

    @PostMapping("/enviar")
    public String enviarFactura(@RequestBody Factura factura) {
        try {
            service.procesarFactura(factura);
            return "Factura enviada correctamente a DIAN";
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }
}
