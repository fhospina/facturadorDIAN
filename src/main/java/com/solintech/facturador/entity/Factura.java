package com.solintech.facturador.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
//import jakarta.persistence.ManyToOne;
import lombok.Data;

@Entity
@Data
public class Factura {

	@Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String prefijo;
    private Long numero;

    private LocalDateTime fecha;

    private BigDecimal total;
    private BigDecimal totalIva;
    private BigDecimal subtotal;
    private String cufe;
    private int estado;
    private String clienteTipoDocumento;
    private String clienteNumeroDocumento;
    private String clienteNombre;
    private String clienteResponsabilidadFiscal;
    private String clienteDireccion;
    private String clienteCorreo;    
}
