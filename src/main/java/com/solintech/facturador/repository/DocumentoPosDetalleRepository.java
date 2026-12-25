package com.solintech.facturador.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import com.solintech.facturador.entity.DocumentoPosDetalle;

public interface DocumentoPosDetalleRepository extends JpaRepository<DocumentoPosDetalle, Long> {
    List<DocumentoPosDetalle> findByDocumentoPosId(Long documentoPosId);
}
