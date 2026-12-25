package com.solintech.facturador.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.*;
import lombok.Data;

@Entity
@Table(name = "documento_pos", uniqueConstraints = @UniqueConstraint(name = "uk_documento_pos_numero", columnNames = {"prefijo", "numero"}))
@Data
public class DocumentoPos {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Numeración autorizada DIAN
    @Column(length = 4) private String prefijo;
    private Long numero;
    @Column(length = 30) private String numeroAutorizacion;
    private LocalDateTime fechaInicioAutorizacion;
    private LocalDateTime fechaFinAutorizacion;
    private Long rangoDesde;
    private Long rangoHasta;

    // Emisión
    private LocalDateTime fecha;
    @Column(length = 3) private String moneda = "COP";
    @Column(length = 10) private String ambiente = "2"; // 1 producción, 2 habilitación

    // Adquiriente: requerido para POS electrónico
    @Column(length = 2) private String clienteTipoDocumento;
    @Column(length = 30) private String clienteNumeroDocumento;
    @Column(length = 200) private String clienteNombre;
    @Column(length = 200) private String clienteRazonSocial;
    @Column(length = 200) private String clienteCorreo;

    // Totales
    @Column(precision = 19, scale = 2) private BigDecimal subtotal = BigDecimal.ZERO;
    @Column(precision = 19, scale = 2) private BigDecimal totalDescuento = BigDecimal.ZERO;
    @Column(precision = 19, scale = 2) private BigDecimal totalIva = BigDecimal.ZERO;
    @Column(precision = 19, scale = 2) private BigDecimal totalInc = BigDecimal.ZERO;
    @Column(precision = 19, scale = 2) private BigDecimal total = BigDecimal.ZERO;

    // CUDE y trazabilidad DIAN
    @Column(length = 96) private String cude;
    @Column(length = 30) private String estadoDian = "BORRADOR";
    @Column(length = 100) private String xmlDocumentKey;
    @Column(columnDefinition = "LONGTEXT") private String xmlGenerado;
    @Column(columnDefinition = "LONGTEXT") private String xmlFirmado;
    @Column(columnDefinition = "LONGTEXT") private String respuestaDian;
    @Column(columnDefinition = "LONGTEXT") private String mensajeDian;
    private LocalDateTime fechaEnvioDian;
    private LocalDateTime fechaValidacionDian;

    // Datos de operación / caja (extensión DIAN)
    @Column(length = 60) private String codigoCaja;
    @Column(length = 100) private String nombreCajero;
    @Column(length = 60) private String codigoSucursal;

    @OneToMany(mappedBy = "documentoPos", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<DocumentoPosDetalle> detalles = new ArrayList<>();

    public void agregarDetalle(DocumentoPosDetalle detalle) {
        detalles.add(detalle);
        detalle.setDocumentoPos(this);
    }
    public void eliminarDetalle(DocumentoPosDetalle detalle) {
        detalles.remove(detalle);
        detalle.setDocumentoPos(null);
    }
}
