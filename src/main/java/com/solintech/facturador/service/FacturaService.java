package com.solintech.facturador.service;

import java.security.KeyStore;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;


import org.springframework.stereotype.Service;

import com.solintech.facturador.dto.DianDocumento;
import com.solintech.facturador.entity.Factura;
import com.solintech.facturador.repository.FacturaRepository;
import com.solintech.facturador.ubl.UblInvoiceBuilder;
import com.solintech.facturador.util.PdfFacturaUtil;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class FacturaService {

    private final FacturaRepository repo;
    private final DianHabService dianService;
    private final FirmaService firmaService;
    private final UblInvoiceBuilder ublBuilder;    
    @Transactional
    public Factura crear(Factura factura) {

        factura.setFecha(LocalDateTime.now());
        factura.setEstado(1);
        
        return repo.save(factura);
    }    

    public String generarXml(Long id) {

        Factura factura = repo.findById(id).orElseThrow();

        return ublBuilder.buildXml(factura);
    }
    

    public List<Factura> listar() {
        return repo.findAll();
    }

    public void procesarFactura(Factura factura) throws Exception {

        // 1️⃣ Generar XML según UBL DIAN
        String xml = ublBuilder.buildXml(factura);

        // 2️⃣ Firmar XML con certificado .p12
        String xmlFirmado = firmaService.firmar(xml.trim());

        // 3️⃣ Enviar a DIAN
        //DianResponse xmlResponse = dianService.enviar(xmlFirmado, factura.getPrefijo() + factura.getNumero());
        String xmlResponseTest = dianService.enviarTestSet(xmlFirmado, factura.getPrefijo() + factura.getNumero() + ".xml");
        String resultadoTest = xmlResponseTest;
        // 4️⃣ Parsear respuesta DIAN
        //String resultado = dianService.obtenerXmlRespuesta(xmlResponse);

        // 5️⃣ Generar PDF
        //byte[] pdfBytes = PdfFacturaUtil.generarPdf(factura, resultado);

        // 6️⃣ Guardar información en BD
        //repo.save(factura, xmlFirmado, xmlRespuesta, pdfBytes, resultado.getCufe(), resultado.getEstado());
    }    
    
    private void parsearRespuestaDian(String xmlBase64, DianDocumento doc) throws Exception {
        // Parsear base64 → XML → extraer CUFE, estado
        byte[] xmlBytes = Base64.getDecoder().decode(xmlBase64);
        // Aquí parseas usando JAXB o DOM
        doc.setCufe("1234567890"); // ejemplo
        doc.setEstadoDian("ACEPTADA"); // ejemplo
    }

}
