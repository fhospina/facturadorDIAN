package com.solintech.facturador.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import com.solintech.facturador.entity.NotaDebitoDetalle;

public interface NotaDebitoDetalleRepository extends JpaRepository<NotaDebitoDetalle, Long> {
    List<NotaDebitoDetalle> findByNotaDebitoId(Long notaDebitoId);
}
