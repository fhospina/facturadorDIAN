package com.solintech.facturador.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import com.solintech.facturador.entity.NotaCredito;

public interface NotaCreditoRepository extends JpaRepository<NotaCredito, Long> {
    List<NotaCredito> findByFacturaId(Long facturaId);
    boolean existsByPrefijoAndNumero(String prefijo, Long numero);
}
