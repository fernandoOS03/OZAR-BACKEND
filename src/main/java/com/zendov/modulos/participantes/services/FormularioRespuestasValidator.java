package com.zendov.modulos.participantes.services;

import com.fasterxml.jackson.databind.JsonNode;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.formularios.services.FormularioCampoService;
import com.zendov.shared.services.CatalogoService;
import com.zendov.shared.utils.TimeBoundedCharSequence;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.net.URI;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Motor especializado en validación de respuestas dinámicas de formularios (M-24).
 * Aísla las validaciones de tipo, longitud, expresiones regulares, condiciones visibles
 * y catálogos de documentos/países fuera de ParticipantService.
 */
@Slf4j
@Component
public class FormularioRespuestasValidator {

    private static final int MAX_CAMPOS_RESPUESTA = 100;
    private static final int MAX_LONGITUD_STRING = 2000;
    private static final int MAX_PROFUNDIDAD = 2;
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private final FormularioCampoRepository formularioCampoRepository;
    private final FormularioCampoService formularioCampoService;
    private final CatalogoService catalogoService;
    private final String storagePublicUrl;

    @Autowired
    public FormularioRespuestasValidator(
            FormularioCampoRepository formularioCampoRepository,
            @Autowired(required = false) FormularioCampoService formularioCampoService,
            CatalogoService catalogoService,
            @Value("${cloudflare.r2.public-url:}") String storagePublicUrl) {
        this.formularioCampoRepository = formularioCampoRepository;
        this.formularioCampoService = formularioCampoService;
        this.catalogoService = catalogoService;
        this.storagePublicUrl = storagePublicUrl;
    }

