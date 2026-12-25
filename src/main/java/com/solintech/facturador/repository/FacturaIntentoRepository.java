package com.solintech.facturador.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import com.solintech.facturador.entity.FacturaIntento;

public interface FacturaIntentoRepository extends JpaRepository<FacturaIntento, Long> {
    List<FacturaIntento> findByFacturaIdOrderByVersionAsc(Long facturaId);
    long countByFacturaId(Long facturaId);
}
