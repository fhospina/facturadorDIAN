package com.solintech.facturador.util;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.cert.X509Certificate;
import java.util.List;

import javax.xml.crypto.dsig.Reference;
import javax.xml.crypto.dsig.XMLSignature;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMValidateContext;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import com.solintech.facturador.entity.Factura;
import com.solintech.facturador.entity.FacturaDetalle;

import com.solintech.facturador.repository.FacturaRepository;
import com.solintech.facturador.repository.FacturaDetalleRepository;

import com.solintech.facturador.service.DianCertificateService;
import com.solintech.facturador.service.DianZipService;
import com.solintech.facturador.service.FacturaService;
import com.solintech.facturador.service.FirmaService;

import jakarta.transaction.Transactional;

@SpringBootTest
class DianXadesSignerTest {

    private static final String EXT_NS =
        "urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2";

    private static final String DS_NS =
        XMLSignature.XMLNS;

    private static final String STS_NS =
        "dian:gov:co:facturaelectronica:Structures-2-1";

    @Autowired
    private FirmaService firmaService;

    @Autowired
    private DianCertificateService certificateService;

    @Autowired
    private DianZipService dianZipService;

    @Autowired
    private FacturaService facturaService;

    @Autowired
    private FacturaRepository facturaRepository;

    @Autowired
    private FacturaDetalleRepository detalleRepository;

    @Value("${test.factura.id:6}")
    private Long facturaId;

    @Test
    @Transactional
    void probarFirmaXades() throws Exception {

        // =============================================
        // 1. CONSULTAR FACTURA EN MYSQL
        // =============================================

        Factura factura = facturaRepository.findById(facturaId)
            .orElseThrow(() ->
                new IllegalArgumentException(
                    "No existe la factura con ID: " + facturaId
                )
            );

        List<FacturaDetalle> detalles =
            detalleRepository.findByFacturaId(facturaId);

        assertNotNull(factura);
        assertNotNull(detalles);
        assertFalse(
            detalles.isEmpty(),
            "La factura no tiene detalles registrados."
        );

        System.out.println("----------------------------------------");
        System.out.println("FACTURA CONSULTADA EN MYSQL");
        System.out.println("----------------------------------------");

        System.out.println("ID: " + factura.getId());
        System.out.println("Prefijo: " + factura.getPrefijo());
        System.out.println("Número: " + factura.getNumero());
        System.out.println("Fecha: " + factura.getFecha());
        System.out.println("Cliente: " + factura.getClienteNombre());
        System.out.println(
            "Documento: " + factura.getClienteNumeroDocumento()
        );
        System.out.println("Subtotal: " + factura.getSubtotal());
        System.out.println("IVA: " + factura.getTotalIva());
        System.out.println("Total: " + factura.getTotal());
        System.out.println("Cantidad de detalles: " + detalles.size());

        // =============================================
        // 2. GENERAR XML DESDE FACTURAS Y DETALLES
        // =============================================

        String xmlOriginal = facturaService.generarXml(facturaId);

        assertNotNull(xmlOriginal);
        assertFalse(xmlOriginal.isBlank());

        // =============================================
        // 3. VALIDAR QUE EL XML TENGA DATOS REALES
        // =============================================

        Document documentoOriginal = parseXml(xmlOriginal);

        String numeroXml = obtenerTexto(
            documentoOriginal,
            "cbc:ID",
            "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2"
        );

        assertEquals(
            factura.getPrefijo() + factura.getNumero(),
            numeroXml,
            "El número del XML no coincide con la factura de MySQL."
        );

        NodeList lineas = documentoOriginal.getElementsByTagNameNS(
            "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2",
            "InvoiceLine"
        );

        assertEquals(
            detalles.size(),
            lineas.getLength(),
            "La cantidad de líneas XML no coincide con los detalles de MySQL."
        );

        System.out.println("----------------------------------------");
        System.out.println("XML UBL GENERADO DESDE MYSQL");
        System.out.println("----------------------------------------");

        System.out.println("Número XML: " + numeroXml);
        System.out.println("Líneas XML: " + lineas.getLength());

        // =============================================
        // 4. FIRMAR XML
        // =============================================

        String xmlFirmado = firmaService.firmar(xmlOriginal.trim());

        assertNotNull(xmlFirmado);
        assertFalse(xmlFirmado.isBlank());

        // =============================================
        // 5. GUARDAR XML FIRMADO
        // =============================================

        String nombreArchivo =
            factura.getPrefijo() + factura.getNumero();

        Path archivo = Path.of(
            "target",
            nombreArchivo + "_firmado.xml"
        );

        Files.createDirectories(archivo.getParent());

        Files.writeString(
            archivo,
            xmlFirmado,
            StandardCharsets.UTF_8
        );

        System.out.println(
            "XML firmado: " + archivo.toAbsolutePath()
        );

        // =============================================
        // 6. RECUPERAR XML DESDE DISCO
        // =============================================

        String xmlRecuperado = Files.readString(
            archivo,
            StandardCharsets.UTF_8
        );

        Document doc = parseXml(xmlRecuperado);

        // =============================================
        // 7. VALIDAR ESTRUCTURA UBL Y FIRMA
        // =============================================

        validarEstructura(doc);

        validarFirma(
            doc,
            certificateService.getCertificate()
        );

        System.out.println(
            "FIRMA XADES VALIDA DESPUES DE SERIALIZAR"
        );

        // =============================================
        // 8. GENERAR ZIP
        // =============================================

        Path zipDestino = Path.of(
            "target",
            nombreArchivo + ".zip"
        );

        Path zipGenerado = dianZipService.generarZip(
            archivo,
            zipDestino
        );

        System.out.println(
            "ZIP generado: " + zipGenerado.toAbsolutePath()
        );

        System.out.println("----------------------------------------");
        System.out.println("PRUEBA COMPLETADA CORRECTAMENTE");
        System.out.println("----------------------------------------");
    }

