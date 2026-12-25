package com.solintech.facturador.dto;

import lombok.Data;

@Data
public class DocumentoPosContingenciaRequest {
    private Integer codigoHttp;
    private Integer intentosPrevios;
    private String evidenciaTecnica;
    private String xmlGenerado;
    private String destinatarioCorreo;
}
