package com.zendov.modulos.scanner.dtos;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class StaffLoginRequestDTOValidationTest {

    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @Test
    @DisplayName("M-10: PIN válido de 8 dígitos numéricos pasa validación")
    void pinValidoDeOchoDigitos() {
        StaffLoginRequestDTO dto = new StaffLoginRequestDTO("72819201", "12345678");
        Set<ConstraintViolation<StaffLoginRequestDTO>> violations = validator.validate(dto);
        assertTrue(violations.isEmpty(), "No debe haber violaciones para un PIN numérico de 8 dígitos");
    }

    @Test
    @DisplayName("M-10: PIN de 6 dígitos debe ser rechazado por @Pattern")
    void pinDeSeisDigitosRechazado() {
        StaffLoginRequestDTO dto = new StaffLoginRequestDTO("72819201", "123456");
        Set<ConstraintViolation<StaffLoginRequestDTO>> violations = validator.validate(dto);
        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("pinAcceso")));
    }

    @Test
    @DisplayName("M-10: PIN con caracteres no numéricos debe ser rechazado")
    void pinConLetrasRechazado() {
        StaffLoginRequestDTO dto = new StaffLoginRequestDTO("72819201", "1234ABCD");
        Set<ConstraintViolation<StaffLoginRequestDTO>> violations = validator.validate(dto);
        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("pinAcceso")));
    }

    @Test
    @DisplayName("M-10: Documento en blanco debe ser rechazado")
    void documentoEnBlancoRechazado() {
        StaffLoginRequestDTO dto = new StaffLoginRequestDTO("  ", "12345678");
        Set<ConstraintViolation<StaffLoginRequestDTO>> violations = validator.validate(dto);
        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("documentoIdentidad")));
    }
}