    // =============================================
    // VALIDAR ESTRUCTURA UBL
    // =============================================

    private void validarEstructura(Document doc) {

        NodeList extensions = doc.getElementsByTagNameNS(
            EXT_NS,
            "UBLExtension"
        );

        assertEquals(
            2,
            extensions.getLength(),
            "El XML debe contener exactamente dos UBLExtension."
        );

        Element primera = (Element) extensions.item(0);
        Element segunda = (Element) extensions.item(1);

        NodeList dianNodes =
            primera.getElementsByTagNameNS(
                STS_NS,
                "DianExtensions"
            );

        assertEquals(
            1,
            dianNodes.getLength(),
            "La primera extensión debe contener DianExtensions."
        );

        NodeList signatures =
            doc.getElementsByTagNameNS(
                DS_NS,
                "Signature"
            );

        assertEquals(
            1,
            signatures.getLength(),
            "Debe existir exactamente una ds:Signature."
        );

        Element signature = (Element) signatures.item(0);

        NodeList contents =
            segunda.getElementsByTagNameNS(
                EXT_NS,
                "ExtensionContent"
            );

        assertEquals(
            1,
            contents.getLength(),
            "La segunda extensión debe contener ExtensionContent."
        );

        assertSame(
            contents.item(0),
            signature.getParentNode(),
            "La firma debe estar directamente dentro de la segunda ExtensionContent."
        );

        assertEquals(
            0,
            primera.getElementsByTagNameNS(
                DS_NS,
                "Signature"
            ).getLength(),
            "La firma no debe estar dentro de DianExtensions."
        );

        assertEquals(
            1,
            signature.getElementsByTagNameNS(
                DS_NS,
                "SignedInfo"
            ).getLength(),
            "Falta ds:SignedInfo."
        );

        assertEquals(
            1,
            signature.getElementsByTagNameNS(
                DS_NS,
                "SignatureValue"
            ).getLength(),
            "Falta ds:SignatureValue."
        );

        assertTrue(
            signature.getElementsByTagNameNS(
                DS_NS,
                "X509Certificate"
            ).getLength() >= 1,
            "Falta el certificado X509."
        );

        assertTrue(
            signature.getElementsByTagNameNS(
                "http://uri.etsi.org/01903/v1.3.2#",
                "SignedProperties"
            ).getLength() >= 1,
            "Falta XAdES SignedProperties."
        );

        System.out.println(
            "ESTRUCTURA UBL Y UBICACION DE FIRMA CORRECTAS."
        );
    }

