package com.solintech.facturador.util;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.solintech.facturador.service.DianService;
import com.solintech.facturador.service.DianService.DianDocumentStatus;
import com.solintech.facturador.service.DianService.DianStatusZipResponse;

@SpringBootTest
class DianGetStatusZipTest {

    @Autowired
    private DianService dianService;

    @Test
    void consultarEstadoZip() {

        String zipKey = "792cb9ab-f520-40d3-ba22-9b3a2f99e750";

        DianStatusZipResponse respuesta =
                dianService.getStatusZip(zipKey)
                        .block(Duration.ofSeconds(120));

        if (respuesta == null) {
            throw new IllegalStateException(
                    "DIAN no retornó respuesta");
        }

        // IMPRIMIR RESPUESTA SOAP COMPLETA
        System.out.println("\n========== SOAP RESPONSE COMPLETO ==========");
        System.out.println(respuesta.rawSoapResponse());
        System.out.println("========== FIN SOAP RESPONSE ==========\n");

        System.out.println("\n================================");
        System.out.println("RESULTADO GET STATUS ZIP");
        System.out.println("================================");

        if (!respuesta.hasDocuments()) {
            System.out.println(
                    "DIAN no retornó documentos procesados.");
            return;
        }

        for (DianDocumentStatus documento :
                respuesta.documents()) {

            System.out.println("\n--------------------------------");
            System.out.println("Archivo: " + documento.xmlFileName());
            System.out.println("DocumentKey: " + documento.xmlDocumentKey());
            System.out.println("IsValid: " + documento.isValid());
            System.out.println("StatusCode: " + documento.statusCode());
            System.out.println(
                    "StatusDescription: "
                    + documento.statusDescription());
            System.out.println("StatusMessage: " + documento.statusMessage());

            System.out.println(
                    "ApplicationResponse disponible: "
                    + documento.hasApplicationResponse());

            if (documento.hasErrors()) {
                System.out.println("Errores:");

                documento.errors().forEach(
                        error -> System.out.println(" - " + error));
            } else {
                System.out.println("Sin errores reportados.");
            }
        }

        System.out.println("\n================================");
        System.out.println(
                "Todos los documentos válidos: "
                + respuesta.allValid());
        System.out.println("================================");
    }
}
