package com.zendov.shared.enums;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class ModuloEstadoRegistry {

    private static final Map<ModuloEnum, List<String>> MODULOS = new LinkedHashMap<>();

    static {
        MODULOS.put(ModuloEnum.PAGOS, List.of("PENDIENTE", "PARCIAL", "COMPLETADO"));
        MODULOS.put(ModuloEnum.GRUPOS, List.of("PENDIENTE", "ASIGNADO"));
        MODULOS.put(ModuloEnum.HOSPEDAJE, List.of("PENDIENTE", "ASIGNADO"));
        MODULOS.put(ModuloEnum.VIAJES, List.of("PENDIENTE", "COMPLETADO"));
        MODULOS.put(ModuloEnum.BOLETOS, List.of("PENDIENTE", "EMITIDO"));
        MODULOS.put(ModuloEnum.CORREOS, List.of("ACTIVO"));
        MODULOS.put(ModuloEnum.NOTIFICACIONES, List.of("ACTIVO"));
        MODULOS.put(ModuloEnum.FOTOCHECKS, List.of("ACTIVO"));
    }

    private static final Map<String, ModuloEnum> CLAVE_A_MODULO = Map.of(
            "pagos", ModuloEnum.PAGOS,
            "grupos", ModuloEnum.GRUPOS,
            "hospedaje", ModuloEnum.HOSPEDAJE,
            "viajes", ModuloEnum.VIAJES,
            "boletos", ModuloEnum.BOLETOS,
            "correos", ModuloEnum.CORREOS,
            "notificaciones", ModuloEnum.NOTIFICACIONES,
            "fotochecks", ModuloEnum.FOTOCHECKS,
            "fotocheck", ModuloEnum.FOTOCHECKS);

    public static List<String> estadosDe(ModuloEnum modulo) {
        return MODULOS.getOrDefault(modulo, List.of());
    }

    public static List<String> estadosDe(String claveModulo) {
        ModuloEnum modulo = CLAVE_A_MODULO.get(claveModulo);
        return modulo != null ? MODULOS.get(modulo) : List.of();
    }
}
