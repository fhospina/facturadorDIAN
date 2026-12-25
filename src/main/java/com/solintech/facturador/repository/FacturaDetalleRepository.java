package com.solintech.facturador.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.solintech.facturador.entity.FacturaDetalle;

public interface FacturaDetalleRepository
        extends JpaRepository<FacturaDetalle, Long> {

    List<FacturaDetalle> findByFacturaId(Long facturaId);
}