package com.solintech.facturador.service;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.w3c.dom.NodeList;

import com.itextpdf.barcodes.BarcodeQRCode;
import com.itextpdf.io.image.ImageDataFactory;
import com.itextpdf.kernel.colors.Color;
import com.itextpdf.kernel.colors.ColorConstants;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.borders.Border;
import com.itextpdf.layout.borders.DashedBorder;
import com.itextpdf.layout.element.Cell;
import com.itextpdf.layout.element.Image;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Table;
import com.itextpdf.layout.properties.HorizontalAlignment;
import com.itextpdf.layout.properties.TextAlignment;
import com.itextpdf.layout.properties.UnitValue;

import com.solintech.facturador.entity.Factura;
import com.solintech.facturador.entity.FacturaDetalle;
import com.solintech.facturador.repository.FacturaDetalleRepository;
import com.solintech.facturador.repository.FacturaRepository;

/**
 * Representación gráfica compacta inspirada en el comprobante de referencia.
 * El tamaño 227 x 1009 pt reproduce el formato vertical estrecho del PDF ejemplo.
 */
@Service
public class FacturaPdfService {

    private static final Locale CO = Locale.forLanguageTag("es-CO");
    private static final NumberFormat MONEY = NumberFormat.getNumberInstance(CO);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Color TEXT = ColorConstants.BLACK;
    private static final Color GRID = ColorConstants.GRAY;

    private final FacturaRepository facturaRepository;
    private final FacturaDetalleRepository detalleRepository;
    private final ResourceLoader resourceLoader;

    @Value("${dian.emisor.nit:900344301}") private String nitEmisor;
    @Value("${dian.emisor.dv:3}") private String dvEmisor;
    @Value("${dian.emisor.nombre:SOLUCION E INNOVACION TECNOLOGICA S.A.S.}") private String nombreEmisor;
    @Value("${dian.emisor.nombre-comercial:SOLINTECH S.A.S.}") private String nombreComercial;
    @Value("${dian.emisor.direccion:}") private String direccionEmisor;
    @Value("${dian.emisor.ciudad:Cali}") private String ciudadEmisor;
    @Value("${dian.emisor.departamento:Valle del Cauca}") private String departamentoEmisor;
    @Value("${dian.emisor.correo:}") private String correoEmisor;
    @Value("${dian.emisor.telefono:}") private String telefonoEmisor;
    @Value("${dian.emisor.actividad-economica:}") private String actividadEconomica;
    @Value("${dian.emisor.responsabilidades:}") private String responsabilidades;
    @Value("${dian.autorizacion.numero:}") private String autorizacion;
    @Value("${dian.autorizacion.prefijo:}") private String prefijoAutorizado;
    @Value("${dian.autorizacion.desde:}") private String rangoDesde;
    @Value("${dian.autorizacion.hasta:}") private String rangoHasta;
    @Value("${dian.autorizacion.fecha-inicio:}") private String fechaInicioAutorizacion;
    @Value("${dian.autorizacion.fecha-fin:}") private String fechaFinAutorizacion;
    @Value("${dian.qr-url-habilitacion:}") private String qrHabilitacion;
    @Value("${dian.qr-url-produccion:}") private String qrProduccion;
    @Value("${dian.ambiente:2}") private String ambiente;
    @Value("${factura.pdf.logo:}") private String logoLocation;
    @Value("${factura.pdf.cajero:}") private String cajero;
    @Value("${factura.pdf.caja:}") private String caja;
    @Value("${factura.pdf.proveedor-tecnologico:}") private String proveedorTecnologico;
    @Value("${factura.pdf.medio-pago:}") private String medioPago;

    public FacturaPdfService(FacturaRepository facturaRepository,
            FacturaDetalleRepository detalleRepository, ResourceLoader resourceLoader) {
        this.facturaRepository = facturaRepository;
        this.detalleRepository = detalleRepository;
        this.resourceLoader = resourceLoader;
        MONEY.setMinimumFractionDigits(2);
        MONEY.setMaximumFractionDigits(2);
    }

