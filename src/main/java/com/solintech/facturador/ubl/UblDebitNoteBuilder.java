package com.solintech.facturador.ubl;

import java.io.StringReader;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;

import com.solintech.facturador.entity.Factura;
import com.solintech.facturador.entity.NotaDebito;
import com.solintech.facturador.entity.NotaDebitoDetalle;
import com.solintech.facturador.service.DianCudeService;
import com.solintech.facturador.service.DianSoftwareSecurityService;

import lombok.RequiredArgsConstructor;

/**
 * Generador UBL 2.1 para notas débito derivadas de una factura electrónica.
 * Reutiliza del InvoiceBuilder los bloques de identificación de emisor/adquiriente,
 * evitando mantener dos implementaciones diferentes de los datos de las partes.
 */
@Service
@RequiredArgsConstructor
public class UblDebitNoteBuilder {

    private static final String NIT_EMISOR = "900344301";
    private static final String DV_EMISOR = "3";
    private static final String AGENCIA_DIAN = "CO, DIAN (Dirección de Impuestos y Aduanas Nacionales)";
    private static final String NIT_DIAN = "800197268";
    private static final String DV_DIAN = "4";
    private static final String AUTH_PROVIDER = "195";
    private static final ZoneId ZONA_COLOMBIA = ZoneId.of("America/Bogota");
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss-05:00");
    private static final String CAC = "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2";
    private static final String CBC = "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2";

    private final UblInvoiceBuilder invoiceBuilder;
    private final DianCudeService cudeService;
    private final DianSoftwareSecurityService softwareSecurityService;

    @Value("${dian.software.id}")
    private String softwareId;

    @Value("${dian.ambiente:2}")
    private String ambiente;

    @Value("${dian.qr-url-habilitacion}")
    private String qrUrlHabilitacion;

    @Value("${dian.qr-url-produccion}")
    private String qrUrlProduccion;

