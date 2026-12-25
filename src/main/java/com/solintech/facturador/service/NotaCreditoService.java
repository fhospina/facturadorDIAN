package com.solintech.facturador.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.ZoneId;
import com.solintech.facturador.dto.DianFacturaSyncResultado;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.solintech.facturador.dto.NotaCreditoRequest;
import com.solintech.facturador.dto.NotaCreditoResponse;
import com.solintech.facturador.entity.Factura;
import com.solintech.facturador.entity.FacturaDetalle;
import com.solintech.facturador.entity.NotaCredito;
import com.solintech.facturador.entity.NotaCreditoDetalle;
import com.solintech.facturador.repository.FacturaRepository;
import com.solintech.facturador.repository.NotaCreditoRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class NotaCreditoService {

    private static final String ESTADO_FACTURA_VALIDADA = "VALIDADA";

    private final FacturaRepository facturaRepository;
    private final NotaCreditoRepository notaCreditoRepository;
    private final com.solintech.facturador.ubl.UblCreditNoteBuilder creditNoteBuilder;
    private final FirmaService firmaService;
    private final DianHabService dianHabService;

    @Transactional
    public NotaCreditoResponse crear(NotaCreditoRequest request) {

        Factura factura = facturaRepository.findById(request.getFacturaId())
            .orElseThrow(() -> new IllegalArgumentException(
                "No existe la factura con ID " + request.getFacturaId()));

        if (!StringUtils.hasText(factura.getCufe())) {
            throw new IllegalStateException(
                "No se puede crear la nota: la factura original no tiene CUFE.");
        }

        // No confundir Factura.estado (estado interno actual) con validación DIAN.
        if (!ESTADO_FACTURA_VALIDADA.equalsIgnoreCase(factura.getEstadoDian())) {
            throw new IllegalStateException(
                "La factura original no tiene estado DIAN VALIDADA. Estado actual: "
                + factura.getEstadoDian()
                + ". Primero debe consultarse y persistirse el resultado de validación DIAN.");
        }

        if (request.getDetalles() == null || request.getDetalles().isEmpty()) {
            throw new IllegalArgumentException(
                "La nota crédito debe contener al menos una línea.");
        }

        if (notaCreditoRepository.existsByPrefijoAndNumero(
                request.getPrefijo().trim(), request.getNumero())) {
            throw new IllegalStateException(
                "Ya existe una nota crédito con el prefijo y número indicados.");
        }

        Map<Long, FacturaDetalle> originales = new HashMap<>();
        for (FacturaDetalle detalle : factura.getDetalles()) {
            originales.put(detalle.getId(), detalle);
        }

        NotaCredito nota = new NotaCredito();
        nota.setFactura(factura);
        nota.setPrefijo(request.getPrefijo().trim());
        nota.setNumero(request.getNumero());
        nota.setFecha(LocalDateTime.now(ZoneId.of("America/Bogota")));
        nota.setCodigoMotivo(request.getCodigoMotivo().trim());
        nota.setMotivo(request.getMotivo());
        nota.setEstadoDian("BORRADOR");

        // Sumar cantidades ya registradas en notas anteriores (incluidos borradores,
        // que reservan la cantidad para evitar sobreacreditarla).
        Map<Long, BigDecimal> cantidadesYaAcreditadas = new HashMap<>();
        for (NotaCredito existente : notaCreditoRepository.findByFacturaId(factura.getId())) {
            if (existente.getDetalles() == null) continue;
            for (NotaCreditoDetalle detalleExistente : existente.getDetalles()) {
                if (detalleExistente.getFacturaDetalleId() != null) {
                    cantidadesYaAcreditadas.merge(
                        detalleExistente.getFacturaDetalleId(),
                        zero(detalleExistente.getCantidad()), BigDecimal::add);
                }
            }
        }

        Map<Long, BigDecimal> cantidadesSolicitadas = new HashMap<>();
        Set<Long> lineasProcesadas = new HashSet<>();
        BigDecimal subtotalNota = BigDecimal.ZERO;
        BigDecimal ivaNota = BigDecimal.ZERO;
        BigDecimal totalNota = BigDecimal.ZERO;

        for (NotaCreditoRequest.Linea linea : request.getDetalles()) {
            if (linea == null || linea.getFacturaDetalleId() == null
                    || linea.getCantidad() == null || linea.getCantidad().signum() <= 0) {
                throw new IllegalArgumentException("Cada línea debe indicar detalle original y cantidad positiva.");
            }
            if (!lineasProcesadas.add(linea.getFacturaDetalleId())) {
                throw new IllegalArgumentException(
                    "La línea original " + linea.getFacturaDetalleId() + " está repetida en la solicitud.");
            }
            FacturaDetalle original = originales.get(linea.getFacturaDetalleId());

            if (original == null) {
                throw new IllegalArgumentException(
                    "La línea " + linea.getFacturaDetalleId()
                    + " no pertenece a la factura original.");
            }

            BigDecimal precio = linea.getPrecioUnitario() != null
                ? linea.getPrecioUnitario()
                : original.getPrecioUnitario();

            if (precio == null || precio.signum() < 0) {
                throw new IllegalArgumentException(
                    "Precio unitario inválido en la línea " + original.getId());
            }

            if (original.getCantidad() == null || original.getCantidad().signum() <= 0) {
                throw new IllegalStateException(
                    "La cantidad original no es válida en la línea " + original.getId());
            }

            BigDecimal yaAcreditada = cantidadesYaAcreditadas.getOrDefault(
                original.getId(), BigDecimal.ZERO);
            BigDecimal solicitada = cantidadesSolicitadas.merge(
                original.getId(), linea.getCantidad(), BigDecimal::add);
            if (yaAcreditada.add(solicitada).compareTo(original.getCantidad()) > 0) {
                throw new IllegalArgumentException(
                    "La cantidad solicitada más las notas crédito anteriores supera "
                    + "la cantidad facturada en la línea " + original.getId()
                    + ". Facturada: " + original.getCantidad()
                    + ", ya acreditada: " + yaAcreditada
                    + ", solicitada: " + solicitada);
            }

            BigDecimal porcentajeIva = zero(original.getPorcentajeIva());
            BigDecimal subtotal = precio.multiply(linea.getCantidad())
                .setScale(2, RoundingMode.HALF_UP);
            BigDecimal impuesto = subtotal.multiply(porcentajeIva)
                .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
            BigDecimal totalLinea = subtotal.add(impuesto);

            NotaCreditoDetalle detalle = new NotaCreditoDetalle();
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
            detalle.setCodigoCategoriaTributaria(
                original.getCodigoCategoriaTributaria());

            nota.agregarDetalle(detalle);

            subtotalNota = subtotalNota.add(subtotal);
            ivaNota = ivaNota.add(impuesto);
            totalNota = totalNota.add(totalLinea);
        }

        nota.setSubtotal(subtotalNota.setScale(2, RoundingMode.HALF_UP));
        nota.setTotalIva(ivaNota.setScale(2, RoundingMode.HALF_UP));
        nota.setTotal(totalNota.setScale(2, RoundingMode.HALF_UP));

        NotaCredito guardada = notaCreditoRepository.save(nota);
        return toResponse(guardada);
    }

    /**
     * Genera, firma y transmite la nota crédito individualmente mediante SendBillSync.
     * No reintenta automáticamente ante un error de transporte.
     */
    @Transactional
    public DianFacturaSyncResultado enviarSync(Long id) {
        NotaCredito nota = notaCreditoRepository.findById(id)
            .orElseThrow(() -> new IllegalArgumentException("No existe la nota crédito con ID " + id));

        String estado = nota.getEstadoDian();
        if ("VALIDADA".equalsIgnoreCase(estado)) {
            throw new IllegalStateException("La nota crédito ya fue validada por DIAN.");
        }
        if ("ENVIADA".equalsIgnoreCase(estado) || "PROCESANDO".equalsIgnoreCase(estado)
                || "PENDIENTE_ENVIO".equalsIgnoreCase(estado) || "ERROR_ENVIO".equalsIgnoreCase(estado)) {
            throw new IllegalStateException("La nota crédito ya tiene un intento de transmisión (" + estado
                + "). Verifique en DIAN antes de intentar un nuevo envío.");
        }
        if (nota.getFactura() == null
                || !"VALIDADA".equalsIgnoreCase(nota.getFactura().getEstadoDian())) {
            throw new IllegalStateException("La factura original debe estar VALIDADA por DIAN.");
        }

        try {
            String xml = creditNoteBuilder.buildXml(nota); // Calcula y asigna el CUDE.
            nota.setXmlGenerado(xml);
            nota.setEstadoDian("PENDIENTE_ENVIO");
            notaCreditoRepository.saveAndFlush(nota);

            String xmlFirmado = firmaService.firmar(xml.trim());
            nota.setXmlFirmado(xmlFirmado);
            nota.setXmlNombreArchivo(nota.getPrefijo() + nota.getNumero() + ".xml");
            notaCreditoRepository.saveAndFlush(nota);

            DianFacturaSyncResultado resultado =
                dianHabService.enviarFacturaSync(xmlFirmado, nota.getXmlNombreArchivo());

            nota.setRespuestaDian(resultado.respuestaSoap());
            nota.setIdentificadorDian(resultado.xmlDocumentKey());

            if (resultado.isValid() == null) {
                nota.setEstadoDian("ENVIADA");
            } else if (resultado.isValid()) {
                nota.setEstadoDian("VALIDADA");
                nota.setFechaValidacionDian(LocalDateTime.now(ZoneId.of("America/Bogota")));
            } else {
                nota.setEstadoDian("RECHAZADA");
                nota.setFechaValidacionDian(LocalDateTime.now(ZoneId.of("America/Bogota")));
            }
            notaCreditoRepository.saveAndFlush(nota);
            return resultado;

        } catch (Exception ex) {
            // No relanzar: se confirma el estado ERROR_ENVIO y se evita rollback.
            nota.setEstadoDian("ERROR_ENVIO");
            nota.setRespuestaDian(ex.getMessage());
            notaCreditoRepository.saveAndFlush(nota);
            return new DianFacturaSyncResultado(null, null,
                "No fue posible confirmar la respuesta de DIAN.",
                "Verifique en DIAN antes de volver a transmitir.",
                ex.getMessage(), null, null, ex.toString());
        }
    }

    /** Genera y persiste el XML UBL sin firma. La firma se ejecutará en una fase posterior. */
    @Transactional
    public String generarXml(Long id) {
        NotaCredito nota = notaCreditoRepository.findById(id)
            .orElseThrow(() -> new IllegalArgumentException("No existe la nota crédito con ID " + id));
        if ("VALIDADA".equalsIgnoreCase(nota.getEstadoDian())) {
            throw new IllegalStateException("La nota crédito ya fue validada por DIAN y no debe regenerarse.");
        }
        String xml = creditNoteBuilder.buildXml(nota);
        nota.setXmlGenerado(xml);
        notaCreditoRepository.save(nota);
        return xml;
    }

    @Transactional(readOnly = true)
    public String consultarXmlGenerado(Long id) {
        NotaCredito nota = notaCreditoRepository.findById(id)
            .orElseThrow(() -> new IllegalArgumentException("No existe la nota crédito con ID " + id));
        if (nota.getXmlGenerado() == null || nota.getXmlGenerado().isBlank()) {
            throw new IllegalStateException("La nota crédito todavía no tiene XML generado. Ejecute POST /api/notas-credito/{id}/generar-xml.");
        }
        return nota.getXmlGenerado();
    }

    @Transactional(readOnly = true)
    public NotaCreditoResponse consultar(Long id) {
        NotaCredito nota = notaCreditoRepository.findById(id)
            .orElseThrow(() -> new IllegalArgumentException(
                "No existe la nota crédito con ID " + id));
        return toResponse(nota);
    }

    @Transactional(readOnly = true)
    public List<NotaCreditoResponse> listarPorFactura(Long facturaId) {
        return notaCreditoRepository.findByFacturaId(facturaId)
            .stream().map(this::toResponse).toList();
    }

    private NotaCreditoResponse toResponse(NotaCredito nota) {
        Factura factura = nota.getFactura();
        return new NotaCreditoResponse(
            nota.getId(),
            nota.getPrefijo(),
            nota.getNumero(),
            nota.getFecha(),
            factura.getId(),
            factura.getPrefijo() + factura.getNumero(),
            factura.getCufe(),
            nota.getCodigoMotivo(),
            nota.getMotivo(),
            nota.getSubtotal(),
            nota.getTotalIva(),
            nota.getTotal(),
            nota.getCude(),
            nota.getEstadoDian()
        );
    }

    private BigDecimal zero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
