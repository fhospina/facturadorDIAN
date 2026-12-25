package com.solintech.facturador.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.solintech.facturador.entity.DocumentoPos;
import com.solintech.facturador.entity.DocumentoPosDetalle;
import com.solintech.facturador.repository.DocumentoPosRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DocumentoPosService {
    private final DocumentoPosRepository repository;

    @Transactional
    public DocumentoPos crear(DocumentoPos documento) {
        if (documento.getId() != null) throw new IllegalArgumentException("No envíe ID al crear el documento POS.");
        validarMinimo(documento);
        if (repository.existsByPrefijoAndNumero(documento.getPrefijo(), documento.getNumero()))
            throw new IllegalStateException("Ya existe un documento POS con ese prefijo y número.");
        documento.setFecha(documento.getFecha() == null ? LocalDateTime.now(ZoneId.of("America/Bogota")) : documento.getFecha());
        documento.setEstadoDian("BORRADOR");
        recalcular(documento);
        return repository.save(documento);
    }

    @Transactional(readOnly = true)
    public DocumentoPos obtener(Long id) {
        return repository.findById(id).orElseThrow(() -> new IllegalArgumentException("No existe documento POS con ID: " + id));
    }

    @Transactional(readOnly = true)
    public List<DocumentoPos> listar() { return repository.findAll(); }

    @Transactional
    public DocumentoPos agregarDetalle(Long id, DocumentoPosDetalle detalle) {
        DocumentoPos documento = obtener(id);
        exigirBorrador(documento);
        if (detalle.getCantidad() == null || detalle.getCantidad().signum() <= 0) throw new IllegalArgumentException("La cantidad debe ser mayor que cero.");
        if (detalle.getPrecioUnitario() == null || detalle.getPrecioUnitario().signum() < 0) throw new IllegalArgumentException("El precio unitario no puede ser negativo.");
        if (detalle.getDescripcion() == null || detalle.getDescripcion().isBlank()) throw new IllegalArgumentException("La descripción del ítem es obligatoria.");
        detalle.setId(null);
        calcularDetalle(detalle);
        documento.agregarDetalle(detalle);
        recalcular(documento);
        return repository.save(documento);
    }

    @Transactional
    public void eliminar(Long id) {
        DocumentoPos documento = obtener(id);
        exigirBorrador(documento);
        repository.delete(documento);
    }

    private void validarMinimo(DocumentoPos d) {
        if (d.getPrefijo() == null || d.getNumero() == null) throw new IllegalArgumentException("Prefijo y número son obligatorios.");
        if (d.getNumeroAutorizacion() == null || d.getFechaInicioAutorizacion() == null || d.getFechaFinAutorizacion() == null || d.getRangoDesde() == null || d.getRangoHasta() == null)
            throw new IllegalArgumentException("Debe informar autorización, vigencia y rango de numeración DIAN.");
        if (d.getNumero() < d.getRangoDesde() || d.getNumero() > d.getRangoHasta()) throw new IllegalArgumentException("El número está fuera del rango autorizado.");
        if (d.getClienteTipoDocumento() == null || d.getClienteNumeroDocumento() == null || d.getClienteNombre() == null || d.getClienteNombre().isBlank())
            throw new IllegalArgumentException("El POS electrónico requiere tipo y número de identificación y nombre/razón social del adquiriente.");
    }

    private void exigirBorrador(DocumentoPos d) {
        if (!"BORRADOR".equalsIgnoreCase(d.getEstadoDian())) throw new IllegalStateException("Solo se pueden modificar documentos POS en estado BORRADOR.");
    }

    private void calcularDetalle(DocumentoPosDetalle d) {
        BigDecimal cantidad = d.getCantidad();
        BigDecimal base = d.getPrecioUnitario().multiply(cantidad).subtract(nz(d.getDescuento()));
        if (base.signum() < 0) throw new IllegalArgumentException("El descuento no puede superar el valor de la línea.");
        d.setSubtotal(base.setScale(2, java.math.RoundingMode.HALF_UP));
        d.setValorIva(base.multiply(nz(d.getPorcentajeIva())).divide(new BigDecimal("100"), 2, java.math.RoundingMode.HALF_UP));
        d.setValorInc(base.multiply(nz(d.getPorcentajeInc())).divide(new BigDecimal("100"), 2, java.math.RoundingMode.HALF_UP));
        d.setTotal(d.getSubtotal().add(d.getValorIva()).add(d.getValorInc()));
    }

    private void recalcular(DocumentoPos d) {
        BigDecimal subtotal = BigDecimal.ZERO, descuento = BigDecimal.ZERO, iva = BigDecimal.ZERO, inc = BigDecimal.ZERO, total = BigDecimal.ZERO;
        for (DocumentoPosDetalle x : d.getDetalles()) {
            calcularDetalle(x);
            subtotal = subtotal.add(x.getSubtotal());
            descuento = descuento.add(nz(x.getDescuento()));
            iva = iva.add(x.getValorIva()); inc = inc.add(x.getValorInc()); total = total.add(x.getTotal());
        }
        d.setSubtotal(subtotal); d.setTotalDescuento(descuento); d.setTotalIva(iva); d.setTotalInc(inc); d.setTotal(total);
    }
    private BigDecimal nz(BigDecimal n) { return n == null ? BigDecimal.ZERO : n; }
}