    @Transactional(readOnly = true)
    public byte[] generar(Long id) {
        Factura factura = facturaRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No existe la factura con ID " + id));
        List<FacturaDetalle> detalles = detalleRepository.findByFacturaId(id);
        if (detalles == null || detalles.isEmpty()) {
            throw new IllegalStateException("La factura no tiene líneas de detalle.");
        }
        if (factura.getCufe() == null || factura.getCufe().isBlank()) {
            throw new IllegalStateException("La factura no tiene CUFE. Genere el XML antes de crear el PDF.");
        }

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            // Dimensiones del documento de referencia: 227 x 1009 puntos.
            PageSize receipt = new PageSize(227, 1009);
            PdfDocument pdf = new PdfDocument(new PdfWriter(out));
            Document doc = new Document(pdf, receipt);
            doc.setMargins(12, 12, 12, 12);
            doc.setFontSize(6.2f);

            addLogo(doc);
            addEmitter(doc);
            addSeparator(doc);
            addCentered(doc, "FACTURA ELECTRÓNICA DE VENTA", 7.4f, true);
            addSeparator(doc);
            addInvoiceData(doc, factura);
            addSection(doc, "CLIENTE / ADQUIRENTE");
            addCustomer(doc, factura);
            addSection(doc, "LÍNEAS DE BIENES / SERVICIOS");
            addLines(doc, detalles);
            addTotals(doc, factura, detalles);
            addPayments(doc);
            addFooter(doc, pdf, factura);
            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Error generando representación gráfica: " + e.getMessage(), e);
        }
    }

    private void addLogo(Document doc) throws Exception {
        if (logoLocation == null || logoLocation.isBlank()) return;
        Resource resource = resourceLoader.getResource(logoLocation);
        if (!resource.exists()) return;
        try (InputStream in = resource.getInputStream()) {
            Image logo = new Image(ImageDataFactory.create(in.readAllBytes()));
            logo.scaleToFit(175, 65);
            logo.setHorizontalAlignment(HorizontalAlignment.CENTER);
            doc.add(logo);
        }
    }

    private void addEmitter(Document doc) {
        addCentered(doc, nombreComercial, 8.2f, true);
        addCentered(doc, nombreEmisor, 6.6f, true);
        addCentered(doc, "NIT. " + nitEmisor + "-" + dvEmisor, 6.4f, true);
        if (!responsabilidades.isBlank()) addCentered(doc, responsabilidades, 5.8f, false);
        if (!actividadEconomica.isBlank()) addCentered(doc, "Actividad económica: " + actividadEconomica, 5.7f, false);
        if (!direccionEmisor.isBlank()) addCentered(doc, direccionEmisor + ", " + ciudadEmisor + ", " + departamentoEmisor + ", COLOMBIA", 5.6f, false);
        if (!telefonoEmisor.isBlank()) addCentered(doc, "Tel. " + telefonoEmisor, 5.6f, false);
        if (!correoEmisor.isBlank()) addCentered(doc, "Correo. " + correoEmisor, 5.6f, false);
    }

    private void addInvoiceData(Document doc, Factura f) {
        Table t = twoColumn();
        row(t, "Número", safe(f.getPrefijo()) + "-" + safe(f.getNumero()));
        row(t, "Tipo de Factura", "01 - Factura de Venta");
        row(t, "Tipo de Operación", "10 - Estándar");
        row(t, "Fecha de Generación", date(f.getFecha()));
        row(t, "Fecha de Validación", date(f.getFechaValidacionDian()));
        row(t, "Fecha de Vencimiento", "No aplica");
        if (!autorizacion.isBlank()) row(t, "No. de Autorización DIAN", autorizacion);
        if (!prefijoAutorizado.isBlank() || !rangoDesde.isBlank() || !rangoHasta.isBlank())
            row(t, "Rango Autorizado", prefijoAutorizado + " " + rangoDesde + " al " + rangoHasta);
        if (!fechaInicioAutorizacion.isBlank() || !fechaFinAutorizacion.isBlank())
            row(t, "Vigencia de Autorización", fechaInicioAutorizacion + " al " + fechaFinAutorizacion);
        if (!caja.isBlank()) row(t, "Caja", caja);
        if (!cajero.isBlank()) row(t, "Cajero", cajero);
        doc.add(t);
    }

    private void addCustomer(Document doc, Factura f) {
        Table t = twoColumn();
        row(t, "Nombre", safe(f.getClienteNombre()));
        row(t, "Identificación", "(" + safe(f.getClienteTipoDocumento()) + ") " + safe(f.getClienteNumeroDocumento()));
        row(t, "Correo Electrónico", safe(f.getClienteCorreo()));
        row(t, "Dirección", safe(f.getClienteDireccion()));
        row(t, "Ciudad", safe(f.getClienteMunicipio()));
        row(t, "Departamento", safe(f.getClienteDepartamento()));
        row(t, "País", safe(f.getClientePais()));
        doc.add(t);
    }

    private void addLines(Document doc, List<FacturaDetalle> details) {
        for (int i = 0; i < details.size(); i++) {
            FacturaDetalle d = details.get(i);
            Table line = new Table(UnitValue.createPercentArray(new float[]{68, 32})).useAllAvailableWidth();
            line.setFixedLayout();
            String desc = (i + 1) + " - " + safe(d.getCodigoProducto()) + " - " + safe(d.getDescripcion());
            line.addCell(cell(desc, true, TextAlignment.LEFT, false));
            line.addCell(cell("x" + number(d.getCantidad()) + " / " + safe(d.getCodigoUnidadMedida()), false, TextAlignment.RIGHT, false));
            line.addCell(cell("Código: " + safe(d.getCodigoProducto()), false, TextAlignment.LEFT, false));
            line.addCell(cell(money(d.getTotal()), true, TextAlignment.RIGHT, false));
            String tax = taxName(d.getCodigoImpuesto()) + " " + number(d.getPorcentajeIva()) + "%";
            line.addCell(cell(tax, false, TextAlignment.LEFT, false));
            line.addCell(cell(money(d.getValorImpuesto()), false, TextAlignment.RIGHT, false));
            doc.add(line);
        }
        addSeparator(doc);
    }

    private void addTotals(Document doc, Factura f, List<FacturaDetalle> details) {
        BigDecimal taxes = details.stream().map(d -> zero(d.getValorImpuesto())).reduce(BigDecimal.ZERO, BigDecimal::add);
        Table t = twoColumn();
        total(t, "SUBTOTAL", zero(f.getSubtotal()), true);
        total(t, "- Descuentos servicios/productos", BigDecimal.ZERO, false);
        total(t, "+ Recargos servicios/productos", BigDecimal.ZERO, false);
        total(t, "TOTAL BRUTO", zero(f.getSubtotal()), true);
        total(t, "TOTAL IMPUESTOS", taxes, true);
        total(t, "TOTAL NETO", zero(f.getTotal()), true);
        total(t, "TOTAL", zero(f.getTotal()), true);
        total(t, "- Total Anticipos", BigDecimal.ZERO, false);
        total(t, "TOTAL A PAGAR", zero(f.getTotal()), true);
        doc.add(t);
        BigDecimal units = details.stream().map(d -> zero(d.getCantidad())).reduce(BigDecimal.ZERO, BigDecimal::add);
        addText(doc, "Unidades de Medida: x" + number(units) + "    TOTAL LÍNEAS = " + details.size(), 5.3f, false, TextAlignment.LEFT);
    }

    private void addPayments(Document doc) {
        addSection(doc, "PAGOS");
        Table t = twoColumn();
        row(t, "Pago 1", "");
        row(t, "Forma", "Contado");
        row(t, "Medio", medioPago.isBlank() ? "No informado" : medioPago);
        doc.add(t);
        addSeparator(doc);
        if (!cajero.isBlank()) addText(doc, "Cajero: " + cajero, 5.5f, false, TextAlignment.LEFT);
    }

    private void addFooter(Document doc, PdfDocument pdf, Factura f) throws Exception {
        String qrText = readQr(f.getXmlGenerado());
        if (qrText.isBlank()) qrText = readQr(f.getXmlFirmado());
        if (qrText.isBlank()) {
            String base = "1".equals(ambiente) ? qrProduccion : qrHabilitacion;
            if (base != null && !base.isBlank()) qrText = base + f.getCufe();
        }

        if (!qrText.isBlank()) {
            BarcodeQRCode qr = new BarcodeQRCode(qrText);
            Image image = new Image(qr.createFormXObject(pdf));
            image.scaleToFit(180, 180);
            image.setHorizontalAlignment(HorizontalAlignment.CENTER);
            doc.add(image);
        }
        addText(doc, "CUFE:", 5.8f, true, TextAlignment.LEFT);
        addText(doc, f.getCufe(), 5.0f, false, TextAlignment.LEFT);
        if (f.getXmlDocumentKey() != null && !f.getXmlDocumentKey().isBlank())
            addText(doc, "UUID: " + f.getXmlDocumentKey(), 5.0f, false, TextAlignment.LEFT);
        addSeparator(doc);
        if (!proveedorTecnologico.isBlank()) addText(doc, "PROVEEDOR TECNOLÓGICO: " + proveedorTecnologico, 5.0f, true, TextAlignment.LEFT);
        addText(doc, "Documento electrónico generado por FacturadorDIAN.", 5.0f, false, TextAlignment.LEFT);
    }

    private String readQr(String xml) {
        if (xml == null || xml.isBlank()) return "";
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            var parsed = factory.newDocumentBuilder().parse(new java.io.ByteArrayInputStream(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            NodeList nodes = parsed.getElementsByTagNameNS("*", "QRCode");
            return nodes.getLength() == 0 ? "" : nodes.item(0).getTextContent().trim();
        } catch (Exception e) {
            return "";
        }
    }

    private static Table twoColumn() {
        Table t = new Table(UnitValue.createPercentArray(new float[]{48, 52})).useAllAvailableWidth();
        t.setFixedLayout();
        return t;
    }

    private static void row(Table t, String label, String value) {
        t.addCell(cell(label, false, TextAlignment.LEFT, false));
        t.addCell(cell(value, false, TextAlignment.LEFT, false));
    }

    private static void total(Table t, String label, BigDecimal amount, boolean bold) {
        t.addCell(cell(label, bold, TextAlignment.LEFT, false));
        t.addCell(cell(money(amount), bold, TextAlignment.RIGHT, false));
    }

    private static Cell cell(String value, boolean bold, TextAlignment align, boolean border) {
        Paragraph p = new Paragraph(value == null ? "" : value).setFontSize(5.35f).setFontColor(TEXT).setMargin(0);
        if (bold) p.setBold();
        Cell c = new Cell().add(p).setPaddingTop(1.1f).setPaddingBottom(1.1f).setPaddingLeft(1.5f).setPaddingRight(1.5f);
        c.setBorder(border ? new DashedBorder(GRID, .35f) : Border.NO_BORDER);
        c.setTextAlignment(align);
        return c;
    }

    private static void addSection(Document doc, String text) {
        Paragraph p = new Paragraph(text).setFontSize(6.6f).setBold().setTextAlignment(TextAlignment.CENTER)
                .setBorderTop(new DashedBorder(TEXT, .55f)).setBorderBottom(new DashedBorder(TEXT, .55f))
                .setPaddingTop(2).setPaddingBottom(2).setMarginTop(2).setMarginBottom(2);
        doc.add(p);
    }

    private static void addSeparator(Document doc) {
        doc.add(new Paragraph(" ").setFontSize(1).setBorderBottom(new DashedBorder(TEXT, .5f))
                .setMarginTop(1).setMarginBottom(1).setPadding(0));
    }

    private static void addCentered(Document doc, String text, float size, boolean bold) {
        addText(doc, text, size, bold, TextAlignment.CENTER);
    }

    private static void addText(Document doc, String text, float size, boolean bold, TextAlignment alignment) {
        Paragraph p = new Paragraph(text == null ? "" : text).setFontSize(size).setFontColor(TEXT)
                .setTextAlignment(alignment).setMargin(0).setMultipliedLeading(1.0f);
        if (bold) p.setBold();
        doc.add(p);
    }

    private static String taxName(String code) {
        if (code == null) return "IMP";
        return switch (code) {
            case "01" -> "IVA";
            case "04" -> "INC";
            case "03" -> "ICA";
            case "02" -> "IC";
            default -> code;
        };
    }

    private static String date(java.time.LocalDateTime value) {
        return value == null ? "Pendiente" : value.format(DATE);
    }

    private static String safe(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static BigDecimal zero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static String number(BigDecimal value) {
        return value == null ? "0,00" : value.stripTrailingZeros().toPlainString().replace(".", ",");
    }

    private static String money(BigDecimal value) {
        return "$" + MONEY.format(zero(value));
    }
}
