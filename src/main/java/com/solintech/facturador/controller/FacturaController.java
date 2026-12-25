package com.solintech.facturador.controller;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.solintech.facturador.entity.Factura;
import com.solintech.facturador.service.FacturaService;
import com.solintech.facturador.service.FirmaService;
import com.solintech.facturador.service.FacturaPdfService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/facturas")
@RequiredArgsConstructor
public class FacturaController {

    private final FacturaService service;
    private final FirmaService firmaService;
    private final FacturaPdfService facturaPdfService;

    @PostMapping
    public Factura crear(@RequestBody Factura factura) {
        return service.crear(factura);
    }


    @GetMapping(value = "/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> descargarPdf(@PathVariable Long id) {
        byte[] pdf = facturaPdfService.generar(id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"factura-" + id + ".pdf\"")
                .body(pdf);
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
    
    @PostMapping("/{id}/enviar-sync")
    public ResponseEntity<?> enviarFacturaSync(@PathVariable Long id) {
        try {
            com.solintech.facturador.dto.DianFacturaSyncResultado resultado =
                    service.procesarFacturaSync(id);
            if ("TRANSMISSION_UNKNOWN".equals(resultado.statusCode())) {
                return ResponseEntity.status(502).body(resultado);
            }
            return ResponseEntity.ok(resultado);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(e.getMessage());
        }
    }

    @PostMapping("/{id}/reconciliar")
    public ResponseEntity<?> reconciliarEstadoFactura(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(service.reconciliarEstadoFactura(id));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(e.getMessage());
        }
    }

    @PostMapping("/{id}/consultar-dian")
    public ResponseEntity<Factura> consultarEstadoDian(
            @PathVariable Long id) {

        return ResponseEntity.ok(
                service.consultarEstadoDian(id));
    }    
    
    @PostMapping("/{id}/enviar")
    public ResponseEntity<?> enviarFacturaPorId(
            @PathVariable Long id) {

        try {
            service.procesarFactura(id);

            return ResponseEntity.ok(
                "Factura " + id + " enviada a DIAN correctamente"
            );

        } catch (Exception e) {
            return ResponseEntity.internalServerError()
                    .body("Error enviando factura a DIAN: " + e.getMessage());
        }
    }    
}
