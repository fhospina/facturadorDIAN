package com.solintech.facturador.service;

import java.io.StringReader;
import java.io.StringWriter;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.Base64;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.xml.sax.InputSource;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.solintech.facturador.dto.DocumentoPosContingenciaRequest;
import com.solintech.facturador.entity.DocumentoPos;
import com.solintech.facturador.entity.DocumentoPosContingencia;
import com.solintech.facturador.repository.DocumentoPosContingenciaRepository;
import com.solintech.facturador.repository.DocumentoPosRepository;

import lombok.RequiredArgsConstructor;

/**
 * Control de contingencia DIAN Tipo 08 para documento equivalente POS.
 * Se invoca únicamente después de los tres intentos separados por 5 segundos
 * exigidos por el numeral 15.2 del Anexo Técnico D.E.E.
 */
@Service
@RequiredArgsConstructor
public class DocumentoPosContingenciaService {
    private static final ZoneId ZONA = ZoneId.of("America/Bogota");
    private static final Set<Integer> ERRORES_DIAN = Set.of(500, 503, 507, 508, 403);

    private final DocumentoPosRepository documentoRepository;
    private final DocumentoPosContingenciaRepository contingenciaRepository;
    private final DianXadesSigner dianXadesSigner;

    public boolean esErrorContingenciaDian(Integer codigoHttp) {
        return codigoHttp != null && ERRORES_DIAN.contains(codigoHttp);
    }

    /**
     * Registra el evento Tipo 08 y prepara el InvoiceTypeCode=08 firmado.
     * El XML recibido debe ser el XML base del POS, no un XML de factura de venta.
     */
    @Transactional
    public DocumentoPosContingencia registrar(Long documentoPosId, DocumentoPosContingenciaRequest request) {
        if (request == null) throw new IllegalArgumentException("La solicitud de contingencia es obligatoria.");
        if (!esErrorContingenciaDian(request.getCodigoHttp())) {
            throw new IllegalArgumentException("El código HTTP no corresponde a los errores Tipo 08 definidos por DIAN (500, 503, 507, 508, 403).");
        }
        if (request.getIntentosPrevios() == null || request.getIntentosPrevios() < 3) {
            throw new IllegalArgumentException("Debe acreditar los tres intentos de transmisión separados por 5 segundos antes de activar Tipo 08.");
        }
        if (!StringUtils.hasText(request.getEvidenciaTecnica())) {
            throw new IllegalArgumentException("Debe conservar la evidencia técnica del error DIAN.");
        }
        if (!StringUtils.hasText(request.getXmlGenerado())) {
            throw new IllegalArgumentException("Debe suministrar el XML POS original sin firma para generar el documento Tipo 08.");
        }

        DocumentoPos documento = documentoRepository.findById(documentoPosId)
                .orElseThrow(() -> new IllegalArgumentException("No existe documento POS con ID: " + documentoPosId));
        if (contingenciaRepository.findByDocumentoPosId(documentoPosId).isPresent()) {
            throw new IllegalStateException("El documento POS ya tiene un registro de contingencia.");
        }

        String xmlTipo08 = generarXmlTipo08Firmado(request.getXmlGenerado());
        LocalDateTime ahora = LocalDateTime.now(ZONA);

        DocumentoPosContingencia c = new DocumentoPosContingencia();
        c.setDocumentoPos(documento);
        c.setCodigoHttp(request.getCodigoHttp());
        c.setIntentosPrevios(request.getIntentosPrevios());
        c.setFechaDeteccion(ahora);
        c.setEvidenciaTecnica(request.getEvidenciaTecnica());
        c.setDestinatarioCorreo(request.getDestinatarioCorreo());
        c.setXmlTipo08Firmado(xmlTipo08);
        c.setEstado("PREPARADA");
        c.setMensaje("Documento POS preparado para expedición en contingencia DIAN Tipo 08. Pendiente de empaquetar en AttachedDocument y entregar al adquirente.");
        documento.setEstadoDian("CONTINGENCIA_DIAN");
        return contingenciaRepository.save(c);
    }

