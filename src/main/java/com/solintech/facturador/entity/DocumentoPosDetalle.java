package com.solintech.facturador.entity;

import java.math.BigDecimal;
import jakarta.persistence.*;
import lombok.Data;

@Entity
@Table(name = "documento_pos_detalle")
@Data
public class DocumentoPosDetalle {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "documento_pos_id", nullable = false)
    private DocumentoPos documentoPos;

    @Column(length = 80) private String codigoProducto;
    @Column(length = 20) private String codigoEstandar = "999";
    @Column(length = 250, nullable = false) private String descripcion;
    @Column(length = 10) private String unidadMedida = "NIU";
    @Column(precision = 19, scale = 6) private BigDecimal cantidad;
    @Column(precision = 19, scale = 6) private BigDecimal precioUnitario;
    @Column(precision = 19, scale = 2) private BigDecimal descuento = BigDecimal.ZERO;
    @Column(precision = 19, scale = 2) private BigDecimal subtotal;
    @Column(precision = 8, scale = 4) private BigDecimal porcentajeIva = BigDecimal.ZERO;
    @Column(precision = 19, scale = 2) private BigDecimal valorIva = BigDecimal.ZERO;
    @Column(precision = 8, scale = 4) private BigDecimal porcentajeInc = BigDecimal.ZERO;
    @Column(precision = 19, scale = 2) private BigDecimal valorInc = BigDecimal.ZERO;
    @Column(precision = 19, scale = 2) private BigDecimal total;
    @Column(length = 10) private String codigoDepartamento;
}
