package com.zendov.modulos.eventos.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.modulos.eventos.dtos.FormularioPublicoResponseDTO;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;

/**
 * Cubre las dos mitades del formulario de registro: la lectura pública que
 * cruza
 * del schema global al del tenant, y la escritura de la config visual.
 *
 * <p>
 * No sustituye a una prueba de integración contra PostgreSQL: aquí el cruce de
 * schemas se simula con un {@link TenantRunner} mockeado. Lo que sí verifica es
 * el
 * contrato observable (qué se devuelve, qué se rechaza, en qué orden se lee).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EventoFormularioServiceTest {

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private FormularioCampoRepository formularioCampoRepository;

    @Mock
    private TenantRunner tenantRunner;

    @Mock
    private com.zendov.modulos.eventos.repositories.EventConfigurationRepository eventConfigurationRepository;

    @Mock
    private EventModuleCapabilityService eventModuleCapabilityService;

    @Mock
    private com.zendov.modulos.formularios.services.FormularioCampoService formularioCampoService;

    @InjectMocks
    private EventoService service;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final String SLUG = "congreso-2026";
    private static final String TENANT = "evt_congreso_2026";

    @BeforeEach
    void setUp() {
        // El runner real abre una transacción y cambia el contexto; en el test solo
        // necesitamos que ejecute el supplier para poder observar qué se le pide.
        when(tenantRunner.runInTenantContext(anyString(), any(Supplier.class)))
                .thenAnswer(inv -> ((Supplier<?>) inv.getArgument(1)).get());
        when(formularioCampoService.listarCampos()).thenReturn(List.of());
    }

    private EventoEntity eventoActivo() {
        EventoEntity evento = new EventoEntity();
        evento.setId(UUID.randomUUID());
        evento.setSlug(SLUG);
        evento.setNombre("Congreso 2026");
        evento.setTenantId(TENANT);
        evento.setActivo(true);
        return evento;
    }

    private FormularioCampoEntity campo(String llave, int orden) {
        FormularioCampoEntity c = new FormularioCampoEntity();
        c.setId(UUID.randomUUID());
        c.setLlave(llave);
        c.setEtiqueta(llave.replace('_', ' '));
        c.setTipo(TipoCampoEnum.TEXT);
        c.setRequerido(true);
        c.setOrden(orden);
        return c;
    }

    // ==========================================================
    // Lectura pública
    // ==========================================================

    @Test
    void lecturaPublicaDevuelveCamposYConfig() throws Exception {
        EventoEntity evento = eventoActivo();
        JsonNode config = objectMapper.readTree("""
                {"schema":{"settings":{"navigationMode":"conversacional"}}}
                """);
        evento.setFormConfig(config);

        when(eventoRepository.findBySlug(SLUG)).thenReturn(java.util.Optional.of(evento));
        FormularioCampoEntity c1 = campo("nombre", 0);
        FormularioCampoEntity c2 = campo("email", 1);
        when(formularioCampoRepository.findAllByOrderByOrdenAsc())
                .thenReturn(List.of(c1, c2));
        when(formularioCampoService.listarCampos())
                .thenReturn(List.of(
                        new com.zendov.modulos.formularios.dtos.FormularioCampoResponseDTO(c1),
                        new com.zendov.modulos.formularios.dtos.FormularioCampoResponseDTO(c2)));

        FormularioPublicoResponseDTO res = service.obtenerFormularioPublico(SLUG);

        assertEquals(evento.getId(), res.eventoId());
        assertEquals(2, res.campos().size());
        assertEquals(config, res.config());
    }

    @Test
    void lecturaPublicaCruzaAlTenantDelEvento() {
        EventoEntity evento = eventoActivo();
        when(eventoRepository.findBySlug(SLUG)).thenReturn(java.util.Optional.of(evento));
        when(formularioCampoRepository.findAllByOrderByOrdenAsc()).thenReturn(List.of());

        service.obtenerFormularioPublico(SLUG);

        // El cruce tiene que apuntar al tenant del evento, no a otro. Si el slug se
        // normalizara a mano se rompería con slugs que traigan caracteres raros.
        verify(tenantRunner).runInTenantContext(eq(TENANT), any(Supplier.class));
    }

    @Test
    void lecturaPublicaVuelveALeerPreguntasTrasUnCambio() {
        EventoEntity evento = eventoActivo();
        when(eventoRepository.findBySlug(SLUG)).thenReturn(java.util.Optional.of(evento));
        FormularioCampoEntity inicial = campo("pregunta_inicial", 0);
        FormularioCampoEntity actualizado = campo("pregunta_actualizada", 0);
        when(formularioCampoService.listarCampos()).thenReturn(
                List.of(new com.zendov.modulos.formularios.dtos.FormularioCampoResponseDTO(inicial)),
                List.of(new com.zendov.modulos.formularios.dtos.FormularioCampoResponseDTO(actualizado)));

        FormularioPublicoResponseDTO primera = service.obtenerFormularioPublico(SLUG);
        FormularioPublicoResponseDTO segunda = service.obtenerFormularioPublico(SLUG);

        assertEquals("pregunta_inicial", primera.campos().get(0).llave());
        assertEquals("pregunta_actualizada", segunda.campos().get(0).llave());
        verify(formularioCampoService, times(2)).listarCampos();
    }

    @Test
    void eventoInactivoNoDevuelveFormulario() {
        EventoEntity evento = eventoActivo();
        evento.setActivo(false);
        when(eventoRepository.findBySlug(SLUG)).thenReturn(java.util.Optional.of(evento));

        // Un evento desactivado no debe seguir admitting registros: 404, no un
        // formulario vacío que el participante pueda enviar.
        assertThrows(ResourceNotFoundException.class, () -> service.obtenerFormularioPublico(SLUG));
        verify(tenantRunner, never()).runInTenantContext(anyString(), any(Supplier.class));
    }

    @Test
    void slugDesconocidoDevuelve404() {
        when(eventoRepository.findBySlug(SLUG)).thenReturn(java.util.Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.obtenerFormularioPublico(SLUG));
    }

    @Test
    void eventoSinTenantDevuelveConfigSinCampos() {
        EventoEntity evento = eventoActivo();
        evento.setTenantId(null);
        when(eventoRepository.findBySlug(SLUG)).thenReturn(java.util.Optional.of(evento));

        FormularioPublicoResponseDTO res = service.obtenerFormularioPublico(SLUG);

        assertTrue(res.campos().isEmpty());
        // Sin tenant no hay dónde leer preguntas, pero la config visual sí se
        // entrega: el participante al menos ve el tema en vez de una pantalla vacía.
        verify(tenantRunner, never()).runInTenantContext(anyString(), any(Supplier.class));
    }

    @Test
    void configNeverGuardadoEsNullYNoUnObjetoVacio() {
        EventoEntity evento = eventoActivo();
        evento.setFormConfig(null);
        when(eventoRepository.findBySlug(SLUG)).thenReturn(java.util.Optional.of(evento));
        when(formularioCampoRepository.findAllByOrderByOrdenAsc()).thenReturn(List.of(campo("nombre", 0)));

        // `null` = nunca configurado. Devolver `{}` haría creer que hay un schema
        // vacío y el frontend no podría distinguir "sin configurar" de "vacío".
        assertEquals(null, service.obtenerFormularioPublico(SLUG).config());
    }

    // ==========================================================
    // Escritura de la configuración visual
    // ==========================================================

    @Test
    void guardaConfigSinPreguntas() throws Exception {
        EventoEntity evento = eventoActivo();
        when(eventoRepository.findById(evento.getId())).thenReturn(java.util.Optional.of(evento));
        JsonNode config = objectMapper.readTree("""
                {"schema":{"settings":{"navigationMode":"standard"},
                 "storyboard":{"welcome":["welcome_title"],"questions":[],"success":[]}}}
                """);

        service.actualizarFormConfig(evento.getId(), config);

        ArgumentCaptor<EventoEntity> captor = ArgumentCaptor.forClass(EventoEntity.class);
        verify(eventoRepository).save(captor.capture());
        assertEquals(config, captor.getValue().getFormConfig());
    }

    @Test
    void guardaConfigConPreguntasEnStoryboard() throws Exception {
        EventoEntity evento = eventoActivo();
        when(eventoRepository.findById(evento.getId())).thenReturn(java.util.Optional.of(evento));
        JsonNode config = objectMapper.readTree("""
                {"schema":{"storyboard":{"questions":["email","nombre"]}}}
                """);

        service.actualizarFormConfig(evento.getId(), config);

        ArgumentCaptor<EventoEntity> captor = ArgumentCaptor.forClass(EventoEntity.class);
        verify(eventoRepository).save(captor.capture());
        assertEquals(config, captor.getValue().getFormConfig());
    }

    @Test
    void guardaConfigEnvueltoEnObjetoConfig() throws Exception {
        EventoEntity evento = eventoActivo();
        when(eventoRepository.findById(evento.getId())).thenReturn(java.util.Optional.of(evento));
        JsonNode payload = objectMapper.readTree("""
                {"config":{"schema":{"settings":{"theme":"dark"},"storyboard":{"questions":["q_1"]}}}}
                """);

        service.actualizarFormConfig(evento.getId(), payload);

        ArgumentCaptor<EventoEntity> captor = ArgumentCaptor.forClass(EventoEntity.class);
        verify(eventoRepository).save(captor.capture());
        assertEquals(payload.get("config"), captor.getValue().getFormConfig());
    }

    @Test
    void aceptaStoryboardQuestionsVacio() throws Exception {
        EventoEntity evento = eventoActivo();
        when(eventoRepository.findById(evento.getId())).thenReturn(java.util.Optional.of(evento));
        JsonNode config = objectMapper.readTree("""
                {"schema":{"storyboard":{"questions":[]}}}
                """);

        service.actualizarFormConfig(evento.getId(), config);

        verify(eventoRepository).save(any(EventoEntity.class));
    }

    @Test
    void rechazaConfigNull() {
        assertThrows(BadRequestException.class,
                () -> service.actualizarFormConfig(UUID.randomUUID(), null));
    }

    @Test
    void rechazaConfigQueNoEsObjeto() throws Exception {
        // Un array o un string sonibles en JSON pero no pueden ser un schema.
        JsonNode noObjeto = objectMapper.readTree("[1,2,3]");
        assertThrows(BadRequestException.class,
                () -> service.actualizarFormConfig(UUID.randomUUID(), noObjeto));
    }

    @Test
    void escrituraSobreEventoInexistenteDevuelve404() {
        UUID id = UUID.randomUUID();
        when(eventoRepository.findById(id)).thenReturn(java.util.Optional.empty());
        JsonNode config = objectMapper.createObjectNode();
        assertThrows(ResourceNotFoundException.class, () -> service.actualizarFormConfig(id, config));
    }

    @Test
    void laConfigGuardadaSeExponeEnElDtoDelEvento() throws Exception {
        EventoEntity evento = eventoActivo();
        JsonNode config = objectMapper.readTree("""
                {"schema":{"settings":{"navigationMode":"conversacional"}}}
                """);
        evento.setFormConfig(config);
        when(eventoRepository.findBySlug(SLUG)).thenReturn(java.util.Optional.of(evento));
        when(formularioCampoRepository.findAllByOrderByOrdenAsc()).thenReturn(List.of());

        // `data.formConfig` en el frontend dejó de ser siempre `undefined`: el DTO
        // del evento por slug ya lo lleva, que es de donde salía el fallback.
        var dto = service.obtenerEventoPorSlug(SLUG);
        assertNotNull(dto.getFormConfig());
        assertEquals(config, dto.getFormConfig());
    }
}
