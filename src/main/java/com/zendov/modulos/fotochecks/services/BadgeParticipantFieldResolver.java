package com.zendov.modulos.fotochecks.services;

import com.fasterxml.jackson.databind.JsonNode;
import com.zendov.modulos.fotochecks.dtos.BadgeConditionDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeVariantDTO;
import com.zendov.modulos.fotochecks.dtos.ColorRuleOperator;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolutor unificado de campos, alias e identidad para fotochecks en el backend.
 * Garantiza paridad con badgeParticipantResolver.ts en Frontend (incluyendo
 * normalización bidireccional ISO/nombre de país y alias en español para email/teléfono).
 */
@Component
public class BadgeParticipantFieldResolver {

    private static final Pattern COUNTRY_SUFFIX_PATTERN = Pattern.compile("\\s*\\(([A-Za-z]{2})\\)\\s*$");
    private static final Pattern HOTEL_ROOM_SEPARATOR = Pattern.compile("\\s+-\\s+Hab[.: ]+", Pattern.CASE_INSENSITIVE);
    private static final Map<String, String> ISO_TO_SPANISH_NAME = new HashMap<>();
    private static final Map<String, String> NORMALIZED_NAME_TO_ISO = new HashMap<>();

    static {
        Locale spanish = Locale.forLanguageTag("es");
        for (String iso : Locale.getISOCountries()) {
            String upperIso = iso.toUpperCase(Locale.ROOT);
            String esName = new Locale("", upperIso).getDisplayCountry(spanish);
            if (esName != null && !esName.isBlank()) {
                ISO_TO_SPANISH_NAME.put(upperIso, esName);
                NORMALIZED_NAME_TO_ISO.put(normalizeText(esName), upperIso);
            }
            String enName = new Locale("", upperIso).getDisplayCountry(Locale.ENGLISH);
            if (enName != null && !enName.isBlank()) {
                NORMALIZED_NAME_TO_ISO.put(normalizeText(enName), upperIso);
            }
        }

        // Nombres canónicos usados en CountriesDirectory (Frontend)
        Map<String, String> canonicalFrontendCountries = Map.ofEntries(
                Map.entry("PE", "Perú"),
                Map.entry("CO", "Colombia"),
                Map.entry("CL", "Chile"),
                Map.entry("AR", "Argentina"),
                Map.entry("BR", "Brasil"),
                Map.entry("EC", "Ecuador"),
                Map.entry("BO", "Bolivia"),
                Map.entry("PY", "Paraguay"),
                Map.entry("UY", "Uruguay"),
                Map.entry("VE", "Venezuela"),
                Map.entry("MX", "México"),
                Map.entry("US", "Estados Unidos"),
                Map.entry("CA", "Canadá"),
                Map.entry("GT", "Guatemala"),
                Map.entry("CR", "Costa Rica"),
                Map.entry("PA", "Panamá"),
                Map.entry("SV", "El Salvador"),
                Map.entry("HN", "Honduras"),
                Map.entry("NI", "Nicaragua"),
                Map.entry("DO", "República Dominicana"),
                Map.entry("PR", "Puerto Rico"),
                Map.entry("CU", "Cuba"),
                Map.entry("ES", "España"),
                Map.entry("PT", "Portugal"),
                Map.entry("IT", "Italia"),
                Map.entry("FR", "Francia"),
                Map.entry("DE", "Alemania"),
                Map.entry("GB", "Reino Unido"),
                Map.entry("NL", "Países Bajos"),
                Map.entry("CH", "Suiza"),
                Map.entry("JP", "Japón"),
                Map.entry("CN", "China"),
                Map.entry("IN", "India"),
                Map.entry("AU", "Australia"),
                Map.entry("ZA", "Sudáfrica")
        );
        canonicalFrontendCountries.forEach((iso, name) -> {
            ISO_TO_SPANISH_NAME.put(iso, name);
            NORMALIZED_NAME_TO_ISO.put(normalizeText(name), iso);
        });
    }

    public boolean matchesVariant(
            BadgeParticipantQueryService.BadgeParticipantSnapshot participant,
            BadgeVariantDTO variant
    ) {
        if (participant == null || variant == null || variant.condition() == null) {
            return false;
        }
        return matchesCondition(participant, variant.condition());
    }

