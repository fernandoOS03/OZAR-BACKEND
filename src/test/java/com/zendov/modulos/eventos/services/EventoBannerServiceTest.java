package com.zendov.modulos.eventos.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.modulos.eventos.dtos.EventoResponseDTO;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.eventos.repositories.EventoRepository;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EventoBannerServiceTest {

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private EventConfigurationRepository eventConfigurationRepository;

    @Mock
    private SafeAssetUrlValidator safeAssetUrlValidator;

    @InjectMocks
    private EventoService eventoService;

    @Test
    @DisplayName("actualizarBanner debe actualizar el campo bannerUrl y persistirlo")
    void testActualizarBannerExitoso() {
        UUID eventoId = UUID.randomUUID();
        String bannerUrl = "https://cdn.zendovevents.com/user/banners/abc-123.webp";

        EventoEntity entidad = new EventoEntity();
        entidad.setId(eventoId);
        entidad.setNombre("Tech Summit 2026");
        entidad.setSlug("tech-summit-2026");
        entidad.setActivo(true);
        entidad.setFechaInicio(LocalDate.now().plusDays(5));
        entidad.setFechaFin(LocalDate.now().plusDays(7));
        entidad.setConfiguration(new EventConfiguration());

        when(safeAssetUrlValidator.isValid(bannerUrl)).thenReturn(true);
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(entidad));
        when(eventoRepository.save(any(EventoEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        EventoResponseDTO resultado = eventoService.actualizarBanner(eventoId, bannerUrl);

        ArgumentCaptor<EventoEntity> captor = ArgumentCaptor.forClass(EventoEntity.class);
        verify(eventoRepository).save(captor.capture());

        assertEquals(bannerUrl, captor.getValue().getBannerUrl());
        assertEquals(bannerUrl, resultado.getBannerUrl());
        assertEquals("Tech Summit 2026", resultado.getNombre());
    }

    @Test
    @DisplayName("actualizarBanner con null debe eliminar el banner existente")
    void testEliminarBanner() {
        UUID eventoId = UUID.randomUUID();

        EventoEntity entidad = new EventoEntity();
        entidad.setId(eventoId);
        entidad.setNombre("Tech Summit 2026");
        entidad.setSlug("tech-summit-2026");
        entidad.setActivo(true);
        entidad.setBannerUrl("https://cdn.zendovevents.com/user/banners/old.png");
        entidad.setConfiguration(new EventConfiguration());

        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(entidad));
        when(eventoRepository.save(any(EventoEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        EventoResponseDTO resultado = eventoService.actualizarBanner(eventoId, null);

        ArgumentCaptor<EventoEntity> captor = ArgumentCaptor.forClass(EventoEntity.class);
        verify(eventoRepository).save(captor.capture());

        assertNull(captor.getValue().getBannerUrl());
        assertNull(resultado.getBannerUrl());
    }

    @Test
    @DisplayName("actualizarBanner debe lanzar ResourceNotFoundException si el evento no existe")
    void testEventoNoEncontrado() {
        UUID eventoId = UUID.randomUUID();
        when(safeAssetUrlValidator.isValid(anyString())).thenReturn(true);
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () ->
                eventoService.actualizarBanner(eventoId, "https://cdn.example.com/banner.png"));
    }

    @Test
    @DisplayName("actualizarBanner debe lanzar BadRequestException si bannerUrl no es segura o autorizada")
    void testActualizarBannerUrlInvalida() {
        UUID eventoId = UUID.randomUUID();
        String invalidUrl = "http://malicious.com/banner.png";
        when(safeAssetUrlValidator.isValid(invalidUrl)).thenReturn(false);

        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> eventoService.actualizarBanner(eventoId, invalidUrl));
        assertEquals("La URL del banner no es válida o no pertenece al dominio autorizado", ex.getMessage());
    }
}