    /** Genera el XML sin firma. Actualiza nota.cude con el CUDE calculado. */
    public String buildXml(NotaDebito nota) {
        validar(nota);
        Factura factura = nota.getFactura();
        String numeroNota = nota.getPrefijo() + nota.getNumero();
        String fecha = nota.getFecha().atZone(ZONA_COLOMBIA).format(FECHA);
        String hora = nota.getFecha().atZone(ZONA_COLOMBIA).format(HORA);

        Map<String, Impuesto> impuestos = agruparImpuestos(nota.getDetalles());
        BigDecimal iva = totalImpuesto(impuestos, "01");
        BigDecimal inc = totalImpuesto(impuestos, "04");
        BigDecimal ica = totalImpuesto(impuestos, "03");
        BigDecimal subtotal = cero(nota.getSubtotal());
        BigDecimal total = cero(nota.getTotal());
        BigDecimal totalImpuestos = iva.add(inc).add(ica);
        if (subtotal.add(totalImpuestos).compareTo(total) != 0) {
            throw new IllegalStateException("Los totales de la nota débito no cuadran: subtotal + impuestos debe ser igual al total.");
        }

        String nitAdquiriente = soloDigitos(factura.getClienteNumeroDocumento());
        String cude = cudeService.calcularNotaDebito(numeroNota, fecha, hora,
                subtotal, iva, inc, ica, total, nitAdquiriente);
        nota.setCude(cude);

        String softwareSecurityCode = softwareSecurityService.calcular(numeroNota);
        String qr = obtenerUrlQr() + cude;
        StringBuilder xml = new StringBuilder(16000);
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
           .append("<DebitNote xmlns=\"urn:oasis:names:specification:ubl:schema:xsd:DebitNote-2\" ")
           .append("xmlns:cac=\"").append(CAC).append("\" ")
           .append("xmlns:cbc=\"").append(CBC).append("\" ")
           .append("xmlns:ext=\"urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2\" ")
           .append("xmlns:sts=\"dian:gov:co:facturaelectronica:Structures-2-1\" ")
           .append("xmlns:ds=\"http://www.w3.org/2000/09/xmldsig#\" ")
           .append("xmlns:xades=\"http://uri.etsi.org/01903/v1.3.2#\">\n");

        agregarExtensiones(xml, softwareSecurityCode, qr);
        tag(xml, "cbc:UBLVersionID", "UBL 2.1");
        tag(xml, "cbc:CustomizationID", "30");
        tag(xml, "cbc:ProfileID", "DIAN 2.1: Nota Débito de Factura Electrónica de Venta");
        tag(xml, "cbc:ProfileExecutionID", ambiente);
        tag(xml, "cbc:ID", numeroNota);
        xml.append("<cbc:UUID schemeID=\"").append(esc(ambiente))
           .append("\" schemeName=\"CUDE-SHA384\">").append(esc(cude)).append("</cbc:UUID>\n");
        tag(xml, "cbc:IssueDate", fecha);
        tag(xml, "cbc:IssueTime", hora);
        if (nota.getMotivo() != null && !nota.getMotivo().isBlank()) {
            tag(xml, "cbc:Note", nota.getMotivo());
        }
        tag(xml, "cbc:DocumentCurrencyCode", "COP");
        tag(xml, "cbc:LineCountNumeric", Integer.toString(nota.getDetalles().size()));

        // Para CustomizationID=30 el Anexo Técnico exige DiscrepancyResponse.
        xml.append("<cac:DiscrepancyResponse>\n");
        tag(xml, "cbc:ReferenceID", factura.getPrefijo() + factura.getNumero());
        String codigoMotivo = nota.getCodigoMotivo().trim();
        tag(xml, "cbc:ResponseCode", codigoMotivo);
        tag(xml, "cbc:Description", descripcionCausal(codigoMotivo));
        xml.append("</cac:DiscrepancyResponse>\n");

        xml.append("<cac:BillingReference><cac:InvoiceDocumentReference>\n");
        tag(xml, "cbc:ID", factura.getPrefijo() + factura.getNumero());
        xml.append("<cbc:UUID schemeName=\"CUFE-SHA384\">").append(esc(factura.getCufe())).append("</cbc:UUID>\n");
        tag(xml, "cbc:IssueDate", factura.getFecha().atZone(ZONA_COLOMBIA).format(FECHA));
        xml.append("</cac:InvoiceDocumentReference></cac:BillingReference>\n");

        // Los bloques de las partes se toman del XML de factura ya implementado.
        String invoiceXml = invoiceBuilder.buildXml(factura, factura.getDetalles());
        xml.append(normalizarTaxSchemeEmisor(extraerBloque(invoiceXml, "AccountingSupplierParty")));
        xml.append(extraerBloque(invoiceXml, "AccountingCustomerParty"));
        xml.append(extraerBloque(invoiceXml, "PaymentMeans"));

        agregarImpuestos(xml, impuestos);
        BigDecimal baseImponible = nota.getDetalles().stream()
                .filter(d -> !esExcluido(d))
                .map(d -> cero(d.getSubtotal())).reduce(BigDecimal.ZERO, BigDecimal::add);
        agregarTotales(xml, subtotal, baseImponible, totalImpuestos, total);

        int consecutivo = 1;
        for (NotaDebitoDetalle detalle : nota.getDetalles()) {
            agregarLinea(xml, detalle, consecutivo++);
        }
        xml.append("</DebitNote>");
        return xml.toString();
    }

    private void agregarExtensiones(StringBuilder xml, String softwareSecurityCode, String qr) {
        xml.append("""
            <ext:UBLExtensions>
              <ext:UBLExtension><ext:ExtensionContent>
                <sts:DianExtensions>
                  <sts:InvoiceSource><cbc:IdentificationCode listAgencyID="6" listAgencyName="United Nations Economic Commission for Europe" listSchemeURI="urn:oasis:names:specification:ubl:codelist:gc:CountryIdentificationCode-2.1">CO</cbc:IdentificationCode></sts:InvoiceSource>
                  <sts:SoftwareProvider>
                    <sts:ProviderID schemeAgencyID="195" schemeAgencyName="%s" schemeID="%s" schemeName="31">%s</sts:ProviderID>
                    <sts:SoftwareID schemeAgencyID="195" schemeAgencyName="%s" schemeID="%s" schemeName="31">%s</sts:SoftwareID>
                  </sts:SoftwareProvider>
                  <sts:SoftwareSecurityCode schemeAgencyID="195" schemeAgencyName="%s" schemeID="%s" schemeName="31">%s</sts:SoftwareSecurityCode>
                  <sts:AuthorizationProvider><sts:AuthorizationProviderID schemeAgencyID="195" schemeAgencyName="%s" schemeID="%s" schemeName="31">%s</sts:AuthorizationProviderID></sts:AuthorizationProvider>
                  <sts:QRCode>%s</sts:QRCode>
                </sts:DianExtensions>
              </ext:ExtensionContent></ext:UBLExtension>
              <ext:UBLExtension><ext:ExtensionContent/></ext:UBLExtension>
            </ext:UBLExtensions>
            """.formatted(AGENCIA_DIAN, DV_EMISOR, NIT_EMISOR,
                    AGENCIA_DIAN, DV_EMISOR, esc(softwareId), AGENCIA_DIAN, DV_EMISOR, esc(softwareSecurityCode),
                    AGENCIA_DIAN, DV_DIAN, NIT_DIAN, esc(qr)));
    }