    public boolean matchesCondition(
            BadgeParticipantQueryService.BadgeParticipantSnapshot participant,
            BadgeConditionDTO condition
    ) {
        if (participant == null || condition == null) {
            return false;
        }
        String val = resolveValue(condition.fieldKey(), participant);
        String target = condition.value() != null ? condition.value().trim() : "";
        if (target.isBlank() || val == null || val.isBlank()) {
            return false;
        }

        if (isCountryKey(condition.fieldKey())) {
            String isoVal = normalizeCountryCode(val);
            String isoTarget = normalizeCountryCode(target);
            if (condition.operator() == ColorRuleOperator.EQUALS) {
                if (isoVal != null && isoTarget != null) {
                    return isoVal.equals(isoTarget);
                }
                return normalizeText(stripCountrySuffix(val)).equals(normalizeText(stripCountrySuffix(target)));
            }
            if (condition.operator() == ColorRuleOperator.CONTAINS) {
                if (isoVal != null && isoTarget != null && isoVal.equals(isoTarget)) {
                    return true;
                }
                return normalizeText(val).contains(normalizeText(stripCountrySuffix(target)));
            }
            return false;
        }

        if (condition.operator() == ColorRuleOperator.EQUALS) {
            if (val.trim().equalsIgnoreCase(target)) {
                return true;
            }
            if ("management.hotelName".equals(condition.fieldKey()) && participant.hotelName() != null) {
                if (participant.hotelName().trim().equalsIgnoreCase(target)) {
                    return true;
                }
                String[] parts = target.split(HOTEL_ROOM_SEPARATOR.pattern(), 2);
                return parts.length > 1 && participant.hotelName().trim().equalsIgnoreCase(parts[0].trim());
            }
            return false;
        } else if (condition.operator() == ColorRuleOperator.CONTAINS) {
            return val.toLowerCase(Locale.ROOT).contains(target.toLowerCase(Locale.ROOT));
        }
        return false;
    }

    public String resolveValue(
            String key,
            BadgeParticipantQueryService.BadgeParticipantSnapshot participant
    ) {
        if (key == null || key.isBlank() || participant == null) {
            return null;
        }
        JsonNode answers = participant.dynamicAnswers();
        if ("fullName".equals(key)) {
            String names = firstNonBlankText(answers, "nombres", "nombre_s", "nombre", "primerNombre", "primer_nombre", "firstName", "firstname");
            String surnames = firstNonBlankText(answers, "apellidos", "apellido_s", "apellido", "primerApellido", "primer_apellido", "lastName", "lastname");
            String combined = ((names == null ? "" : names.trim()) + " " + (surnames == null ? "" : surnames.trim())).trim();
            return combined.isBlank()
                    ? firstNonBlankText(answers, "fullName", "nombreCompleto", "nombre_completo", "nombres_completos", "name")
                    : combined;
        }
        if ("documentNumber".equals(key)) {
            String tipo = firstNonBlankText(answers, "tipoDocumento", "tipo_documento", "tipoDoc", "tipo_doc");
            String doc = firstNonBlankText(answers, "numeroDocumento", "nroDocumento", "nro_documento", "documentNumber", "documento", "documentoIdentidad", "dni");
            if (doc != null && !doc.isBlank()) {
                String tipoStr = (tipo != null && !tipo.isBlank()) ? tipo.trim() : "DNI";
                return tipoStr + " " + doc.trim();
            }
            return null;
        }
        if ("management.groupName".equals(key)) {
            return participant.groupName();
        }
        if ("management.hotelName".equals(key)) {
            String hName = participant.hotelName();
            String rNum = participant.roomNumber();
            if (hName != null && !hName.isBlank()) {
                if (rNum != null && !rNum.isBlank()) {
                    return hName.trim() + " - Hab. " + rNum.trim();
                }
                return hName.trim();
            }
            return null;
        }
        if ("management.roomNumber".equals(key)) {
            return participant.roomNumber();
        }

        String stripped = stripFormPrefix(key);
        String lower = stripped.toLowerCase(Locale.ROOT);

        if ("email".equals(lower) || "correo".equals(lower) || "correo_electronico".equals(lower)) {
            return firstNonBlankText(answers, key, stripped, "form." + stripped,
                    "email", "correo_electronico", "correo", "correoElectronico");
        }
        if ("phone".equals(lower) || "telefono".equals(lower) || "teléfono".equals(lower) || "numero_de_telefono".equals(lower)) {
            return firstNonBlankText(answers, key, stripped, "form." + stripped,
                    "phone", "numero_de_telefono", "telefono", "teléfono", "celular", "numeroTelefono");
        }
        if (isCountryKey(key)) {
            String raw = firstNonBlankText(answers, key, stripped, "form." + stripped,
                    "pais", "pais_de_residencia", "paisResidencia", "país", "country");
            return formatDisplayCountry(raw);
        }
        if (lower.contains("genero") || lower.contains("sexo")) {
            return firstNonBlankText(answers, key, stripped, "form." + stripped, "genero", "género", "sexo");
        }
        return firstNonBlankText(answers, key, stripped, "form." + stripped);
    }

