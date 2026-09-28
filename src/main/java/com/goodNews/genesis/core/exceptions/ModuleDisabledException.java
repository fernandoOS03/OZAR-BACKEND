package com.goodNews.genesis.core.exceptions;

import com.goodNews.genesis.shared.enums.ModuloEnum;
import lombok.Getter;

@Getter
public class ModuleDisabledException extends RuntimeException {

    private final ModuloEnum modulo;

    public ModuleDisabledException(ModuloEnum modulo) {
        super("El módulo '" + modulo + "' se encuentra deshabilitado para este evento.");
        this.modulo = modulo;
    }

    public ModuleDisabledException(String message) {
        super(message);
        this.modulo = null;
    }
}
