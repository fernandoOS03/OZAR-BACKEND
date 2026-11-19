package com.zendov.modulos.eventos.dtos;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.validation.constraints.Size;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * DTO tipado para actualizar o publicar la configuración visual del formulario de un evento.
 * Soporta tanto la envolvente {@code { "config": { ... } }} como propiedades visuales directas.
 */
public class EventoFormConfigRequestDTO {

    private static final ObjectMapper SHARED_MAPPER = new ObjectMapper();

    private Map<String, Object> config;

    @Size(max = 500, message = "La URL del logo no puede exceder los 500 caracteres")
    private String logoUrl;

    @Size(max = 500, message = "La URL del fondo no puede exceder los 500 caracteres")
    private String fondoUrl;

    private final Map<String, Object> properties = new LinkedHashMap<>();

    public Map<String, Object> getConfig() {
        return config;
    }

    public void setConfig(Map<String, Object> config) {
        this.config = config;
    }

    public String getLogoUrl() {
        return logoUrl;
    }

    public void setLogoUrl(String logoUrl) {
        this.logoUrl = logoUrl;
    }

    public String getFondoUrl() {
        return fondoUrl;
    }

    public void setFondoUrl(String fondoUrl) {
        this.fondoUrl = fondoUrl;
    }

    @JsonAnySetter
    public void addProperty(String key, Object value) {
        if (key != null && !key.isBlank()) {
            properties.put(key, value);
        }
    }

    @JsonAnyGetter
    public Map<String, Object> getProperties() {
        return properties;
    }

    @JsonIgnore
    public boolean isEmptyPayload() {
        return (config == null || config.isEmpty())
                && logoUrl == null
                && fondoUrl == null
                && properties.isEmpty();
    }

    public JsonNode toJsonNode() {
        ObjectNode root = SHARED_MAPPER.createObjectNode();
        if (config != null) {
            root.set("config", SHARED_MAPPER.valueToTree(config));
        }
        if (logoUrl != null) {
            root.put("logoUrl", logoUrl);
        }
        if (fondoUrl != null) {
            root.put("fondoUrl", fondoUrl);
        }
        properties.forEach((k, v) -> root.set(k, SHARED_MAPPER.valueToTree(v)));
        return root;
    }
}
