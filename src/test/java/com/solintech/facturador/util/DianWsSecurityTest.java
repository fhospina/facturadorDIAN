package com.solintech.facturador.util;



import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.solintech.facturador.service.DianCertificateService;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class DianWsSecurityTest {

    @Autowired
    private DianCertificateService certificateService;

    @Autowired
    private DianSoapBuilder soapBuilder;

    @Autowired
    private DianWsSecuritySigner securitySigner;

    @Test
    void probarFirmaSoap() throws Exception {

        // 1. Verificar certificado
        certificateService.testCertificate();

        // 2. Construir SOAP de prueba
        byte[] zipDummy = "PRUEBA".getBytes();

        String soap = soapBuilder.buildSendTestSetAsync(
                "PRUEBA.zip",
                zipDummy,
                "ID_TEST_SET"
        );

        // 3. Firmar SOAP
        String signedSoap = securitySigner.sign(soap);

        // 4. Verificar estructura generada
        assertTrue(signedSoap.contains("Security"));
        assertTrue(signedSoap.contains("Signature"));
        assertTrue(signedSoap.contains("Timestamp"));
        assertTrue(signedSoap.contains("KeyIdentifier"));
        assertTrue(signedSoap.contains("wsa:To")
                || signedSoap.contains(":To"));

        
        Path ruta = Paths.get("target/xml", "soap-firmado.xml");

        Files.createDirectories(ruta.getParent());

        Files.writeString(
            ruta,
            signedSoap,
            StandardCharsets.UTF_8
        );

        System.out.println(
            "XML FIRMADO GUARDADO EN: " + ruta.toAbsolutePath()
        );
        // 5. Guardar resultado local
        /*Path output = Path.of("target", "soap-firmado.xml");

        Files.createDirectories(output.getParent());
        Files.writeString(output, signedSoap);

        System.out.println("SOAP firmado generado correctamente.");
        System.out.println("Archivo: " + output.toAbsolutePath());*/
    }
}
