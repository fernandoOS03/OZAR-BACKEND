package com.zendov.modulos.fotochecks.services;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.fotochecks.dtos.*;
import com.zendov.modulos.grupos.repositories.GrupoRepository;
import com.zendov.modulos.hoteles.repositories.HotelRepository;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.modulos.usuarios.repositories.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class BadgeConfigService {

    private static final String TEMPLATE_UNIVERSE_CONFERENCE = "UNIVERSE_CONFERENCE";
    private static final Pattern HEX_COLOR = Pattern.compile("^#[0-9A-Fa-f]{6}$");

    private final EventoRepository eventoRepository;
    private final EventConfigurationRepository configurationRepository;
    private final FormularioCampoRepository formularioCampoRepository;
    private final GrupoRepository grupoRepository;
    private final HotelRepository hotelRepository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;
    private final SafeAssetUrlValidator safeAssetUrlValidator;

    @Transactional(readOnly = true)
    public BadgeConfigResponseDTO get(UUID eventId) {
        EventoEntity event = findEvent(eventId);
        EventConfiguration configuration = configurationRepository.findByEventoId(eventId)
                .orElseGet(event::getOrCreateConfiguration);
        BadgeConfigDTO config = readOrDefault(configuration.getFotocheckConfig());
        String accountLogo = resolveAccountLogo(event);
        return new BadgeConfigResponseDTO(eventId, configuration.isFotochecksActivo(), config, accountLogo);
    }

    @Transactional
    public BadgeConfigResponseDTO update(UUID eventId, BadgeConfigDTO request) {
        EventoEntity event = findEvent(eventId);
        validate(eventId, request);
        EventConfiguration configuration = configurationRepository.findByEventoId(eventId)
                .orElseGet(event::getOrCreateConfiguration);
        configuration.setFotocheckConfig(objectMapper.valueToTree(request));
        configurationRepository.save(configuration);
        String accountLogo = resolveAccountLogo(event);
        return new BadgeConfigResponseDTO(eventId, configuration.isFotochecksActivo(), request, accountLogo);
    }

    @Transactional(readOnly = true)
    public List<AvailableBadgeFieldDTO> availableFields(UUID eventId) {
        findEvent(eventId);
        List<String> groups = grupoRepository.findAll().stream()
                .map(group -> group.getNombre())
                .filter(name -> name != null && !name.isBlank())
                .distinct()
                .sorted()
                .toList();
        List<String> hotels = hotelRepository.findAll().stream()
                .map(hotel -> hotel.getNombre())
                .filter(name -> name != null && !name.isBlank())
                .distinct()
                .sorted()
                .toList();
        List<AvailableBadgeFieldDTO> fields = new ArrayList<>(List.of(
                new AvailableBadgeFieldDTO("qr", "Código QR", BadgeFieldSource.SYSTEM,
                        BadgeFieldValueType.QR, true, false, false, List.of()),
                new AvailableBadgeFieldDTO("fullName", "Nombre completo", BadgeFieldSource.SYSTEM,
                        BadgeFieldValueType.TEXT, true, true, false, List.of()),
                new AvailableBadgeFieldDTO("email", "Correo electrónico", BadgeFieldSource.SYSTEM,
                        BadgeFieldValueType.TEXT, false, true, false, List.of()),
                new AvailableBadgeFieldDTO("phone", "Teléfono", BadgeFieldSource.SYSTEM,
                        BadgeFieldValueType.TEXT, false, true, false, List.of()),
                new AvailableBadgeFieldDTO("documentNumber", "Documento", BadgeFieldSource.SYSTEM,
                        BadgeFieldValueType.TEXT, false, true, false, List.of()),
                new AvailableBadgeFieldDTO("management.groupName", "Grupo", BadgeFieldSource.MANAGEMENT,
                        BadgeFieldValueType.TEXT, false, true, true, groups),
                new AvailableBadgeFieldDTO("management.hotelName", "Hotel", BadgeFieldSource.MANAGEMENT,
                        BadgeFieldValueType.TEXT, false, true, true, hotels),
                new AvailableBadgeFieldDTO("management.roomNumber", "Habitación", BadgeFieldSource.MANAGEMENT,
                        BadgeFieldValueType.TEXT, false, true, false, List.of())
        ));
        formularioCampoRepository.findAllByOrderByOrdenAsc().stream()
                .map(field -> {
                    List<String> opciones = field.getOpcionesComoLista();
                    boolean colorable = isColorable(field.getTipo())
                            || !opciones.isEmpty()
                            || isCatalogField(field.getLlave(), field.getEtiqueta());
                    return new AvailableBadgeFieldDTO(
                            "form." + field.getLlave(),
                            field.getEtiqueta(),
                            BadgeFieldSource.FORM,
                            BadgeFieldValueType.TEXT,
                            Boolean.TRUE.equals(field.getRequerido()),
                            true,
                            colorable,
                            colorable ? opciones : List.of());
                })
                .forEach(fields::add);
        return fields;
    }

    public BadgeConfigDTO getValidated(UUID eventId) {
        BadgeConfigDTO config = get(eventId).config();
        validate(eventId, config);
        return config;
    }

    public String resolveEffectiveLogoUrl(UUID eventId, BadgeConfigDTO config) {
        if (config.header() != null && config.header().customLogoUrl() != null && !config.header().customLogoUrl().isBlank()) {
            return config.header().customLogoUrl();
        }
        if (config.header() == null || config.header().useAccountLogoFallback()) {
            EventoEntity event = findEvent(eventId);
            return resolveAccountLogo(event);
        }
        return null;
    }

    @Transactional(readOnly = true)
    public String resolveEventName(UUID eventId) {
        if (eventId == null || eventoRepository == null) {
            return "";
        }
        return eventoRepository.findById(eventId)
                .map(EventoEntity::getNombre)
                .filter(name -> name != null && !name.isBlank())
                .map(String::trim)
                .orElse("");
    }

    private String resolveAccountLogo(EventoEntity event) {
        if (event.getOrganizadorId() != null) {
            return userRepository.findById(event.getOrganizadorId())
                    .map(UsersEntity::getLogoUrl)
                    .filter(logo -> logo != null && !logo.isBlank())
                    .orElse(null);
        }
        return null;
    }

    private BadgeConfigDTO readOrDefault(JsonNode json) {
        if (json == null || json.isNull()) {
            return BadgeConfigDTO.defaultUniverseConference();
        }

        try {
            BadgeConfigDTO deserialized = objectMapper.treeToValue(json, BadgeConfigDTO.class);
            if (deserialized == null || deserialized.schemaVersion() == null || deserialized.schemaVersion() != 2) {
                return BadgeConfigDTO.defaultUniverseConference();
            }
            // Asegurar que header, fixedZones y baseStyle no sean nulos si faltan campos
            BadgeHeaderDTO header = deserialized.header() != null
                    ? deserialized.header()
                    : new BadgeHeaderDTO(null, true);
            BadgeFixedZonesDTO fixedZones = deserialized.fixedZones() != null
                    ? deserialized.fixedZones()
                    : BadgeFixedZonesDTO.defaultUniverseConference();
            BadgeBaseStyleDTO baseStyle = deserialized.baseStyle() != null
                    ? deserialized.baseStyle()
                    : BadgeBaseStyleDTO.defaultUniverseConference();
            List<BadgeFieldDTO> fields = deserialized.fields() != null
                    ? deserialized.fields()
                    : List.of();
            List<BadgeVariantDTO> variants = deserialized.variants() != null
                    ? deserialized.variants()
                    : List.of();

            return new BadgeConfigDTO(
                    deserialized.schemaVersion(),
                    deserialized.templateCode() != null ? deserialized.templateCode() : "UNIVERSE_CONFERENCE",
                    deserialized.badge() != null ? deserialized.badge() : BadgeConfigDTO.defaultUniverseConference().badge(),
                    header,
                    fixedZones,
                    fields,
                    baseStyle,
                    variants
            );
        } catch (Exception exception) {
            return BadgeConfigDTO.defaultUniverseConference();
        }
    }

    private boolean isColorable(com.zendov.modulos.formularios.enums.TipoCampoEnum type) {
        return type == com.zendov.modulos.formularios.enums.TipoCampoEnum.SELECT
                || type == com.zendov.modulos.formularios.enums.TipoCampoEnum.RADIO
                || type == com.zendov.modulos.formularios.enums.TipoCampoEnum.CHECKBOX;
    }

    private boolean isCatalogField(String llave, String etiqueta) {
        String key = llave != null ? llave.toLowerCase() : "";
        String label = etiqueta != null ? etiqueta.toLowerCase() : "";
        return key.contains("pais") || key.contains("country")
                || label.contains("país") || label.contains("pais")
                || key.contains("genero") || key.contains("sexo")
                || label.contains("género") || label.contains("genero") || label.contains("sexo");
    }

    private void validate(UUID eventId, BadgeConfigDTO config) {
        if (config.schemaVersion() == null || config.schemaVersion() != 2) {
            throw new BadRequestException("Versión de esquema no soportada. Se requiere schemaVersion: 2.");
        }

        if (!TEMPLATE_UNIVERSE_CONFERENCE.equalsIgnoreCase(config.templateCode())) {
            throw new BadRequestException("Plantilla no soportada: " + config.templateCode() + ". Solo UNIVERSE_CONFERENCE está permitida.");
        }

        BadgeSizeDTO badge = config.badge();
        if (badge == null) {
            throw new BadRequestException("Las medidas del badge son obligatorias.");
        }

        if (badge.widthCm() == null || badge.heightCm() == null) {
            throw new BadRequestException("widthCm y heightCm son obligatorios.");
        }

        if (badge.widthCm().compareTo(BigDecimal.ZERO) <= 0 || badge.heightCm().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("Las dimensiones deben ser positivas.");
        }

        // Validación crítica UNIVERSE_CONFERENCE: widthCm <= heightCm
        if (badge.widthCm().compareTo(badge.heightCm()) > 0) {
            throw new BadRequestException("Para esta plantilla estructural, el ancho no puede ser mayor que el alto (solo formato vertical).");
        }

        if (badge.preset() != null && badge.preset() != BadgePreset.CUSTOM) {
            if (badge.preset().widthCm() != null && badge.preset().heightCm() != null) {
                BigDecimal presetWidth = BigDecimal.valueOf(badge.preset().widthCm());
                BigDecimal presetHeight = BigDecimal.valueOf(badge.preset().heightCm());
                if (presetWidth.compareTo(badge.widthCm()) != 0 || presetHeight.compareTo(badge.heightCm()) != 0) {
                    throw new BadRequestException("Las dimensiones no coinciden con el preset seleccionado: " + badge.preset());
                }
            }
        }

        // Header logo validation
        if (config.header() != null && config.header().customLogoUrl() != null && !config.header().customLogoUrl().isBlank()) {
            String logoUrl = config.header().customLogoUrl();
            if (safeAssetUrlValidator != null && !safeAssetUrlValidator.isValid(logoUrl)) {
                throw new BadRequestException("La URL del logo personalizado no es segura o no pertenece al dominio permitido.");
            }
        }

        // Fixed zones validation
        BadgeFixedZonesDTO fixedZones = config.fixedZones();
        if (fixedZones == null) {
            throw new BadRequestException("fixedZones es obligatorio.");
        }

        // BaseStyle validation
        BadgeBaseStyleDTO baseStyle = config.baseStyle();
        if (baseStyle == null) {
            throw new BadRequestException("baseStyle es obligatorio.");
        }
        if (!HEX_COLOR.matcher(baseStyle.backgroundColor()).matches()) {
            throw new BadRequestException("backgroundColor debe ser un color hexadecimal válido de 6 dígitos.");
        }
        if (!HEX_COLOR.matcher(baseStyle.footerBandColor()).matches()) {
            throw new BadRequestException("footerBandColor debe ser un color hexadecimal válido de 6 dígitos.");
        }

        // Fields validation
        List<AvailableBadgeFieldDTO> available = availableFields(eventId);
        Set<String> availableKeys = new HashSet<>();
        for (AvailableBadgeFieldDTO f : available) {
            availableKeys.add(f.key());
            if (f.key().startsWith("form.")) {
                availableKeys.add(f.key().substring("form.".length()));
            }
        }
        availableKeys.add("pais");
        availableKeys.add("genero");

        Set<String> fieldKeys = new HashSet<>();
        Set<Integer> fieldOrders = new HashSet<>();

        if (config.fields() != null) {
            for (BadgeFieldDTO field : config.fields()) {
                if (!fieldKeys.add(field.key())) {
                    throw new BadRequestException("Clave de campo duplicada en fields: " + field.key());
                }
                if (!fieldOrders.add(field.order())) {
                    throw new BadRequestException("Orden duplicado en fields: " + field.order());
                }
                if (!availableKeys.contains(field.key())) {
                    throw new BadRequestException("Campo no disponible para el evento: " + field.key());
                }
                if (field.fallback() != null && field.fallback().mode() == FallbackMode.TEXT) {
                    if (field.fallback().text() == null || field.fallback().text().isBlank()) {
                        throw new BadRequestException("El fallback TEXT requiere texto no vacío.");
                    }
                }
            }
        }

        // Variants validation
        if (config.variants() != null) {
            Set<String> variantIds = new HashSet<>();
            Set<String> variantConditions = new HashSet<>();
            for (BadgeVariantDTO variant : config.variants()) {
                if (!variantIds.add(variant.id())) {
                    throw new BadRequestException("ID de variante duplicado: " + variant.id());
                }
                if (variant.condition() == null) {
                    throw new BadRequestException("Cada variante debe tener exactamente una condición.");
                }
                BadgeConditionDTO condition = variant.condition();
                if (condition.fieldKey() == null || condition.fieldKey().isBlank()) {
                    throw new BadRequestException("fieldKey de la condición no puede ser vacío.");
                }
                if (!availableKeys.contains(condition.fieldKey())) {
                    throw new BadRequestException("Campo de condición no disponible: " + condition.fieldKey());
                }
                if (condition.operator() == null) {
                    throw new BadRequestException("Operador de condición obligatorio.");
                }
                if (condition.value() == null || condition.value().trim().isBlank()) {
                    throw new BadRequestException("El valor de condición de la variante no puede estar vacío.");
                }
                String conditionValue = condition.value().trim().toLowerCase();
                String conditionSignature = condition.fieldKey().trim().toLowerCase() + ":::" + conditionValue;
                if (!variantConditions.add(conditionSignature)) {
                    throw new BadRequestException("No se permiten variantes duplicadas: ya existe una variante para el valor '" + (condition.value() != null ? condition.value().trim() : "") + "'");
                }
                if (!HEX_COLOR.matcher(variant.footerBandColor()).matches()) {
                    throw new BadRequestException("footerBandColor de la variante debe ser un color hexadecimal válido.");
                }
            }
        }
    }

    private EventoEntity findEvent(UUID eventId) {
        return eventoRepository.findById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado: " + eventId));
    }
}
