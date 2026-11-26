package com.zendov.modulos.participantes.repositories;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.EntityGraph;

import com.zendov.modulos.participantes.entities.ParticipantsEntity;

/**
 * P-01: documenta el contrato de {@link ParticipantRepository#findById(UUID)}.
 * El listener de notificaciones lee el participante dentro de una transaccion corta de tenant y construye
 * las variables del correo despues, con la entidad desasociada (open-in-view=false). Todo lo que
 * {@code NotificacionDispatcherService.construirVariables} recorre (grupo.nombre, habitacion.numero,
 * habitacion.hotel.nombre) debe venir cargado por el {@code @EntityGraph}.
 * No usa base de datos: inspecciona la anotacion y valida que cada ruta exista como atributo de entidad.
 */
class ParticipantRepositoryFindByIdGraphTest {

    private static Set<String> attributePathsDeFindById() throws NoSuchMethodException {
        Method findById = ParticipantRepository.class.getDeclaredMethod("findById", UUID.class);
        EntityGraph graph = findById.getAnnotation(EntityGraph.class);
        assertNotNull(graph, "findById(UUID) debe declarar @EntityGraph");
        return Arrays.stream(graph.attributePaths()).collect(Collectors.toSet());
    }

    @Test
    @DisplayName("findById carga las relaciones LAZY que usa el flujo de notificaciones")
    void findById_incluyeRelacionesUsadasPorNotificaciones() throws Exception {
        Set<String> paths = attributePathsDeFindById();

        assertTrue(paths.contains("grupo"), "falta 'grupo' (construirVariables lee grupo.nombre)");
        assertTrue(paths.contains("habitacion"), "falta 'habitacion' (construirVariables lee habitacion.numero)");
        assertTrue(paths.contains("habitacion.hotel"),
                "falta 'habitacion.hotel': construirVariables lanzaria LazyInitializationException (P-01)");
    }

    @Test
    @DisplayName("cada ruta del @EntityGraph de findById existe como atributo de las entidades")
    void findById_todasLasRutasExistenEnLasEntidades() throws Exception {
        for (String path : attributePathsDeFindById()) {
            Class<?> actual = ParticipantsEntity.class;
            for (String segmento : path.split("\\.")) {
                Field field = buscarCampo(actual, segmento);
                assertNotNull(field, "La ruta '" + path + "' no existe: " + actual.getSimpleName() + "." + segmento);
                actual = field.getType();
            }
        }
    }

    private static Field buscarCampo(Class<?> tipo, String nombre) {
        for (Class<?> c = tipo; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                return c.getDeclaredField(nombre);
            } catch (NoSuchFieldException ignored) {
                // continuar con la superclase
            }
        }
        return null;
    }
}
