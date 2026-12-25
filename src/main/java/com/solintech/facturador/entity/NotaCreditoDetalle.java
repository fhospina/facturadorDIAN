package com.solintech.facturador.entity;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;

@Entity
@Table(name = "nota_credito_detalle")
@Data
public class NotaCreditoDetalle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "nota_credito_id", nullable = false)
    @JsonIgnore
    private NotaCredito notaCredito;

    // Referencia opcional a la línea original. Los demás campos son una copia.
    private Long facturaDetalleId;

    @Column(length = 300)
    private String descripcion;
    private BigDecimal cantidad;
    private BigDecimal precioUnitario;
    private BigDecimal subtotal;
    private BigDecimal porcentajeIva;
    private String codigoImpuesto;
    private BigDecimal valorImpuesto;
    private BigDecimal total;
    private String unidadMedida;
    private String codigoProducto;
    private String codigoUnidadMedida;
    private String codigoTributo;
    private String codigoCategoriaTributaria;
}
