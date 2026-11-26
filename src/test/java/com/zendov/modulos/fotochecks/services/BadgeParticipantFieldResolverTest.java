package com.zendov.modulos.fotochecks.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zendov.modulos.fotochecks.dtos.BadgeConditionDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeVariantDTO;
import com.zendov.modulos.fotochecks.dtos.ColorRuleOperator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BadgeParticipantFieldResolverTest {

    private final BadgeParticipantFieldResolver resolver = new BadgeParticipantFieldResolver();
    private final ObjectMapper objectMapper = new ObjectMapper();

    private BadgeParticipantQueryService.BadgeParticipantSnapshot snapshotWith(ObjectNode answers) {
        return new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                UUID.randomUUID(), "Grupo Alpha", "Hotel Sol", "301", answers
        );
    }

    @Test
    @DisplayName("Resuelve fullName combinando variantes de nombres y apellidos o usando fallback completo")
    void testResolveFullName() {
        var splitNames = snapshotWith(objectMapper.createObjectNode()
                .put("nombres", "Ana Lucia")
                .put("apellidos", "Torres Vega"));
        assertThat(resolver.resolveValue("fullName", splitNames)).isEqualTo("Ana Lucia Torres Vega");

        var nombreS = snapshotWith(objectMapper.createObjectNode()
                .put("nombre_s", "Carlos")
                .put("lastName", "Mendoza"));
        assertThat(resolver.resolveValue("fullName", nombreS)).isEqualTo("Carlos Mendoza");

        var singleField = snapshotWith(objectMapper.createObjectNode()
                .put("nombreCompleto", "María José Paredes"));
        assertThat(resolver.resolveValue("fullName", singleField)).isEqualTo("María José Paredes");
    }

    @Test
    @DisplayName("Resuelve documentNumber combinando tipoDocumento o prefijo DNI por defecto")
    void testResolveDocumentNumber() {
        var withType = snapshotWith(objectMapper.createObjectNode()
                .put("tipoDocumento", "CE")
                .put("numeroDocumento", "00123456"));
        assertThat(resolver.resolveValue("documentNumber", withType)).isEqualTo("CE 00123456");

        var defaultDni = snapshotWith(objectMapper.createObjectNode()
                .put("nroDocumento", "55443322"));
        assertThat(resolver.resolveValue("documentNumber", defaultDni)).isEqualTo("DNI 55443322");

        var dniAlias = snapshotWith(objectMapper.createObjectNode()
                .put("dni", "70809010"));
        assertThat(resolver.resolveValue("documentNumber", dniAlias)).isEqualTo("DNI 70809010");
    }

    @Test
    @DisplayName("Resuelve alias en español para email con y sin prefijo form.")
    void testResolveEmailAliases() {
        var correoElec = snapshotWith(objectMapper.createObjectNode()
                .put("correo_electronico", "ana@ozar.com"));
        assertThat(resolver.resolveValue("email", correoElec)).isEqualTo("ana@ozar.com");
        assertThat(resolver.resolveValue("form.email", correoElec)).isEqualTo("ana@ozar.com");

        var correoSimple = snapshotWith(objectMapper.createObjectNode()
                .put("correo", "pedro@ozar.com"));
        assertThat(resolver.resolveValue("email", correoSimple)).isEqualTo("pedro@ozar.com");

        var camel = snapshotWith(objectMapper.createObjectNode()
                .put("correoElectronico", "luis@ozar.com"));
        assertThat(resolver.resolveValue("form.email", camel)).isEqualTo("luis@ozar.com");
    }

    @Test
    @DisplayName("Resuelve alias en español para teléfono con y sin prefijo form.")
    void testResolvePhoneAliases() {
        var numTel = snapshotWith(objectMapper.createObjectNode()
                .put("numero_de_telefono", "+51 999111222"));
        assertThat(resolver.resolveValue("phone", numTel)).isEqualTo("+51 999111222");
        assertThat(resolver.resolveValue("form.phone", numTel)).isEqualTo("+51 999111222");

        var cel = snapshotWith(objectMapper.createObjectNode()
                .put("celular", "987654321"));
        assertThat(resolver.resolveValue("phone", cel)).isEqualTo("987654321");

        var tilde = snapshotWith(objectMapper.createObjectNode()
                .put("teléfono", "912345678"));
        assertThat(resolver.resolveValue("form.telefono", tilde)).isEqualTo("912345678");

        var camel = snapshotWith(objectMapper.createObjectNode()
                .put("numeroTelefono", "900100200"));
        assertThat(resolver.resolveValue("phone", camel)).isEqualTo("900100200");
    }

    @Test
    @DisplayName("Normaliza país bidireccionalmente entre código ISO, nombre con sufijo y coincidencia en variantes")
    void testBidirectionalCountryNormalizationAndMatching() {
        var peIso = snapshotWith(objectMapper.createObjectNode().put("pais", "PE"));
        assertThat(resolver.resolveValue("pais", peIso)).isEqualTo("Perú");
        assertThat(resolver.resolveValue("form.pais_de_residencia", peIso)).isEqualTo("Perú");

        var peWithSuffix = snapshotWith(objectMapper.createObjectNode().put("pais_de_residencia", "Perú (PE)"));
        assertThat(resolver.resolveValue("form.pais_de_residencia", peWithSuffix)).isEqualTo("Perú");

        assertThat(resolver.matchesCondition(peIso,
                new BadgeConditionDTO("pais", ColorRuleOperator.EQUALS, "Perú"))).isTrue();
        assertThat(resolver.matchesCondition(peIso,
                new BadgeConditionDTO("pais", ColorRuleOperator.EQUALS, "Peru"))).isTrue();
        assertThat(resolver.matchesCondition(peIso,
                new BadgeConditionDTO("pais", ColorRuleOperator.EQUALS, "Perú (PE)"))).isTrue();
        assertThat(resolver.matchesCondition(peIso,
                new BadgeConditionDTO("pais", ColorRuleOperator.EQUALS, "PE"))).isTrue();
        assertThat(resolver.matchesCondition(peIso,
                new BadgeConditionDTO("pais", ColorRuleOperator.CONTAINS, "PE"))).isTrue();
        assertThat(resolver.matchesCondition(peIso,
                new BadgeConditionDTO("pais", ColorRuleOperator.CONTAINS, "Per"))).isTrue();
        assertThat(resolver.matchesCondition(peIso,
                new BadgeConditionDTO("pais", ColorRuleOperator.EQUALS, "CO"))).isFalse();
    }

    @Test
    @DisplayName("Resuelve hotel con y sin habitación y coincide en variantes por nombre base de hotel")
    void testHotelAndRoomResolutionAndMatching() {
        var withRoom = new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                UUID.randomUUID(), "VIP", "Sonesta", "301", objectMapper.createObjectNode());
        assertThat(resolver.resolveValue("management.hotelName", withRoom)).isEqualTo("Sonesta - Hab. 301");
        assertThat(resolver.resolveValue("management.roomNumber", withRoom)).isEqualTo("301");
        assertThat(resolver.resolveValue("management.groupName", withRoom)).isEqualTo("VIP");

        var withoutRoom = new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                UUID.randomUUID(), "VIP", "Sonesta", null, objectMapper.createObjectNode());
        assertThat(resolver.resolveValue("management.hotelName", withoutRoom)).isEqualTo("Sonesta");

        assertThat(resolver.matchesCondition(withRoom,
                new BadgeConditionDTO("management.hotelName", ColorRuleOperator.EQUALS, "Sonesta"))).isTrue();
        assertThat(resolver.matchesCondition(withRoom,
                new BadgeConditionDTO("management.hotelName", ColorRuleOperator.EQUALS, "Sonesta - Hab. 301"))).isTrue();
        assertThat(resolver.matchesCondition(withoutRoom,
                new BadgeConditionDTO("management.hotelName", ColorRuleOperator.EQUALS, "Sonesta - Hab. 301"))).isTrue();
    }

    @Test
    @DisplayName("Resuelve género/sexo, claves form.* dinámicas, arrays JSON y rechaza condiciones con valor vacío")
    void testGenderDynamicArraysAndBlankCondition() {
        ObjectNode answers = objectMapper.createObjectNode()
                .put("sexo", "FEMENINO")
                .put("form.talla_polo", "L");
        ArrayNode tallas = answers.putArray("form.intereses");
        tallas.add("Música").add("Deportes");

        var p = snapshotWith(answers);

        assertThat(resolver.resolveValue("genero", p)).isEqualTo("FEMENINO");
        assertThat(resolver.resolveValue("talla_polo", p)).isEqualTo("L");
        assertThat(resolver.resolveValue("intereses", p)).isEqualTo("Música, Deportes");

        BadgeVariantDTO blankVariant = new BadgeVariantDTO(
                "v-blank", "Vacía",
                new BadgeConditionDTO("genero", ColorRuleOperator.EQUALS, "   "),
                "#2563EB"
        );
        assertThat(resolver.matchesVariant(p, blankVariant)).isFalse();
        assertThat(resolver.matchesCondition(p, null)).isFalse();
    }
}
