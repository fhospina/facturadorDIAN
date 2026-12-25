package com.solintech.facturador.entity;

import java.time.LocalDateTime;
import jakarta.persistence.*;
import lombok.Data;

@Entity
@Data
@Table(name = "factura_intento")
public class FacturaIntento {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false) private Long facturaId;
    @Column(nullable = false) private Integer version;
    @Column(length = 30) private String estadoDian;
    @Column(length = 96) private String cufe;
    @Column(columnDefinition = "LONGTEXT") private String xmlGenerado;
    @Column(columnDefinition = "LONGTEXT") private String xmlFirmado;
    @Column(columnDefinition = "LONGTEXT") private String respuestaDian;
    @Column(columnDefinition = "LONGTEXT") private String mensajeDian;
    private LocalDateTime fechaRegistro;
}
