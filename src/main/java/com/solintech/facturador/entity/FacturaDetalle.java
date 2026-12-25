package com.solintech.facturador.entity;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FacturaDetalle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 300)
    private String descripcion;

    private BigDecimal cantidad;

    private BigDecimal precioUnitario;

    // Base imponible de la línea
    private BigDecimal subtotal;

    // Porcentaje de impuesto: 19, 5, 0, etc.
    private BigDecimal porcentajeIva;

    // Código DIAN: 01 IVA, 04 INC, 03 ICA
    private String codigoImpuesto;

    private BigDecimal valorImpuesto;

    // Total de la línea incluyendo impuestos
    private BigDecimal total;

    // Unidad de medida UBL
    private String unidadMedida;

    // Código interno del producto
    private String codigoProducto;

    private String codigoUnidadMedida;
    private String codigoTributo;
    private String codigoCategoriaTributaria;
    
    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "factura_id")
    private Factura factura;
}
