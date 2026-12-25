package com.solintech.facturador.entity;

import java.time.LocalDateTime;
import jakarta.persistence.*;
import lombok.Data;

@Entity
@Table(name = "documento_pos_contingencia",
       indexes = @Index(name = "ix_pos_cont_estado", columnList = "estado"))
@Data
public class DocumentoPosContingencia {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "documento_pos_id", nullable = false, unique = true)
    private DocumentoPos documentoPos;

    @Column(length = 20, nullable = false)
    private String tipo = "DIAN_08";

    @Column(length = 30, nullable = false)
    private String estado = "PREPARADA";

    private Integer codigoHttp;
    private Integer intentosPrevios;
    private LocalDateTime fechaDeteccion;
    private LocalDateTime fechaEntrega;
    private LocalDateTime fechaRestablecimiento;
    private LocalDateTime fechaLimiteTransmision;
    private LocalDateTime fechaTransmision;

    @Column(length = 500)
    private String destinatarioCorreo;

    @Column(columnDefinition = "LONGTEXT")
    private String evidenciaTecnica;

    @Column(columnDefinition = "LONGTEXT")
    private String xmlTipo08Firmado;

    @Column(columnDefinition = "LONGTEXT")
    private String respuestaTransmision;

    @Column(length = 2000)
    private String mensaje;
}
