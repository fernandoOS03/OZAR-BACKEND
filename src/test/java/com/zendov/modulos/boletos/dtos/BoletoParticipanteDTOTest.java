package com.zendov.modulos.boletos.dtos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BoletoParticipanteDTOTest {

        @Test
        @DisplayName("nombreCompleto() debe manejar null-safety estricto en todas las combinaciones")
        void nombreCompleto_nullSafety() {
                // Caso 1: Ambos presentes
                BoletoParticipanteDTO dto1 = new BoletoParticipanteDTO(
                                UUID.randomUUID(), "Juan Carlos", "Pérez López", "DNI", "12345678",
                                "Lima", "Perú", "PARTICIPANTE", "Bus 1", "Hotel A", "101", "Maestro 1", "Grupo 1",
                                "Congreso 2026", "01/11/2026", "Auditorio Central");
                assertEquals("PÉREZ LÓPEZ, Juan Carlos", dto1.nombreCompleto());

                // Caso 2: Apellidos null, nombres presente
                BoletoParticipanteDTO dto2 = new BoletoParticipanteDTO(
                                UUID.randomUUID(), "María", null, "DNI", "12345678",
                                null, null, null, null, null, null, null, null, null, null, null);
                assertEquals("María", dto2.nombreCompleto());

                // Caso 3: Apellidos vacío, nombres presente
                BoletoParticipanteDTO dto3 = new BoletoParticipanteDTO(
                                UUID.randomUUID(), "María", "   ", "DNI", "12345678",
                                null, null, null, null, null, null, null, null, null, null, null);
                assertEquals("María", dto3.nombreCompleto());

                // Caso 4: Nombres null, apellidos presente
                BoletoParticipanteDTO dto4 = new BoletoParticipanteDTO(
                                UUID.randomUUID(), null, "Gómez", "DNI", "12345678",
                                null, null, null, null, null, null, null, null, null, null, null);
                assertEquals("GÓMEZ", dto4.nombreCompleto());

                // Caso 5: Nombres vacío, apellidos presente
                BoletoParticipanteDTO dto5 = new BoletoParticipanteDTO(
                                UUID.randomUUID(), "   ", "Gómez", "DNI", "12345678",
                                null, null, null, null, null, null, null, null, null, null, null);
                assertEquals("GÓMEZ", dto5.nombreCompleto());

                // Caso 6: Ambos null
                BoletoParticipanteDTO dto6 = new BoletoParticipanteDTO(
                                UUID.randomUUID(), null, null, "DNI", "12345678",
                                null, null, null, null, null, null, null, null, null, null, null);
                assertEquals("PARTICIPANTE", dto6.nombreCompleto());

                // Caso 7: Ambos vacíos
                BoletoParticipanteDTO dto7 = new BoletoParticipanteDTO(
                                UUID.randomUUID(), "   ", "", "DNI", "12345678",
                                null, null, null, null, null, null, null, null, null, null, null);
                assertEquals("PARTICIPANTE", dto7.nombreCompleto());
        }

        @Test
        @DisplayName("nombreArchivoPdf() debe generar nombre seguro ante valores null o especiales")
        void nombreArchivoPdf_nullSafety() {
                UUID id = UUID.fromString("11111111-2222-3333-4444-555555555555");

                // Caso 1: Ambos presentes con caracteres especiales y espacios
                BoletoParticipanteDTO dto1 = new BoletoParticipanteDTO(
                                id, "Juan", "Gonzáles Flores", "DNI", "12345678",
                                null, null, null, null, null, null, null, null,
                                "Festival zendov 2026!", null, null);
                assertEquals("boleto-festival-zendov-2026-gonzles-flores.pdf", dto1.nombreArchivoPdf());

                // Caso 2: Apellidos null -> usa ID
                BoletoParticipanteDTO dto2 = new BoletoParticipanteDTO(
                                id, "Juan", null, "DNI", "12345678",
                                null, null, null, null, null, null, null, null,
                                "Cumbre Líderes", null, null);
                assertEquals("boleto-cumbre-lderes-11111111-2222-3333-4444-555555555555.pdf", dto2.nombreArchivoPdf());

                // Caso 3: NombreEvento null -> usa "evento"
                BoletoParticipanteDTO dto3 = new BoletoParticipanteDTO(
                                id, "Juan", "Ramírez", "DNI", "12345678",
                                null, null, null, null, null, null, null, null,
                                null, null, null);
                assertEquals("boleto-evento-ramrez.pdf", dto3.nombreArchivoPdf());

                // Caso 4: Ambos null -> boleto-evento-${id}.pdf
                BoletoParticipanteDTO dto4 = new BoletoParticipanteDTO(
                                id, null, null, "DNI", "12345678",
                                null, null, null, null, null, null, null, null,
                                null, null, null);
                assertEquals("boleto-evento-11111111-2222-3333-4444-555555555555.pdf", dto4.nombreArchivoPdf());

                // Caso 5: Ambos null e ID null
                BoletoParticipanteDTO dto5 = new BoletoParticipanteDTO(
                                null, null, null, null, null,
                                null, null, null, null, null, null, null, null,
                                null, null, null);
                assertEquals("boleto-evento-ticket.pdf", dto5.nombreArchivoPdf());
        }
}