    public void validarRespuestasDinamicas(Map<String, Object> respuestas) {
        if (respuestas == null) {
            return;
        }
        if (respuestas.size() > MAX_CAMPOS_RESPUESTA) {
            throw new BadRequestException("El número de respuestas dinámicas (" + respuestas.size()
                    + ") excede el límite permitido de " + MAX_CAMPOS_RESPUESTA + " campos.");
        }
        validarEstructuraYLongitud(respuestas, 0);

        List<FormularioCampoEntity> campos = (formularioCampoService != null)
                ? formularioCampoService.listarCamposEntidad()
                : (formularioCampoRepository != null ? formularioCampoRepository.findAllByOrderByOrdenAsc() : List.of());

        Map<String, FormularioCampoEntity> camposLookup = new HashMap<>();
        Set<String> llavesPermitidas = new HashSet<>();
        for (FormularioCampoEntity campo : campos) {
            if (campo.getLlave() != null) {
                llavesPermitidas.add(campo.getLlave());
                llavesPermitidas.add(campo.getLlave() + "_adicional");
                camposLookup.put(campo.getLlave().trim().toLowerCase(Locale.ROOT), campo);
            }
            if (campo.getId() != null) {
                camposLookup.put(campo.getId().toString().trim().toLowerCase(Locale.ROOT), campo);
            }
        }
        // Documento compuesto: estos valores se envían junto al campo DOCUMENTO.
        llavesPermitidas.add("tipoDocumento");
        llavesPermitidas.add("nroDocumento");
        for (String llave : respuestas.keySet()) {
            if (!llavesPermitidas.contains(llave)) {
                throw new BadRequestException("La respuesta contiene un campo desconocido: '" + llave + "'.");
            }
        }

        for (FormularioCampoEntity campo : campos) {
            String llave = campo.getLlave();

            // 1. Evaluar si el campo está activo/visible según sus reglas condicionales (O(1) por campo)
            if (!esCampoVisible(campo, respuestas, camposLookup)) {
                // Si no es visible, eliminamos cualquier dato residual y no validamos obligatoriedad
                try {
                    respuestas.remove(llave);
                    respuestas.remove(llave + "_adicional");
                } catch (UnsupportedOperationException ignored) {
                }
                continue;
            }

            TipoCampoEnum tipo = campo.getTipo();
            JsonNode reglas = campo.getReglasValidacion();

            boolean esCampoDocumento = tipo == TipoCampoEnum.DOCUMENTO
                    || (reglas != null && reglas.has("dataSource")
                            && ("DOCUMENTO".equalsIgnoreCase(reglas.get("dataSource").asText())
                                    || "TIPOS_DOCUMENTO".equalsIgnoreCase(reglas.get("dataSource").asText())
                                    || "DOCUMENTOS".equalsIgnoreCase(reglas.get("dataSource").asText())));
            if (esCampoDocumento) {
                validarDocumento(respuestas, campo.getEtiqueta());
                continue;
            }

            Object valor = respuestas.get(llave);
            if (valor != null && tipo == TipoCampoEnum.FILE) {
                validarUrlArchivo(valor, campo.getEtiqueta());
            }
            if (valor != null && tipo == TipoCampoEnum.NUMBER) {
                try {
                    if (!(valor instanceof Number) && !(valor instanceof String)) throw new NumberFormatException();
                    new BigDecimal(valor.toString().trim());
                } catch (NumberFormatException ex) {
                    throw new BadRequestException("El valor del campo '" + campo.getEtiqueta() + "' debe ser numérico.");
                }
            }

            if (tipo == TipoCampoEnum.DATE_RANGE) {
                validarRangoFecha(valor, campo);
                continue;
            }

            if (Boolean.TRUE.equals(campo.getRequerido())) {
                if (valor == null || valor.toString().trim().isEmpty()) {
                    throw new BadRequestException("El campo '" + campo.getEtiqueta() + "' es obligatorio.");
                }
            }

            if (valor != null && !valor.toString().trim().isEmpty()) {
                String valorStr = valor.toString();

                boolean esDataSourceCountries = reglas != null && reglas.has("dataSource")
                        && "COUNTRIES".equalsIgnoreCase(reglas.get("dataSource").asText());

                if (!esDataSourceCountries && (tipo == TipoCampoEnum.SELECT || tipo == TipoCampoEnum.RADIO)) {
                    List<String> opciones = extraerOpcionesValidas(campo.getOpciones());
                    if (!opciones.isEmpty()) {
                        String valorNorm = normalizarTexto(valorStr);
                        boolean opcionValida = opciones.stream().anyMatch(op -> normalizarTexto(op).equals(valorNorm));
                        if (!opcionValida) {
                            throw new BadRequestException("El valor '" + valorStr + "' no es una opción válida para '"
                                    + campo.getEtiqueta() + "'.");
                        }
                    }
                } else if (tipo == TipoCampoEnum.CHECKBOX) {
                    List<String> opciones = extraerOpcionesValidas(campo.getOpciones());
                    if (!opciones.isEmpty()) {
                        if (valor instanceof Collection<?> col) {
                            for (Object item : col) {
                                if (item != null) {
                                    String itemNorm = normalizarTexto(item.toString());
                                    if (opciones.stream().noneMatch(op -> normalizarTexto(op).equals(itemNorm))) {
                                        throw new BadRequestException("El valor '" + item
                                                + "' no es una opción válida para '" + campo.getEtiqueta() + "'.");
                                    }
                                }
                            }
                        } else {
                            String valorNorm = normalizarTexto(valorStr);
                            boolean opcionValida = opciones.stream()
                                    .anyMatch(op -> normalizarTexto(op).equals(valorNorm));
                            if (!opcionValida) {
                                throw new BadRequestException("El valor '" + valorStr
                                        + "' no es una opción válida para '" + campo.getEtiqueta() + "'.");
                            }
                        }
                    }
                }

                if (reglas != null && !reglas.isNull()) {
                    String errMsg = null;
                    if (reglas.hasNonNull("errorMessage")) {
                        errMsg = reglas.get("errorMessage").asText();
                    } else if (reglas.hasNonNull("mensajeError")) {
                        errMsg = reglas.get("mensajeError").asText();
                    }
                    if (errMsg == null || errMsg.trim().isEmpty()) {
                        errMsg = "El valor del campo '" + campo.getEtiqueta()
                                + "' no cumple con las reglas de validación.";
                    }

                    if (reglas.has("minLength")) {
                        int minLen = reglas.get("minLength").asInt();
                        if (valorStr.length() < minLen) {
                            throw new BadRequestException(errMsg);
                        }
                    }

                    if (reglas.has("maxLength")) {
                        int maxLen = reglas.get("maxLength").asInt();
                        if (valorStr.length() > maxLen) {
                            throw new BadRequestException(errMsg);
                        }
                    }

                    String patternStr = null;
                    if (reglas.hasNonNull("pattern")) {
                        patternStr = reglas.get("pattern").asText();
                    } else if (reglas.hasNonNull("regex")) {
                        patternStr = reglas.get("regex").asText();
                    }
                    if (patternStr != null && !patternStr.isBlank()) {
                        if (valorStr.length() > 500) {
                            throw new BadRequestException("La longitud del valor para el campo '" + campo.getEtiqueta()
                                    + "' excede el máximo permitido para validación regex (500 caracteres).");
                        }
                        try {
                            Pattern compiledPattern = Pattern.compile(patternStr);
                            Matcher matcher = compiledPattern.matcher(new TimeBoundedCharSequence(valorStr, 50));
                            if (!matcher.matches()) {
                                throw new BadRequestException(errMsg);
                            }
                        } catch (PatternSyntaxException e) {
                            throw new BadRequestException("Regla de validación regex inválida para el campo '"
                                    + campo.getEtiqueta() + "': " + e.getMessage());
                        } catch (TimeBoundedCharSequence.RegexTimeoutException e) {
                            throw new BadRequestException("Tiempo de evaluación regex excedido para el campo '"
                                    + campo.getEtiqueta() + "'.");
                        }
                    }

                    if (reglas.has("dataSource") && "COUNTRIES".equalsIgnoreCase(reglas.get("dataSource").asText())) {
                        if (catalogoService != null && !catalogoService.esPaisValido(valorStr)) {
                            throw new BadRequestException("El valor '" + valorStr + "' no es un país válido para '"
                                    + campo.getEtiqueta() + "'.");
                        }
                    }
                }

                if (tipo == TipoCampoEnum.EMAIL && !EMAIL_PATTERN.matcher(new TimeBoundedCharSequence(valorStr, 50)).matches()) {
                    throw new BadRequestException(
                            "El valor del campo '" + campo.getEtiqueta() + "' no es un correo electrónico válido.");
                }

                if (tipo == TipoCampoEnum.DATE) {
                    try {
                        String fechaStr = valorStr.contains("T") ? valorStr.split("T")[0] : valorStr;
                        LocalDate fecha = LocalDate.parse(fechaStr);
                        if ("fechaNacimiento".equals(llave) && fecha.isAfter(LocalDate.now())) {
                            throw new BadRequestException("La fecha de nacimiento no puede ser futura.");
                        }
                    } catch (DateTimeParseException e) {
                        throw new BadRequestException(
                                "El valor del campo '" + campo.getEtiqueta() + "' no es una fecha válida.");
                    }
                }

                if (tipo == TipoCampoEnum.DATETIME) {
                    try {
                        if (valorStr.contains("T")) {
                            LocalDateTime.parse(valorStr);
                        } else {
                            LocalDate.parse(valorStr);
                        }
                    } catch (DateTimeParseException e) {
                        throw new BadRequestException(
                                "El valor del campo '" + campo.getEtiqueta() + "' no es una fecha y hora válida.");
                    }
                }
            }

            if (reglas != null && reglas.has("configuracionCondicion")) {
                JsonNode cfg = reglas.get("configuracionCondicion");
                boolean condicionAplica = false;
                boolean subRequerido = false;

                if (valor != null && !valor.toString().trim().isEmpty()) {
                    String valorStr = valor.toString();

                    if (cfg.has("condicionesPorOpcion") && cfg.get("condicionesPorOpcion").isObject()) {
                        JsonNode porOpcion = cfg.get("condicionesPorOpcion");
                        for (var it = porOpcion.fieldNames(); it.hasNext(); ) {
                            String nombreOp = it.next();
                            if (normalizarTexto(nombreOp).equals(normalizarTexto(valorStr))) {
                                JsonNode reglaOp = porOpcion.get(nombreOp);
                                String tipoR = reglaOp.hasNonNull("tipoRespuesta") ? reglaOp.get("tipoRespuesta").asText() : "text";
                                if (!"none".equalsIgnoreCase(tipoR)) {
                                    condicionAplica = true;
                                    subRequerido = reglaOp.has("requerido") && reglaOp.get("requerido").asBoolean();
                                }
                                break;
                            }
                        }
                    } else if (cfg.has("valoresActivadores") && cfg.get("valoresActivadores").isArray()) {
                        String tipoR = cfg.hasNonNull("tipoRespuesta") ? cfg.get("tipoRespuesta").asText() : "text";
                        if (!"none".equalsIgnoreCase(tipoR)) {
                            for (JsonNode va : cfg.get("valoresActivadores")) {
                                if (normalizarTexto(va.asText()).equals(normalizarTexto(valorStr))) {
                                    condicionAplica = true;
                                    break;
                                }
                            }
                        }
                    }
                }

                String llaveAdicional = llave + "_adicional";
                if (!condicionAplica) {
                    try {
                        respuestas.remove(llaveAdicional);
                    } catch (UnsupportedOperationException ignored) {
                    }
                } else if (subRequerido) {
                    Object valAdicional = respuestas.get(llaveAdicional);
                    if (valAdicional == null || valAdicional.toString().trim().isEmpty()) {
                        throw new BadRequestException("La respuesta adicional para '" + campo.getEtiqueta() + "' es obligatoria.");
                    }
                }
            }
        }
    }

