package com.solintech.facturador.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;

@Entity
@Table(name = "nota_debito", uniqueConstraints = {
    @UniqueConstraint(name = "uk_nota_debito_numero", columnNames = {"prefijo", "numero"})
})
@Data
public class NotaDebito {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String prefijo;
    private Long numero;
    private LocalDateTime fecha;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "factura_id", nullable = false)
    @JsonIgnore
    private Factura factura;

    @Column(length = 10, nullable = false)
    private String codigoMotivo;

    @Column(length = 500)
    private String motivo;

    private BigDecimal subtotal;
    private BigDecimal totalIva;
    private BigDecimal total;

    @Column(length = 96, unique = true)
    private String cude;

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

    @OneToMany(mappedBy = "notaDebito", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<NotaDebitoDetalle> detalles = new ArrayList<>();

    public void agregarDetalle(NotaDebitoDetalle detalle) {
        detalles.add(detalle);
        detalle.setNotaDebito(this);
    }

    public void eliminarDetalle(NotaDebitoDetalle detalle) {
        detalles.remove(detalle);
        detalle.setNotaDebito(null);
    }
}