    public static String stripFormPrefix(String key) {
        if (key == null) return "";
        return key.startsWith("form.") ? key.substring("form.".length()) : key;
    }

    public static boolean isCountryKey(String key) {
        if (key == null || key.isBlank()) return false;
        String lower = stripFormPrefix(key).toLowerCase(Locale.ROOT);
        return lower.contains("pais") || lower.contains("país") || lower.contains("country");
    }

    public static String normalizeCountryCode(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) return null;
        String trimmed = rawValue.trim();

        Matcher suffixMatcher = COUNTRY_SUFFIX_PATTERN.matcher(trimmed);
        if (suffixMatcher.find()) {
            String suffixIso = suffixMatcher.group(1).toUpperCase(Locale.ROOT);
            if (ISO_TO_SPANISH_NAME.containsKey(suffixIso)) {
                return suffixIso;
            }
        }

        String cleaned = stripCountrySuffix(trimmed);
        String upper = cleaned.toUpperCase(Locale.ROOT);
        if (upper.length() == 2 && ISO_TO_SPANISH_NAME.containsKey(upper)) {
            return upper;
        }
        return NORMALIZED_NAME_TO_ISO.get(normalizeText(cleaned));
    }

    public static String formatDisplayCountry(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) return null;
        String iso = normalizeCountryCode(rawValue);
        if (iso != null) {
            return ISO_TO_SPANISH_NAME.getOrDefault(iso, stripCountrySuffix(rawValue.trim()));
        }
        return rawValue.trim();
    }

    private static String stripCountrySuffix(String value) {
        return value == null ? "" : COUNTRY_SUFFIX_PATTERN.matcher(value.trim()).replaceAll("").trim();
    }

    private static String normalizeText(String value) {
        if (value == null) return "";
        String nfd = Normalizer.normalize(value.trim(), Normalizer.Form.NFD);
        return nfd.replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim();
    }

    private String firstNonBlankText(JsonNode answers, String... keys) {
        if (answers == null) {
            return null;
        }
        for (String key : keys) {
            if (key == null || key.isBlank()) continue;
            String exact = text(answers, key);
            if (exact != null) {
                return exact;
            }
        }
        Iterator<String> names = answers.fieldNames();
        while (names.hasNext()) {
            String fieldName = names.next();
            for (String key : keys) {
                if (key != null && fieldName.equalsIgnoreCase(key)) {
                    String val = text(answers, fieldName);
                    if (val != null) {
                        return val;
                    }
                }
            }
        }
        return null;
    }

    private String text(JsonNode answers, String key) {
        if (answers == null || !answers.has(key) || answers.get(key).isNull()) {
            return null;
        }
        JsonNode node = answers.get(key);
        if (node.isArray()) {
            List<String> parts = new ArrayList<>();
            for (JsonNode item : node) {
                if (item != null && !item.isNull() && !item.asText().isBlank()) {
                    parts.add(item.asText().trim());
                }
            }
            return parts.isEmpty() ? null : String.join(", ", parts);
        }
        String value = node.asText();
        return value.isBlank() ? null : value.trim();
    }
}
