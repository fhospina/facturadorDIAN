package com.solintech.facturador.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.solintech.facturador.dto.DianFacturaSyncResultado;
import com.solintech.facturador.dto.NotaDebitoRequest;
import com.solintech.facturador.dto.NotaDebitoResponse;
import com.solintech.facturador.entity.Factura;
import com.solintech.facturador.entity.FacturaDetalle;
import com.solintech.facturador.entity.NotaDebito;
import com.solintech.facturador.entity.NotaDebitoDetalle;
import com.solintech.facturador.repository.FacturaRepository;
import com.solintech.facturador.repository.NotaDebitoRepository;
import com.solintech.facturador.ubl.UblDebitNoteBuilder;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class NotaDebitoService {

    private static final String ESTADO_FACTURA_VALIDADA = "VALIDADA";
    private static final ZoneId ZONA_COLOMBIA = ZoneId.of("America/Bogota");

    private final FacturaRepository facturaRepository;
    private final NotaDebitoRepository notaDebitoRepository;
    private final UblDebitNoteBuilder debitNoteBuilder;
    private final FirmaService firmaService;
    private final DianHabService dianHabService;

    @Transactional
    public NotaDebitoResponse crear(NotaDebitoRequest request) {
        if (request == null) throw new IllegalArgumentException("La solicitud de nota débito es obligatoria.");
        Factura factura = facturaRepository.findById(request.getFacturaId())
            .orElseThrow(() -> new IllegalArgumentException("No existe la factura con ID " + request.getFacturaId()));

        if (!StringUtils.hasText(factura.getCufe()))
            throw new IllegalStateException("La factura original no tiene CUFE.");
        if (!ESTADO_FACTURA_VALIDADA.equalsIgnoreCase(factura.getEstadoDian()))
            throw new IllegalStateException("La factura original debe estar VALIDADA por DIAN. Estado actual: " + factura.getEstadoDian());
        if (factura.getFecha() == null)
            throw new IllegalStateException("La factura original no tiene fecha de emisión.");
        if (request.getDetalles() == null || request.getDetalles().isEmpty())
            throw new IllegalArgumentException("La nota débito debe contener al menos una línea.");
        if (!StringUtils.hasText(request.getPrefijo()) || request.getNumero() == null || request.getNumero() <= 0)
            throw new IllegalArgumentException("El prefijo y número de la nota débito son obligatorios.");
        if (!StringUtils.hasText(request.getCodigoMotivo()))
            throw new IllegalArgumentException("El código de concepto debe corresponder a la tabla DIAN de notas débito.");
        if (!StringUtils.hasText(request.getMotivo()) || request.getMotivo().trim().length() < 20)
            throw new IllegalArgumentException("La descripción del concepto de nota débito debe tener al menos 20 caracteres y corresponder al código DIAN.");

        String prefijo = request.getPrefijo().trim();
        if (notaDebitoRepository.existsByPrefijoAndNumero(prefijo, request.getNumero()))
            throw new IllegalStateException("Ya existe una nota débito con ese prefijo y número.");

        Map<Long, FacturaDetalle> originales = new HashMap<>();
        for (FacturaDetalle d : factura.getDetalles()) originales.put(d.getId(), d);

        NotaDebito nota = new NotaDebito();
        nota.setFactura(factura);
        nota.setPrefijo(prefijo);
        nota.setNumero(request.getNumero());
        nota.setFecha(LocalDateTime.now(ZONA_COLOMBIA));
        nota.setCodigoMotivo(request.getCodigoMotivo().trim());
        nota.setMotivo(request.getMotivo().trim());
        nota.setEstadoDian("BORRADOR");

        Set<Long> procesadas = new HashSet<>();
        BigDecimal subtotalNota = BigDecimal.ZERO;
        BigDecimal ivaNota = BigDecimal.ZERO;
        BigDecimal totalNota = BigDecimal.ZERO;

        for (NotaDebitoRequest.Linea linea : request.getDetalles()) {
            if (linea == null || linea.getFacturaDetalleId() == null || linea.getCantidad() == null || linea.getCantidad().signum() <= 0)
                throw new IllegalArgumentException("Cada línea debe indicar detalle original y cantidad positiva.");
            if (!procesadas.add(linea.getFacturaDetalleId()))
                throw new IllegalArgumentException("El detalle original " + linea.getFacturaDetalleId() + " está repetido.");
            FacturaDetalle original = originales.get(linea.getFacturaDetalleId());
            if (original == null)
                throw new IllegalArgumentException("La línea " + linea.getFacturaDetalleId() + " no pertenece a la factura original.");

            BigDecimal precio = linea.getPrecioUnitario() != null ? linea.getPrecioUnitario() : original.getPrecioUnitario();
            if (precio == null || precio.signum() < 0)
                throw new IllegalArgumentException("Precio unitario inválido en la línea " + original.getId());
            BigDecimal porcentajeIva = zero(original.getPorcentajeIva());
            BigDecimal subtotal = precio.multiply(linea.getCantidad()).setScale(2, RoundingMode.HALF_UP);
            BigDecimal impuesto = subtotal.multiply(porcentajeIva).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
            BigDecimal totalLinea = subtotal.add(impuesto);

            NotaDebitoDetalle detalle = new NotaDebitoDetalle();
            detalle.setFacturaDetalleId(original.getId());
            detalle.setDescripcion(original.getDescripcion());
            detalle.setCantidad(linea.getCantidad());
            detalle.setPrecioUnitario(precio);
            detalle.setSubtotal(subtotal);
            detalle.setPorcentajeIva(porcentajeIva);
            detalle.setCodigoImpuesto(original.getCodigoImpuesto());
            detalle.setValorImpuesto(impuesto);
            detalle.setTotal(totalLinea);
            detalle.setUnidadMedida(original.getUnidadMedida());
            detalle.setCodigoProducto(original.getCodigoProducto());
            detalle.setCodigoUnidadMedida(original.getCodigoUnidadMedida());
            detalle.setCodigoTributo(original.getCodigoTributo());
            detalle.setCodigoCategoriaTributaria(original.getCodigoCategoriaTributaria());
            nota.agregarDetalle(detalle);

            subtotalNota = subtotalNota.add(subtotal);
            ivaNota = ivaNota.add(impuesto);
            totalNota = totalNota.add(totalLinea);
        }

        nota.setSubtotal(subtotalNota.setScale(2, RoundingMode.HALF_UP));
        nota.setTotalIva(ivaNota.setScale(2, RoundingMode.HALF_UP));
        nota.setTotal(totalNota.setScale(2, RoundingMode.HALF_UP));
        return toResponse(notaDebitoRepository.save(nota));
    }

    @Transactional
    public DianFacturaSyncResultado enviarSync(Long id) {
        NotaDebito nota = notaDebitoRepository.findById(id)
            .orElseThrow(() -> new IllegalArgumentException("No existe la nota débito con ID " + id));
        String estado = nota.getEstadoDian();
        if ("VALIDADA".equalsIgnoreCase(estado)) throw new IllegalStateException("La nota débito ya fue validada por DIAN.");
        if ("ENVIADA".equalsIgnoreCase(estado) || "PROCESANDO".equalsIgnoreCase(estado)
                || "PENDIENTE_ENVIO".equalsIgnoreCase(estado) || "ERROR_ENVIO".equalsIgnoreCase(estado))
            throw new IllegalStateException("La nota débito ya tiene un intento de transmisión (" + estado + "). Verifique en DIAN antes de reenviar.");
        if (nota.getFactura() == null || !ESTADO_FACTURA_VALIDADA.equalsIgnoreCase(nota.getFactura().getEstadoDian()))
            throw new IllegalStateException("La factura original debe estar VALIDADA por DIAN.");

        try {
            String xml = debitNoteBuilder.buildXml(nota);
            nota.setXmlGenerado(xml);
            nota.setEstadoDian("PENDIENTE_ENVIO");
            notaDebitoRepository.saveAndFlush(nota);

            String xmlFirmado = firmaService.firmar(xml.trim());
            nota.setXmlFirmado(xmlFirmado);
            nota.setXmlNombreArchivo(nota.getPrefijo() + nota.getNumero() + ".xml");
            notaDebitoRepository.saveAndFlush(nota);

            DianFacturaSyncResultado resultado = dianHabService.enviarFacturaSync(xmlFirmado, nota.getXmlNombreArchivo());
            nota.setRespuestaDian(resultado.respuestaSoap());
            nota.setIdentificadorDian(resultado.xmlDocumentKey());
            if (resultado.isValid() == null) {
                nota.setEstadoDian("ENVIADA");
            } else if (resultado.isValid()) {
                nota.setEstadoDian("VALIDADA");
                nota.setFechaValidacionDian(LocalDateTime.now(ZONA_COLOMBIA));
            } else {
                nota.setEstadoDian("RECHAZADA");
                nota.setFechaValidacionDian(LocalDateTime.now(ZONA_COLOMBIA));
            }
            notaDebitoRepository.saveAndFlush(nota);
            return resultado;
        } catch (Exception ex) {
            nota.setEstadoDian("ERROR_ENVIO");
            nota.setRespuestaDian(ex.getMessage());
            notaDebitoRepository.saveAndFlush(nota);
            return new DianFacturaSyncResultado(null, null,
                "No fue posible confirmar la respuesta de DIAN.",
                "Verifique en DIAN antes de volver a transmitir.", ex.getMessage(), null, null, ex.toString());
        }
    }

    @Transactional
    public String generarXml(Long id) {
        NotaDebito nota = notaDebitoRepository.findById(id)
            .orElseThrow(() -> new IllegalArgumentException("No existe la nota débito con ID " + id));
        if ("VALIDADA".equalsIgnoreCase(nota.getEstadoDian()))
            throw new IllegalStateException("La nota débito ya fue validada por DIAN y no debe regenerarse.");
        String xml = debitNoteBuilder.buildXml(nota);
        nota.setXmlGenerado(xml);
        notaDebitoRepository.save(nota);
        return xml;
    }

    @Transactional(readOnly = true)
    public String consultarXmlGenerado(Long id) {
        NotaDebito nota = notaDebitoRepository.findById(id)
            .orElseThrow(() -> new IllegalArgumentException("No existe la nota débito con ID " + id));
        if (!StringUtils.hasText(nota.getXmlGenerado()))
            throw new IllegalStateException("La nota débito todavía no tiene XML generado. Ejecute POST /api/notas-debito/{id}/generar-xml.");
        return nota.getXmlGenerado();
    }

    @Transactional(readOnly = true)
    public NotaDebitoResponse consultar(Long id) {
        NotaDebito nota = notaDebitoRepository.findById(id)
            .orElseThrow(() -> new IllegalArgumentException("No existe la nota débito con ID " + id));
        return toResponse(nota);
    }

    @Transactional(readOnly = true)
    public List<NotaDebitoResponse> listarPorFactura(Long facturaId) {
        return notaDebitoRepository.findByFacturaId(facturaId).stream().map(this::toResponse).toList();
    }

    private NotaDebitoResponse toResponse(NotaDebito nota) {
        Factura factura = nota.getFactura();
        return new NotaDebitoResponse(nota.getId(), nota.getPrefijo(), nota.getNumero(), nota.getFecha(),
            factura.getId(), factura.getPrefijo() + factura.getNumero(), factura.getCufe(),
            nota.getCodigoMotivo(), nota.getMotivo(), nota.getSubtotal(), nota.getTotalIva(), nota.getTotal(),
            nota.getCude(), nota.getEstadoDian(), nota.getFechaValidacionDian(), nota.getIdentificadorDian());
    }

    private BigDecimal zero(BigDecimal value) { return value == null ? BigDecimal.ZERO : value; }
}
