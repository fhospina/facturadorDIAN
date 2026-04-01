package com.solintech.facturador.controller;

import com.solintech.facturador.service.DianHabService;
import com.solintech.facturador.service.DianService;
import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

import java.nio.file.Files;
import java.nio.file.Path;

@RestController
@RequestMapping("/api/dian")
@RequiredArgsConstructor
public class DianController {

    private final DianHabService dianService;

    @PostMapping("/enviar")
    public String enviar() throws Exception {

        byte[] xmlFirmado = Files.readAllBytes(
                Path.of("facturaFirmada.xml"));

        String respuesta = null;//dianService.enviarTestSet(xmlFirmado., "fv123456789");
        String resp = null;//dianService.obtenerXmlRespuesta(respuesta);
        
        //byte[] decoded = Base64.getDecoder().decode(respuesta);

        return resp;//new String(decoded);
    }
}
