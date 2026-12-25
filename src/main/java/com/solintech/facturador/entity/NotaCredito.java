package com.solintech.facturador.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;

@Entity
@Table(name = "nota_credito", uniqueConstraints = {
    @UniqueConstraint(name = "uk_nota_credito_numero", columnNames = {"prefijo", "numero"})
})
@Data
public class NotaCredito {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String prefijo;
    private Long numero;
    private LocalDateTime fecha;

    // Factura electrónica original a la que se aplica la nota.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "factura_id", nullable = false)
    @JsonIgnore
    private Factura factura;

    // Código y descripción del motivo de la nota (DiscrepancyResponse UBL).
    @Column(length = 10, nullable = false)
    private String codigoMotivo;

    @Column(length = 500)
    private String motivo;

    private BigDecimal subtotal;
    private BigDecimal totalIva;
    private BigDecimal total;

    // CUDE: 96 caracteres hexadecimales para SHA-384.
    @Column(length = 96, unique = true)
    private String cude;

    // Estado propio del ciclo de transmisión; no reutiliza Factura.estado.
    @Column(length = 30, nullable = false)
    private String estadoDian = "BORRADOR";

    @Column(length = 100)
    private String xmlNombreArchivo;

    @Column(columnDefinition = "LONGTEXT")
    private String xmlGenerado;

    @Column(columnDefinition = "LONGTEXT")
    private String xmlFirmado;

    @Column(columnDefinition = "LONGTEXT")
    private String respuestaDian;

    @Column(length = 100)
    private String identificadorDian;

    private LocalDateTime fechaValidacionDian;

    @OneToMany(mappedBy = "notaCredito", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<NotaCreditoDetalle> detalles = new ArrayList<>();

    public void agregarDetalle(NotaCreditoDetalle detalle) {
        detalles.add(detalle);
        detalle.setNotaCredito(this);
    }

    public void eliminarDetalle(NotaCreditoDetalle detalle) {
        detalles.remove(detalle);
        detalle.setNotaCredito(null);
    }
}
