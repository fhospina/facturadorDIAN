package com.solintech.facturador.service.test;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.solintech.facturador.service.DianCudeService;
import com.solintech.facturador.service.DianHashService;

class DianCudeServiceTest {

    @Test
    void debeCoincidirConEjemploOficialDianAnexo19() {
        DianHashService hashService = new DianHashService();
        DianCudeService service = new DianCudeService(hashService);

        ReflectionTestUtils.setField(service, "softwarePin", "12301");
        ReflectionTestUtils.setField(service, "ambiente", "1");
        ReflectionTestUtils.setField(service, "nitEmisor", "900373076");

        String cude = service.calcularNotaCredito(
                "8110007871",
                "2019-01-12",
                "07:00:00-05:00",
                new BigDecimal("5000.00"),
                new BigDecimal("950.00"),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                new BigDecimal("5950.00"),
                "8355990");

        assertEquals(
                "907e4444decc9e59c160a2fb3b6659b33dc5b632a5008922b9a62f83f757b1c448e47f5867f2b50dbdb96f48c7681168",
                cude);
    }
}
