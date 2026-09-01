package com.goodNews.genesis.shared.services;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;

/**
 * Catálogos maestros del sistema (paises, tipos de documento).
 * Se cargan desde recursos classpath y se sirven vía API para que
 * el frontend no duplique reglas ni listados.
 */
@Slf4j
@Service
public class CatalogoService {

    public record Pais(@JsonProperty("codigo") String codigo,
                       @JsonProperty("nombre_es") String nombreEs) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TipoDocumento(@JsonProperty("codigo") String codigo,
                                @JsonProperty("etiqueta") String etiqueta,
                                @JsonProperty("patron") String patron,
                                @JsonProperty("minLongitud") Integer minLongitud,
                                @JsonProperty("maxLongitud") Integer maxLongitud,
                                @JsonProperty("mensajeError") String mensajeError) {
    }

    private static final String PAISES_RESOURCE = "/catalogos/paises.json";
    private static final String TIPOS_DOCUMENTO_RESOURCE = "/catalogos/tipos-documento.json";

    private final ObjectMapper objectMapper = new ObjectMapper();

    private List<Pais> paises = List.of();
    private List<TipoDocumento> tiposDocumento = List.of();

    @PostConstruct
    void cargarCatalogos() {
        paises = cargar(PAISES_RESOURCE, new TypeReference<List<Pais>>() {});
        tiposDocumento = cargar(TIPOS_DOCUMENTO_RESOURCE, new TypeReference<List<TipoDocumento>>() {});
        log.info("Catálogos cargados: {} países, {} tipos de documento", paises.size(), tiposDocumento.size());
    }

    private <T> List<T> cargar(String resource, TypeReference<List<T>> typeRef) {
        try (InputStream is = getClass().getResourceAsStream(resource)) {
            if (is == null) {
                log.error("Recurso de catálogo no encontrado: {}", resource);
                return List.of();
            }
            return objectMapper.readValue(is, typeRef);
        } catch (IOException e) {
            log.error("Error al cargar catálogo {}: {}", resource, e.getMessage());
            return List.of();
        }
    }

    public List<Pais> obtenerPaises() {
        return paises;
    }

    public List<TipoDocumento> obtenerTiposDocumento() {
        return tiposDocumento;
    }

    public Set<String> obtenerCodigosPaises() {
        return paises.stream().map(Pais::codigo).collect(Collectors.toSet());
    }

    public boolean esPaisValido(String codigoIso) {
        if (codigoIso == null || codigoIso.length() != 2) {
            return false;
        }
        return obtenerCodigosPaises().contains(codigoIso.toUpperCase());
    }

    public Optional<TipoDocumento> tipoDocumentoPorCodigo(String codigo) {
        if (codigo == null) {
            return Optional.empty();
        }
        String codigoNormalizado = codigo.toUpperCase();
        return tiposDocumento.stream()
                .filter(t -> t.codigo().equalsIgnoreCase(codigoNormalizado))
                .findFirst();
    }
}
