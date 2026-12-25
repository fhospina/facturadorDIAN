package com.solintech.facturador.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import com.solintech.facturador.entity.NotaDebito;

public interface NotaDebitoRepository extends JpaRepository<NotaDebito, Long> {
    List<NotaDebito> findByFacturaId(Long facturaId);
    boolean existsByPrefijoAndNumero(String prefijo, Long numero);
}
