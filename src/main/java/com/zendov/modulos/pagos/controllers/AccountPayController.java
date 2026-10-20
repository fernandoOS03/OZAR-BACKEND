package com.zendov.modulos.pagos.controllers;

import com.zendov.core.config.ApiRoutes;
import com.zendov.modulos.pagos.dtos.AbonoRequestDTO;
import com.zendov.modulos.pagos.dtos.AbonoResponseDTO;
import com.zendov.modulos.pagos.services.PayService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.zendov.core.security.annotations.RequiresModule;
import com.zendov.shared.enums.ModuloEnum;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/pagos")
@RequiredArgsConstructor
@RequiresModule(ModuloEnum.PAGOS)
public class AccountPayController {

    private final PayService payService;

    @PostMapping
    public ResponseEntity<AbonoResponseDTO> agregarAbono(@RequestBody @Valid AbonoRequestDTO dto) {
        AbonoResponseDTO abono = payService.registrarNuevoAbono(dto);
        return ResponseEntity.status(HttpStatus.OK).body(abono);
    }
}