    private void agregarImpuestos(StringBuilder xml, Map<String, Impuesto> impuestos) {
        Map<String, List<Impuesto>> porTributo = new LinkedHashMap<>();
        impuestos.values().forEach(i -> porTributo.computeIfAbsent(i.codigo, k -> new ArrayList<>()).add(i));
        for (Map.Entry<String, List<Impuesto>> entry : porTributo.entrySet()) {
            BigDecimal totalTributo = entry.getValue().stream().map(i -> i.valor).reduce(BigDecimal.ZERO, BigDecimal::add);
            xml.append("<cac:TaxTotal>");
            tag(xml, "cbc:TaxAmount", formato(totalTributo), "currencyID=\"COP\"");
            for (Impuesto i : entry.getValue()) {
                xml.append("<cac:TaxSubtotal>");
                tag(xml, "cbc:TaxableAmount", formato(i.base), "currencyID=\"COP\"");
                tag(xml, "cbc:TaxAmount", formato(i.valor), "currencyID=\"COP\"");
                xml.append("<cac:TaxCategory>");
                tag(xml, "cbc:Percent", formato(i.porcentaje));
                xml.append("<cac:TaxScheme>");
                tag(xml, "cbc:ID", i.codigo);
                tag(xml, "cbc:Name", nombreImpuesto(i.codigo));
                xml.append("</cac:TaxScheme></cac:TaxCategory></cac:TaxSubtotal>");
            }
            xml.append("</cac:TaxTotal>");
        }
    }

    private void agregarTotales(StringBuilder xml, BigDecimal subtotal, BigDecimal base,
            BigDecimal impuestos, BigDecimal total) {
        xml.append("<cac:RequestedMonetaryTotal>");
        tag(xml, "cbc:LineExtensionAmount", formato(subtotal), "currencyID=\"COP\"");
        tag(xml, "cbc:TaxExclusiveAmount", formato(base), "currencyID=\"COP\"");
        tag(xml, "cbc:TaxInclusiveAmount", formato(subtotal.add(impuestos)), "currencyID=\"COP\"");
        tag(xml, "cbc:AllowanceTotalAmount", "0.00", "currencyID=\"COP\"");
        tag(xml, "cbc:ChargeTotalAmount", "0.00", "currencyID=\"COP\"");
        tag(xml, "cbc:PrepaidAmount", "0.00", "currencyID=\"COP\"");
        tag(xml, "cbc:PayableAmount", formato(total), "currencyID=\"COP\"");
        xml.append("</cac:RequestedMonetaryTotal>");
    }

    private void agregarLinea(StringBuilder xml, NotaDebitoDetalle d, int id) {
        String unidad = requerido(d.getCodigoUnidadMedida(), "código de unidad de medida", id);
        String codigo = requerido(d.getCodigoProducto(), "código de producto", id);
        String descripcion = requerido(d.getDescripcion(), "descripción", id);
        BigDecimal cantidad = positivo(d.getCantidad(), "cantidad", id);
        BigDecimal precio = cero(d.getPrecioUnitario());
        BigDecimal subtotal = cero(d.getSubtotal());
        BigDecimal impuesto = cero(d.getValorImpuesto());
        boolean excluido = esExcluido(d);
        if (cantidad.multiply(precio).setScale(2, RoundingMode.HALF_UP)
                .compareTo(subtotal.setScale(2, RoundingMode.HALF_UP)) != 0) {
            throw new IllegalStateException("Subtotal inconsistente en línea " + id);
        }
        xml.append("<cac:DebitNoteLine>");
        tag(xml, "cbc:ID", Integer.toString(id));
        tag(xml, "cbc:DebitedQuantity", formatoCantidad(cantidad), "unitCode=\"" + esc(unidad) + "\"");
        tag(xml, "cbc:LineExtensionAmount", formato(subtotal), "currencyID=\"COP\"");
        if (!excluido) {
            String tributo = codigoTributo(d);
            xml.append("<cac:TaxTotal>");
            tag(xml, "cbc:TaxAmount", formato(impuesto), "currencyID=\"COP\"");
            xml.append("<cac:TaxSubtotal>");
            tag(xml, "cbc:TaxableAmount", formato(subtotal), "currencyID=\"COP\"");
            tag(xml, "cbc:TaxAmount", formato(impuesto), "currencyID=\"COP\"");
            xml.append("<cac:TaxCategory>");
            tag(xml, "cbc:Percent", formato(cero(d.getPorcentajeIva())));
            xml.append("<cac:TaxScheme>");
            tag(xml, "cbc:ID", tributo);
            tag(xml, "cbc:Name", nombreImpuesto(tributo));
            xml.append("</cac:TaxScheme></cac:TaxCategory></cac:TaxSubtotal></cac:TaxTotal>");
        }
        xml.append("<cac:Item>");
        tag(xml, "cbc:Description", descripcion);
        xml.append("<cac:SellersItemIdentification>");
        tag(xml, "cbc:ID", codigo);
        xml.append("</cac:SellersItemIdentification><cac:StandardItemIdentification>");
        xml.append("<cbc:ID schemeAgencyID=\"9\" schemeID=\"999\" schemeName=\"Estándar de adopción del contribuyente\">")
           .append(esc(codigo)).append("</cbc:ID></cac:StandardItemIdentification></cac:Item>");
        xml.append("<cac:Price>");
        tag(xml, "cbc:PriceAmount", formato(precio), "currencyID=\"COP\"");
        tag(xml, "cbc:BaseQuantity", "1", "unitCode=\"" + esc(unidad) + "\"");
        xml.append("</cac:Price></cac:DebitNoteLine>");
    }

