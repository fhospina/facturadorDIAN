package com.solintech.facturador.entity;


import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.*;
import lombok.Data;

@Entity
@Data
public class Factura {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Numeración
    private String prefijo;
    private Long numero;

    private LocalDateTime fecha;

    // Valores económicos
    private BigDecimal subtotal;
    private BigDecimal totalIva;
    private BigDecimal total;

    // Identificación CUFE
    @Column(length = 96)
    private String cufe;

    // Estado del proceso
    private int estado;

    // Información del adquiriente
    private String clienteTipoDocumento;
    private String clienteNumeroDocumento;
    private String clienteDigitoVerificacion;

    @Column(length = 200)
    private String clienteNombre;
    @Column(length = 100)
    private String clienteNombres;

    @Column(length = 100)
    private String clienteApellidos;

    @Column(length = 10)
    private String clienteCodigoPostal;
    private String clienteResponsabilidadFiscal;

    private String clienteDireccion;
    private String clienteCorreo;

    // Información adicional del adquiriente
    private String clienteMunicipio;
    private String clienteDepartamento;
    private String clientePais;

    private String clienteCodigoMunicipio;
    private String clienteCodigoDepartamento;
    private String clienteCodigoPais;

    private String clienteTipoPersona;
    private String clienteRegimenFiscal;    
 // Estado de validación DIAN
    @Column(length = 30)
    private String estadoDian = "PENDIENTE";

    // Identificador de seguimiento del envío
    @Column(length = 100)
    private String zipKey;

    // Identificador del documento en DIAN
    @Column(length = 100)
    private String xmlDocumentKey;

    // XML generado
    @Column(columnDefinition = "LONGTEXT")
    private String xmlGenerado;

    // XML firmado
    @Column(columnDefinition = "LONGTEXT")
    private String xmlFirmado;

    // Respuesta de DIAN
    @Column(columnDefinition = "LONGTEXT")
    private String respuestaDian;

    // Mensaje de validación
    @Column(columnDefinition = "LONGTEXT")
    private String mensajeDian;

    // Fechas del proceso
    private LocalDateTime fechaEnvioDian;
    private LocalDateTime fechaValidacionDian;
    @Column(columnDefinition = "LONGTEXT")
    private String respuestaEstadoDian;

    @Column(columnDefinition = "LONGTEXT")
    private String applicationResponse;
    // Detalles de factura
    @OneToMany(
        mappedBy = "factura",
        cascade = CascadeType.ALL,
        orphanRemoval = true
    )
    private List<FacturaDetalle> detalles = new ArrayList<>();

    public void agregarDetalle(FacturaDetalle detalle) {
        detalles.add(detalle);
        detalle.setFactura(this);
    }

    public void eliminarDetalle(FacturaDetalle detalle) {
        detalles.remove(detalle);
        detalle.setFactura(null);
    }
}
