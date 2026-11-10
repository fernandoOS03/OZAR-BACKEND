package com.zendov.shared.services;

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

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EntidadesFinancieras(
            @JsonProperty("billeteras") List<String> billeteras,
            @JsonProperty("bancos") List<String> bancos,
            @JsonProperty("cajas") List<String> cajas) {
    }

    private static final String PAISES_RESOURCE = "/catalogos/paises.json";
    private static final String TIPOS_DOCUMENTO_RESOURCE = "/catalogos/tipos-documento.json";
    private static final String ENTIDADES_FINANCIERAS_RESOURCE = "/catalogos/entidades-financieras.json";

    private final ObjectMapper objectMapper = new ObjectMapper();

    private List<Pais> paises = List.of();
    private List<TipoDocumento> tiposDocumento = List.of();
    private EntidadesFinancieras entidadesFinancieras = new EntidadesFinancieras(List.of(), List.of(), List.of());

    @PostConstruct
    void cargarCatalogos() {
        paises = cargar(PAISES_RESOURCE, new TypeReference<List<Pais>>() {
        });
        tiposDocumento = cargar(TIPOS_DOCUMENTO_RESOURCE, new TypeReference<List<TipoDocumento>>() {
        });
        EntidadesFinancieras ef = cargarObjeto(ENTIDADES_FINANCIERAS_RESOURCE, new TypeReference<EntidadesFinancieras>() {
        });
        if (ef != null) {
            entidadesFinancieras = ef;
        }
        log.info("Catálogos cargados: {} países, {} tipos de documento, {} billeteras, {} bancos, {} cajas",
                paises.size(), tiposDocumento.size(),
                entidadesFinancieras.billeteras().size(),
                entidadesFinancieras.bancos().size(),
                entidadesFinancieras.cajas().size());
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

    private <T> T cargarObjeto(String resource, TypeReference<T> typeRef) {
        try (InputStream is = getClass().getResourceAsStream(resource)) {
            if (is == null) {
                log.error("Recurso de catálogo no encontrado: {}", resource);
                return null;
            }
            return objectMapper.readValue(is, typeRef);
        } catch (IOException e) {
            log.error("Error al cargar catálogo {}: {}", resource, e.getMessage());
            return null;
        }
    }

    public List<Pais> obtenerPaises() {
        return paises;
    }

    public List<TipoDocumento> obtenerTiposDocumento() {
        return tiposDocumento;
    }

    public EntidadesFinancieras obtenerEntidadesFinancieras() {
        return entidadesFinancieras;
    }

    public Set<String> obtenerCodigosPaises() {
        return paises.stream().map(Pais::codigo).collect(Collectors.toSet());
    }

    public boolean esPaisValido(String valor) {
        if (valor == null || valor.trim().isEmpty()) {
            return false;
        }
        String v = valor.trim();
        return paises.stream().anyMatch(p -> p.codigo().equalsIgnoreCase(v) || p.nombreEs().equalsIgnoreCase(v));
    }

    public Optional<Pais> buscarPais(String codigoONombre) {
        if (codigoONombre == null || codigoONombre.isBlank()) {
            return Optional.empty();
        }
        String busqueda = codigoONombre.trim().toLowerCase();
        return paises.stream()
                .filter(p -> p.codigo().equalsIgnoreCase(busqueda) || p.nombreEs().equalsIgnoreCase(busqueda))
                .findFirst();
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