    private Map<String, Impuesto> agruparImpuestos(List<NotaDebitoDetalle> detalles) {
        Map<String, Impuesto> result = new LinkedHashMap<>();
        for (NotaDebitoDetalle d : detalles) {
            if (esExcluido(d)) continue;
            String codigo = codigoTributo(d);
            BigDecimal porcentaje = cero(d.getPorcentajeIva());
            String key = codigo + "|" + porcentaje.stripTrailingZeros().toPlainString();
            Impuesto i = result.computeIfAbsent(key, k -> new Impuesto(codigo, porcentaje));
            i.base = i.base.add(cero(d.getSubtotal()));
            i.valor = i.valor.add(cero(d.getValorImpuesto()));
        }
        return result;
    }

    private BigDecimal totalImpuesto(Map<String, Impuesto> map, String codigo) {
        return map.values().stream().filter(i -> i.codigo.equals(codigo)).map(i -> i.valor)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Devuelve la descripción oficial asociada al código de causal de nota débito.
     * La descripción no es un texto libre ni tiene longitud mínima de 20 caracteres.
     */
    private String descripcionCausal(String codigo) {
        return switch (codigo) {
            case "1" -> "Intereses";
            case "2" -> "Gastos por cobrar";
            case "3" -> "Cambio del valor";
            case "4" -> "Otros";
            default -> throw new IllegalStateException("Código de causal DIAN no soportado: " + codigo);
        };
    }

    /**
     * Ajusta el TaxScheme del emisor en la copia del bloque de la factura.
     * No modifica el XML de la factura original ni el InvoiceBuilder.
     */
    private String normalizarTaxSchemeEmisor(String supplierXml) {
        try {
            Document doc = parse(supplierXml);
            // Localizar TaxScheme dentro del bloque del emisor.
            org.w3c.dom.NodeList taxSchemes = doc.getElementsByTagNameNS(CAC, "TaxScheme");
            if (taxSchemes.getLength() == 0) {
                throw new IllegalStateException("No se encontró cac:TaxScheme en AccountingSupplierParty.");
            }
            org.w3c.dom.Element taxScheme = (org.w3c.dom.Element) taxSchemes.item(0);
            org.w3c.dom.NodeList ids = taxScheme.getElementsByTagNameNS(CBC, "ID");
            org.w3c.dom.NodeList names = taxScheme.getElementsByTagNameNS(CBC, "Name");
            if (ids.getLength() == 0 || names.getLength() == 0) {
                throw new IllegalStateException("El TaxScheme del emisor debe contener cbc:ID y cbc:Name.");
            }
            ids.item(0).setTextContent("01");
            names.item(0).setTextContent("IVA");
            TransformerFactory tf = TransformerFactory.newInstance();
            tf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Transformer transformer = tf.newTransformer();
            transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
            StringWriter out = new StringWriter();
            transformer.transform(new DOMSource(doc.getDocumentElement()), new StreamResult(out));
            return out.toString();
        } catch (Exception e) {
            throw new IllegalStateException("No fue posible normalizar TaxScheme del emisor.", e);
        }
    }

    private String extraerBloque(String invoiceXml, String localName) {
        try {
            Document doc = parse(invoiceXml);
            Node node = doc.getElementsByTagNameNS(CAC, localName).item(0);
            if (node == null) throw new IllegalStateException("No se encontró " + localName + " en XML de factura.");
            TransformerFactory tf = TransformerFactory.newInstance();
            tf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Transformer t = tf.newTransformer();
            t.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
            StringWriter out = new StringWriter();
            t.transform(new DOMSource(node), new StreamResult(out));
            return out.toString();
        } catch (Exception e) {
            throw new IllegalStateException("No fue posible reutilizar el bloque UBL " + localName, e);
        }
    }

    private Document parse(String xml) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        f.setFeature("http://xml.org/sax/features/external-general-entities", false);
        f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        return f.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
    }

