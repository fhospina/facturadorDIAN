package com.solintech.facturador.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import com.solintech.facturador.entity.DocumentoPosContingencia;

public interface DocumentoPosContingenciaRepository extends JpaRepository<DocumentoPosContingencia, Long> {
    Optional<DocumentoPosContingencia> findByDocumentoPosId(Long documentoPosId);
    List<DocumentoPosContingencia> findByEstadoIn(List<String> estados);
}
