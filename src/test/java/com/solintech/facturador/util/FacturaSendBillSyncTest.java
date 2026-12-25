package com.solintech.facturador.util;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.solintech.facturador.entity.Factura;
import com.solintech.facturador.repository.FacturaRepository;
import com.solintech.facturador.service.FacturaService;

@SpringBootTest
class FacturaSendBillSyncTest {

    @Autowired
    private FacturaService facturaService;

    @Autowired
    private FacturaRepository facturaRepository;

    @Test
    void enviarFacturaSync() throws Exception {

        // Reemplazar por el ID real de la factura de prueba
        Long facturaId = 9L;

        Factura factura = facturaRepository.findById(facturaId)
                .orElseThrow(() ->
                    new RuntimeException(
                        "No existe la factura ID: " + facturaId
                    )
                );

        System.out.println("INICIANDO ENVÍO DE FACTURA A DIAN");

        facturaService.procesarFactura(factura);

        System.out.println("PROCESO FINALIZADO");
    }
}
