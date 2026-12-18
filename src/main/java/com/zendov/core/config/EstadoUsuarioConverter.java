package com.zendov.core.config;

import com.zendov.modulos.usuarios.enums.EstadoUsuario;
import org.springframework.core.convert.converter.Converter;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class EstadoUsuarioConverter implements Converter<String, EstadoUsuario> {

    @Override
    public EstadoUsuario convert(@NonNull String source) {
        String trimmed = source.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("El estado del usuario no puede estar vacío");
        }
        try {
            int codigo = Integer.parseInt(trimmed);
            return EstadoUsuario.fromCodigo(codigo);
        } catch (NumberFormatException ignored) {
            return EstadoUsuario.valueOf(trimmed.toUpperCase(Locale.ROOT));
        }
    }
}
