package com.solintech.facturador.entity;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;

@Entity
@Table(name = "nota_debito_detalle")
@Data
public class NotaDebitoDetalle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "nota_debito_id", nullable = false)
    @JsonIgnore
    private NotaDebito notaDebito;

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