    public void validarEstructuraYLongitud(Object obj, int profundidadActual) {
        if (profundidadActual > MAX_PROFUNDIDAD) {
            throw new BadRequestException("La profundidad del payload de respuestas excede el límite permitido de "
                    + MAX_PROFUNDIDAD + " niveles.");
        }
        if (obj instanceof String s) {
            if (s.length() > MAX_LONGITUD_STRING) {
                throw new BadRequestException("El valor de un campo excede la longitud máxima de "
                        + MAX_LONGITUD_STRING + " caracteres.");
            }
        } else if (obj instanceof Map<?, ?> map) {
            if (map.size() > MAX_CAMPOS_RESPUESTA) {
                throw new BadRequestException("Un objeto anidado excede el límite de "
                        + MAX_CAMPOS_RESPUESTA + " elementos.");
            }
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getKey() instanceof String k && k.length() > 200) {
                    throw new BadRequestException("La clave del campo excede el límite de 200 caracteres.");
                }
                validarEstructuraYLongitud(entry.getValue(), profundidadActual + 1);
            }
        } else if (obj instanceof Collection<?> col) {
            if (col.size() > MAX_CAMPOS_RESPUESTA) {
                throw new BadRequestException("Una colección excede el límite de "
                        + MAX_CAMPOS_RESPUESTA + " elementos.");
            }
            for (Object item : col) {
                validarEstructuraYLongitud(item, profundidadActual + 1);
            }
        }
    }

    public void validarRangoFecha(Object valor, FormularioCampoEntity campo) {
        if (Boolean.TRUE.equals(campo.getRequerido()) && valor == null) {
            throw new BadRequestException("El campo '" + campo.getEtiqueta() + "' es obligatorio.");
        }
        if (valor == null) {
            return;
        }
        if (!(valor instanceof Map<?, ?> mapa)) {
            throw new BadRequestException("El valor del campo '" + campo.getEtiqueta() + "' debe ser un rango de fechas válido.");
        }
        Object inicioObj = mapa.get("inicio");
        Object finObj = mapa.get("fin");
        String inicioStr = inicioObj != null ? inicioObj.toString().trim() : "";
        String finStr = finObj != null ? finObj.toString().trim() : "";

        if (Boolean.TRUE.equals(campo.getRequerido()) && (inicioStr.isEmpty() || finStr.isEmpty())) {
            throw new BadRequestException("El campo '" + campo.getEtiqueta() + "' es obligatorio.");
        }
        if (inicioStr.isEmpty() && finStr.isEmpty()) {
            return;
        }
        if (inicioStr.isEmpty() || finStr.isEmpty()) {
            throw new BadRequestException("Debe ingresar tanto la fecha de inicio como la fecha de fin para '" + campo.getEtiqueta() + "'.");
        }

        try {
            if (inicioStr.contains("T") || finStr.contains("T")) {
                LocalDateTime inicio = LocalDateTime.parse(inicioStr);
                LocalDateTime fin = LocalDateTime.parse(finStr);
                if (inicio.isAfter(fin)) {
                    throw new BadRequestException("La fecha de fin no puede ser anterior a la de inicio para '" + campo.getEtiqueta() + "'.");
                }
            } else {
                LocalDate inicio = LocalDate.parse(inicioStr);
                LocalDate fin = LocalDate.parse(finStr);
                if (inicio.isAfter(fin)) {
                    throw new BadRequestException("La fecha de fin no puede ser anterior a la de inicio para '" + campo.getEtiqueta() + "'.");
                }
            }
        } catch (DateTimeParseException e) {
            throw new BadRequestException("El valor del campo '" + campo.getEtiqueta() + "' contiene una fecha no válida.");
        }
    }

    public void validarUrlArchivo(Object valor, String etiqueta) {
        if (!(valor instanceof String url)) {
            throw new BadRequestException("El archivo del campo '" + etiqueta + "' no es válido.");
        }
        try {
            URI uri = URI.create(url.trim());
            String host = uri.getHost();
            String hostR2 = storagePublicUrl == null || storagePublicUrl.isBlank()
                    ? null : URI.create(storagePublicUrl).getHost();
            boolean proveedorPermitido = "res.cloudinary.com".equalsIgnoreCase(host)
                    || (hostR2 != null && hostR2.equalsIgnoreCase(host));
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null || !proveedorPermitido) {
                throw new BadRequestException("El archivo del campo '" + etiqueta + "' debe tener una URL segura.");
            }
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("El archivo del campo '" + etiqueta + "' debe tener una URL válida.");
        }
    }

    public List<String> extraerOpcionesValidas(JsonNode opcionesNode) {
        if (opcionesNode == null || opcionesNode.isNull() || opcionesNode.isEmpty()) {
            return List.of();
        }
        List<String> lista = new ArrayList<>();
        if (opcionesNode.isArray()) {
            for (JsonNode item : opcionesNode) {
                if (item.isTextual()) {
                    lista.add(item.asText());
                } else if (item.isObject()) {
                    if (item.hasNonNull("value")) {
                        lista.add(item.get("value").asText());
                    }
                    if (item.hasNonNull("label")) {
                        lista.add(item.get("label").asText());
                    }
                }
            }
        } else if (opcionesNode.isObject()) {
            if (opcionesNode.has("columnas") && opcionesNode.get("columnas").isArray()) {
                for (JsonNode col : opcionesNode.get("columnas")) {
                    if (col.isTextual())
                        lista.add(col.asText());
                    else if (col.hasNonNull("value"))
                        lista.add(col.get("value").asText());
                }
            }
            if (opcionesNode.has("columns") && opcionesNode.get("columns").isArray()) {
                for (JsonNode col : opcionesNode.get("columns")) {
                    if (col.isTextual())
                        lista.add(col.asText());
                    else if (col.hasNonNull("value"))
                        lista.add(col.get("value").asText());
                }
            }
        }
        return lista;
    }

    public void validarDocumento(Map<String, Object> respuestas, String etiqueta) {
        Object tipoDocRaw = respuestas.get("tipoDocumento");
        if (tipoDocRaw == null) {
            throw new BadRequestException("Debe seleccionar un tipo de documento.");
        }
        if (!(tipoDocRaw instanceof String tipoDocStr)) {
            throw new BadRequestException("tipoDocumento debe ser texto");
        }
        if (tipoDocStr.trim().isEmpty()) {
            throw new BadRequestException("Debe seleccionar un tipo de documento.");
        }
        if (catalogoService == null) {
            return;
        }
        Optional<CatalogoService.TipoDocumento> reglaOpt = catalogoService
                .tipoDocumentoPorCodigo(tipoDocStr);
        if (reglaOpt.isEmpty()) {
            throw new BadRequestException("El tipo de documento seleccionado no es válido.");
        }
        Object nroRaw = respuestas.get("nroDocumento");
        if (nroRaw == null) {
            throw new BadRequestException("El número de documento es obligatorio.");
        }
        if (!(nroRaw instanceof String nroDocStr)) {
            throw new BadRequestException("nroDocumento debe ser texto");
        }
        if (nroDocStr.trim().isEmpty()) {
            throw new BadRequestException("El número de documento es obligatorio.");
        }
        CatalogoService.TipoDocumento cfg = reglaOpt.get();
        String nro = nroDocStr.trim();
        if (cfg.patron() != null) {
            try {
                Pattern pattern = Pattern.compile(cfg.patron());
                Matcher matcher = pattern.matcher(new TimeBoundedCharSequence(nro, 50));
                if (!matcher.matches()) {
                    throw new BadRequestException(
                            cfg.mensajeError() != null ? cfg.mensajeError() : "El número de documento no es válido.");
                }
            } catch (TimeBoundedCharSequence.RegexTimeoutException e) {
                throw new BadRequestException("El número de documento no es válido.");
            }
        }
    }

    public boolean esCampoVisible(FormularioCampoEntity campo, Map<String, Object> respuestas) {
        return esCampoVisible(campo, respuestas, (Map<String, FormularioCampoEntity>) null);
    }

    public boolean esCampoVisible(FormularioCampoEntity campo, Map<String, Object> respuestas,
            Map<String, FormularioCampoEntity> camposLookup) {
        JsonNode reglas = campo.getReglasValidacion();
        if (reglas == null || reglas.isNull()) {
            return true;
        }

        JsonNode condicion = reglas.get("condicion");
        if (condicion == null || condicion.isNull()) {
            condicion = reglas.get("condition");
        }

        String campoPadre = null;
        String operador = "EQUALS";
        String valorEsperado = "";

        if (condicion != null && !condicion.isNull()) {
            if (condicion.hasNonNull("campoPadreLlave")) {
                campoPadre = condicion.get("campoPadreLlave").asText();
            } else if (condicion.hasNonNull("parentFieldKey")) {
                campoPadre = condicion.get("parentFieldKey").asText();
            }

            if (condicion.hasNonNull("operador")) {
                operador = condicion.get("operador").asText();
            } else if (condicion.hasNonNull("operator")) {
                operador = condicion.get("operator").asText();
            }

            if (condicion.hasNonNull("valorEsperado")) {
                valorEsperado = condicion.get("valorEsperado").asText();
            } else if (condicion.hasNonNull("expectedValue")) {
                valorEsperado = condicion.get("expectedValue").asText();
            }
        } else if (reglas.hasNonNull("dependsOn")) {
            campoPadre = reglas.get("dependsOn").asText();
            if (reglas.hasNonNull("triggerValue")) {
                valorEsperado = reglas.get("triggerValue").asText();
            }
        }

        if (campoPadre == null || campoPadre.isBlank()) {
            return true;
        }

        Object valorPadre = respuestas.get(campoPadre);
        if (valorPadre == null && camposLookup != null) {
            FormularioCampoEntity c = camposLookup.get(campoPadre.trim().toLowerCase(Locale.ROOT));
            if (c != null && c.getLlave() != null) {
                valorPadre = respuestas.get(c.getLlave());
            }
        }

        if (valorPadre == null || valorPadre.toString().trim().isEmpty()) {
            return false;
        }

        return evaluarCondicion(operador, valorPadre, valorEsperado, condicion);
    }

    public boolean esCampoVisible(FormularioCampoEntity campo, Map<String, Object> respuestas,
            List<FormularioCampoEntity> campos) {
        if (campos == null) {
            return esCampoVisible(campo, respuestas, (Map<String, FormularioCampoEntity>) null);
        }
        Map<String, FormularioCampoEntity> lookup = new HashMap<>();
        for (FormularioCampoEntity c : campos) {
            if (c.getLlave() != null) {
                lookup.put(c.getLlave().trim().toLowerCase(Locale.ROOT), c);
            }
            if (c.getId() != null) {
                lookup.put(c.getId().toString().trim().toLowerCase(Locale.ROOT), c);
            }
        }
        return esCampoVisible(campo, respuestas, lookup);
    }

    private boolean evaluarCondicion(String operador, Object valorPadre, String valorEsperado, JsonNode condicion) {
        String op = operador != null ? operador.trim().toUpperCase() : "EQUALS";
        String esperadoNorm = normalizarTexto(valorEsperado);

        switch (op) {
            case "EQUALS":
            case "EQUAL":
            case "EQ":
                return matchEquals(valorPadre, esperadoNorm);

            case "NOT_EQUALS":
            case "NOT_EQUAL":
            case "NEQ":
                return !matchEquals(valorPadre, esperadoNorm);

            case "CONTAINS":
                return matchContains(valorPadre, esperadoNorm);

            case "NOT_CONTAINS":
                return !matchContains(valorPadre, esperadoNorm);

            case "IN":
                return matchIn(valorPadre, esperadoNorm, condicion);

            case "NOT_IN":
                return !matchIn(valorPadre, esperadoNorm, condicion);

            default:
                return matchEquals(valorPadre, esperadoNorm);
        }
    }

    private boolean matchEquals(Object valorPadre, String esperadoNorm) {
        if (valorPadre == null)
            return false;
        if (valorPadre instanceof Collection<?> col) {
            return col.stream().anyMatch(item -> item != null && normalizarTexto(item.toString()).equals(esperadoNorm));
        }
        String padreNorm = normalizarTexto(valorPadre.toString());
        return padreNorm.equals(esperadoNorm);
    }

    private boolean matchContains(Object valorPadre, String esperadoNorm) {
        if (valorPadre == null)
            return false;
        if (valorPadre instanceof Collection<?> col) {
            return col.stream()
                    .anyMatch(item -> item != null && normalizarTexto(item.toString()).contains(esperadoNorm));
        }
        return normalizarTexto(valorPadre.toString()).contains(esperadoNorm);
    }

    private boolean matchIn(Object valorPadre, String esperadoNorm, JsonNode condicion) {
        if (valorPadre == null)
            return false;
        String padreNorm = normalizarTexto(valorPadre.toString());

        if (condicion != null) {
            JsonNode valoresArray = condicion.get("valoresEsperados");
            if (valoresArray == null || !valoresArray.isArray()) {
                valoresArray = condicion.get("expectedValues");
            }
            if (valoresArray != null && valoresArray.isArray()) {
                for (JsonNode item : valoresArray) {
                    if (item != null && normalizarTexto(item.asText()).equals(padreNorm)) {
                        return true;
                    }
                }
                return false;
            }
        }

        if (!esperadoNorm.isEmpty()) {
            String[] split = esperadoNorm.split(",");
            for (String part : split) {
                if (normalizarTexto(part).equals(padreNorm)) {
                    return true;
                }
            }
        }
        return false;
    }

    public String normalizarTexto(String str) {
        if (str == null)
            return "";
        return Normalizer.normalize(str.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase();
    }
}
