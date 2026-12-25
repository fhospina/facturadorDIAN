package com.solintech.facturador.enums;

public enum TipoIdentificacionDIAN {

    REGISTRO_CIVIL("11", "Registro civil"),
    TARJETA_IDENTIDAD("12", "Tarjeta de identidad"),
    CEDULA_CIUDADANIA("13", "Cédula de ciudadanía"),
    TARJETA_EXTRANJERIA("21", "Tarjeta de extranjería"),
    CEDULA_EXTRANJERIA("22", "Cédula de extranjería"),
    NIT("31", "NIT"),
    PASAPORTE("41", "Pasaporte"),
    DOCUMENTO_EXTRANJERO("42", "Documento extranjero"),
    PEP("47", "Permiso Especial de Permanencia"),
    PPT("48", "Permiso por Protección Temporal");

    private final String codigo;
    private final String descripcion;

    TipoIdentificacionDIAN(String codigo, String descripcion) {
        this.codigo = codigo;
        this.descripcion = descripcion;
    }

    public String getCodigo() {
        return codigo;
    }

    public String getDescripcion() {
        return descripcion;
    }
}