    // =============================================
    // VALIDAR FIRMA CRIPTOGRAFICA
    // =============================================

    private void validarFirma(
            Document doc,
            X509Certificate certificado) throws Exception {

        assertNotNull(certificado);

        NodeList signatures =
            doc.getElementsByTagNameNS(
                DS_NS,
                "Signature"
            );

        assertEquals(1, signatures.getLength());

        Element signatureElement =
            (Element) signatures.item(0);

        registrarIdentificadores(doc.getDocumentElement());

        DOMValidateContext context =
            new DOMValidateContext(
                certificado.getPublicKey(),
                signatureElement
            );

        context.setProperty(
            "org.jcp.xml.dsig.secureValidation",
            Boolean.TRUE
        );

        XMLSignatureFactory factory =
            XMLSignatureFactory.getInstance("DOM");

        XMLSignature signature =
            factory.unmarshalXMLSignature(context);

        boolean signatureValueValid =
            signature.getSignatureValue().validate(context);

        System.out.println(
            "SignatureValue válido: " + signatureValueValid
        );

        assertTrue(
            signatureValueValid,
            "El valor criptográfico de la firma es inválido."
        );

        @SuppressWarnings("unchecked")
        List<Reference> references =
            signature.getSignedInfo().getReferences();

        assertEquals(
            3,
            references.size(),
            "Se esperaban exactamente tres referencias."
        );

        for (Reference reference : references) {

            boolean digestValid =
                reference.validate(context);

            System.out.println(
                "Referencia: " + reference.getURI()
                + " | Digest válido: " + digestValid
            );

            assertTrue(
                digestValid,
                "Digest inválido para referencia: "
                    + reference.getURI()
            );
        }

        boolean valid = signature.validate(context);

        assertTrue(
            valid,
            "La firma XMLDSig completa no es válida."
        );

        System.out.println(
            "VALIDACION CRIPTOGRAFICA XMLDSIG CORRECTA."
        );
    }

    // =============================================
    // PARSE XML SEGURO
    // =============================================

    private Document parseXml(String xml) throws Exception {

        DocumentBuilderFactory dbf =
            DocumentBuilderFactory.newInstance();

        dbf.setNamespaceAware(true);

        dbf.setFeature(
            "http://apache.org/xml/features/disallow-doctype-decl",
            true
        );

        dbf.setFeature(
            "http://xml.org/sax/features/external-general-entities",
            false
        );

        dbf.setFeature(
            "http://xml.org/sax/features/external-parameter-entities",
            false
        );

        dbf.setXIncludeAware(false);
        dbf.setExpandEntityReferences(false);

        return dbf.newDocumentBuilder().parse(
            new java.io.ByteArrayInputStream(
                xml.getBytes(StandardCharsets.UTF_8)
            )
        );
    }

    // =============================================
    // REGISTRAR IDENTIFICADORES XML
    // =============================================

    private void registrarIdentificadores(Element element) {

        if (element.hasAttribute("Id")) {
            element.setIdAttribute("Id", true);
        }

        if (element.hasAttribute("ID")) {
            element.setIdAttribute("ID", true);
        }

        if (element.hasAttribute("id")) {
            element.setIdAttribute("id", true);
        }

        NodeList children = element.getChildNodes();

        for (int i = 0; i < children.getLength(); i++) {

            Node child = children.item(i);

            if (child instanceof Element childElement) {
                registrarIdentificadores(childElement);
            }
        }
    }

    // =============================================
    // OBTENER TEXTO XML POR NAMESPACE
    // =============================================

    private String obtenerTexto(
            Document doc,
            String etiqueta,
            String namespace) {

        String nombreLocal = etiqueta.substring(
            etiqueta.indexOf(':') + 1
        );

        NodeList nodos = doc.getElementsByTagNameNS(
            namespace,
            nombreLocal
        );

        assertTrue(
            nodos.getLength() > 0,
            "No se encontró el elemento " + etiqueta
        );

        return nodos.item(0).getTextContent().trim();
    }
}
