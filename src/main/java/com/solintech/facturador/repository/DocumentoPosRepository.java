package com.solintech.facturador.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import com.solintech.facturador.entity.DocumentoPos;

public interface DocumentoPosRepository extends JpaRepository<DocumentoPos, Long> {
    boolean existsByPrefijoAndNumero(String prefijo, Long numero);
}