    /**
     * El anexo exige cambiar InvoiceTypeCode a 08, conservar prefijo/número y
     * volver a firmar el XML. La firma anterior se elimina antes de firmar.
     */
    public String generarXmlTipo08Firmado(String xmlOriginal) {
        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(true);
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
            dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            dbf.setXIncludeAware(false);
            dbf.setExpandEntityReferences(false);
            Document doc = dbf.newDocumentBuilder().parse(new InputSource(new StringReader(xmlOriginal)));

            Element root = doc.getDocumentElement();
            if (root == null || !"Invoice".equals(root.getLocalName())) {
                throw new IllegalArgumentException("El XML de contingencia debe tener raíz UBL Invoice (Documento Equivalente POS).");
            }
            NodeList tipos = doc.getElementsByTagNameNS("urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2", "InvoiceTypeCode");
            if (tipos.getLength() != 1) {
                throw new IllegalArgumentException("El XML debe contener exactamente un cbc:InvoiceTypeCode.");
            }
            tipos.item(0).setTextContent("08");

            NodeList firmas = doc.getElementsByTagNameNS("http://www.w3.org/2000/09/xmldsig#", "Signature");
            while (firmas.getLength() > 0) {
                org.w3c.dom.Node firma = firmas.item(0);
                firma.getParentNode().removeChild(firma);
            }

            TransformerFactory tf = TransformerFactory.newInstance();
            tf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            var transformer = tf.newTransformer();
            transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
            transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no");
            StringWriter writer = new StringWriter();
            transformer.transform(new DOMSource(doc), new StreamResult(writer));
            return dianXadesSigner.firmar(writer.toString());
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("No fue posible preparar y firmar el XML POS Tipo 08: " + e.getMessage(), e);
        }
    }

    @Transactional
    public DocumentoPosContingencia marcarEntregada(Long contingenciaId) {
        DocumentoPosContingencia c = obtener(contingenciaId);
        if (!"PREPARADA".equals(c.getEstado())) throw new IllegalStateException("Solo se puede marcar como entregada una contingencia PREPARADA.");
        c.setEstado("ENTREGADA_PENDIENTE_ENVIO");
        c.setFechaEntrega(LocalDateTime.now(ZONA));
        c.setMensaje("Documento Tipo 08 marcado como entregado al adquirente. Falta implementar la transmisión posterior por SendBillSync.");
        return contingenciaRepository.save(c);
    }

    @Transactional
    public DocumentoPosContingencia registrarRestablecimiento(Long contingenciaId, LocalDateTime fechaRestablecimiento) {
        DocumentoPosContingencia c = obtener(contingenciaId);
        if (!"ENTREGADA_PENDIENTE_ENVIO".equals(c.getEstado())) throw new IllegalStateException("La contingencia debe estar entregada antes de registrar el restablecimiento DIAN.");
        LocalDateTime restablecimiento = fechaRestablecimiento == null ? LocalDateTime.now(ZONA) : fechaRestablecimiento;
        c.setFechaRestablecimiento(restablecimiento);
        // Para POS Tipo 08, numeral 15.2: 48 horas desde que el facturador detecta que DIAN está activo.
        c.setFechaLimiteTransmision(restablecimiento.plusHours(48));
        c.setEstado("PENDIENTE_TRANSMISION");
        c.setMensaje("DIAN restablecida. Transmitir por SendBillSync dentro de las 48 horas siguientes a la detección del restablecimiento.");
        return contingenciaRepository.save(c);
    }

    @Transactional
    public DocumentoPosContingencia marcarTransmitida(Long contingenciaId, String respuestaDian) {
        DocumentoPosContingencia c = obtener(contingenciaId);
        if (!"PENDIENTE_TRANSMISION".equals(c.getEstado())) throw new IllegalStateException("La contingencia no está pendiente de transmisión.");
        c.setRespuestaTransmision(respuestaDian);
        c.setFechaTransmision(LocalDateTime.now(ZONA));
        c.setEstado("TRANSMITIDA");
        c.setMensaje("La transmisión posterior fue registrada. Verifique el resultado de validación DIAN antes de cerrar el proceso.");
        return contingenciaRepository.save(c);
    }

    @Transactional(readOnly = true)
    public DocumentoPosContingencia obtener(Long id) {
        return contingenciaRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No existe contingencia POS con ID: " + id));
    }

    @Transactional(readOnly = true)
    public List<DocumentoPosContingencia> pendientes() {
        return contingenciaRepository.findByEstadoIn(List.of("ENTREGADA_PENDIENTE_ENVIO", "PENDIENTE_TRANSMISION"));
    }
}
