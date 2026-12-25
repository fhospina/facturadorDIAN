package com.solintech.facturador.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import com.solintech.facturador.entity.NotaCreditoDetalle;

public interface NotaCreditoDetalleRepository extends JpaRepository<NotaCreditoDetalle, Long> {
    List<NotaCreditoDetalle> findByNotaCreditoId(Long notaCreditoId);
}