    private void validar(NotaDebito n) {
        if (n == null || n.getFactura() == null) throw new IllegalArgumentException("La nota y su factura original son obligatorias.");
        Factura f = n.getFactura();
        if (!"VALIDADA".equalsIgnoreCase(f.getEstadoDian())) throw new IllegalStateException("La factura original debe estar VALIDADA por DIAN.");
        if (f.getCufe() == null || f.getCufe().isBlank() || f.getFecha() == null) throw new IllegalStateException("La factura original debe tener CUFE y fecha.");
        if (n.getFecha() == null || n.getPrefijo() == null || n.getNumero() == null) throw new IllegalStateException("La nota debe tener prefijo, número y fecha.");
        if (n.getCodigoMotivo() == null || !List.of("1", "2", "3", "4").contains(n.getCodigoMotivo().trim())) {
            throw new IllegalStateException("Código de causal DIAN inválido para nota débito. Valores permitidos: 1, 2, 3 o 4.");
        }
        if (n.getDetalles() == null || n.getDetalles().isEmpty()) throw new IllegalStateException("La nota no tiene líneas.");
        if (!"1".equals(ambiente) && !"2".equals(ambiente)) throw new IllegalStateException("dian.ambiente debe ser 1 o 2.");
    }

    private boolean esExcluido(NotaDebitoDetalle d) {
        String categoria = d.getCodigoCategoriaTributaria();
        if (categoria == null) throw new IllegalStateException("Falta categoría tributaria en producto " + d.getCodigoProducto());
        return "EXCLUIDO".equalsIgnoreCase(categoria.trim());
    }

    private String codigoTributo(NotaDebitoDetalle d) {
        String code = d.getCodigoTributo();
        if (code == null || code.isBlank()) code = d.getCodigoImpuesto();
        if (code == null || code.isBlank()) throw new IllegalStateException("Falta código de tributo en producto " + d.getCodigoProducto());
        return code.trim();
    }

    private String nombreImpuesto(String code) {
        return switch (code) {
            case "01" -> "IVA";
            case "02" -> "IC";
            case "03" -> "ICA";
            case "04" -> "INC";
            default -> throw new IllegalStateException("Código de tributo no soportado: " + code);
        };
    }

    private String obtenerUrlQr() {
        String base = "1".equals(ambiente) ? qrUrlProduccion : qrUrlHabilitacion;
        if (base == null || base.isBlank()) throw new IllegalStateException("Falta URL QR DIAN para el ambiente configurado.");
        return base;
    }

    private String requerido(String value, String campo, int linea) {
        if (value == null || value.isBlank()) throw new IllegalStateException("Falta " + campo + " en línea " + linea);
        return value.trim();
    }

    private BigDecimal positivo(BigDecimal value, String campo, int linea) {
        if (value == null || value.signum() <= 0) throw new IllegalStateException("La " + campo + " debe ser mayor que cero en línea " + linea);
        return value;
    }

    private void tag(StringBuilder xml, String name, String value) { tag(xml, name, value, null); }
    private void tag(StringBuilder xml, String name, String value, String attrs) {
        xml.append('<').append(name);
        if (attrs != null && !attrs.isBlank()) xml.append(' ').append(attrs);
        xml.append('>').append(esc(value)).append("</").append(name).append('>');
    }
    private BigDecimal cero(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
    private String formato(BigDecimal v) { return cero(v).setScale(2, RoundingMode.HALF_UP).toPlainString(); }
    private String formatoCantidad(BigDecimal v) { return v.stripTrailingZeros().toPlainString(); }
    private String soloDigitos(String v) { return v == null ? "" : v.replaceAll("[^0-9]", ""); }
    private String esc(String v) {
        if (v == null) return "";
        return v.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    private static class Impuesto {
        final String codigo;
        final BigDecimal porcentaje;
        BigDecimal base = BigDecimal.ZERO;
        BigDecimal valor = BigDecimal.ZERO;
        Impuesto(String codigo, BigDecimal porcentaje) { this.codigo = codigo; this.porcentaje = porcentaje; }
    }
}
