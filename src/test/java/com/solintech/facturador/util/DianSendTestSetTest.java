package com.solintech.facturador.util;

import java.nio.file.Path;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.solintech.facturador.service.DianService;

@SpringBootTest
class DianSendTestSetTest {

    @Autowired
    private DianService dianService;

    @Test
    void enviarZipHabilitacion() {

        Path zip = Path.of(
                "G:/proyectos_spring/facturadorDIAN/xml/SETP990000001.zip"
        );

        // Reemplazar por el TestSetId real asignado por DIAN.
        String testSetId = "04f19627-22c8-48f1-a4bf-04c868df55cb";

        DianService.DianSendTestSetResponse respuesta =
                dianService.sendTestSetAsync(zip, testSetId)
                        .block(Duration.ofSeconds(120));

        if (respuesta == null) {
            throw new IllegalStateException(
                    "No se recibió respuesta de DIAN");
        }

        System.out.println("ZipKey: " + respuesta.zipKey());

        if (respuesta.queued()) {

            System.out.println(
                    "El ZIP superó las validaciones iniciales.");

        } else {

            System.out.println(
                    "DIAN reportó errores iniciales:");

            respuesta.errors().forEach(error -> {

                System.out.println(
                        "Archivo: " + error.xmlFileName());

                System.out.println(
                        "Error: " + error.processedMessage());
            });
        }
    }
}