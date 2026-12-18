package com.zendov.modulos.reportes.services;

import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.reportes.dtos.ResolvedLogo;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.modulos.usuarios.repositories.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReportLogoResolverServiceTest {

    @Mock
    private UserRepository userRepository;

    @Test
    @DisplayName("Devuelve logo de perfil normalizado a PNG y redimensionado si excede 400px")
    void resuelveLogoDePerfilValido() throws Exception {
        UUID orgId = UUID.randomUUID();
        String url = "https://cdn.ozar.test/logos/org.png";

        EventoEntity evento = new EventoEntity();
        evento.setOrganizadorId(orgId);

        UsersEntity user = UsersEntity.builder()
                .userId(orgId)
                .nombre("Org")
                .email("org@test.com")
                .password("x")
                .logoUrl(url)
                .build();
        when(userRepository.findById(orgId)).thenReturn(Optional.of(user));

        byte[] largePng = crearPng(800, 200);
        SafeAssetUrlValidator validator = new SafeAssetUrlValidator("https://cdn.ozar.test");
        ReportLogoResolverService service = new ReportLogoResolverService(userRepository, validator) {
            @Override
            protected byte[] descargarImagen(String logoUrl) {
                return largePng;
            }
        };

        ResolvedLogo resolved = service.resolverLogoEvento(evento);
        assertEquals(ReportLogoResolverService.ORIGEN_PERFIL, resolved.origen());
        assertEquals(400, resolved.width());
        assertEquals(100, resolved.height());

        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(resolved.pngBytes()));
        assertNotNull(decoded);
        assertEquals(400, decoded.getWidth());
    }

    @Test
    @DisplayName("Si el organizador no tiene logo configurado, usa el logo oficial de Zendov")
    void usaLogoZendovCuandoPerfilNoTieneLogo() throws Exception {
        UUID orgId = UUID.randomUUID();
        EventoEntity evento = new EventoEntity();
        evento.setOrganizadorId(orgId);

        UsersEntity user = UsersEntity.builder()
                .userId(orgId)
                .nombre("Org")
                .email("org@test.com")
                .password("x")
                .logoUrl(null)
                .build();
        when(userRepository.findById(orgId)).thenReturn(Optional.of(user));

        ReportLogoResolverService service = new ReportLogoResolverService(userRepository, null);
        ResolvedLogo resolved = service.resolverLogoEvento(evento);

        assertEquals(ZendovBrandLogoGenerator.ORIGEN_ZENDOV, resolved.origen());
        assertTrue(resolved.pngBytes().length > 0);
        assertNotNull(ImageIO.read(new ByteArrayInputStream(resolved.pngBytes())));
    }

    @Test
    @DisplayName("Si la URL del logo es rechazada por SafeAssetUrlValidator, cae al logo de Zendov")
    void usaLogoZendovCuandoUrlBloqueadaPorValidador() {
        UUID orgId = UUID.randomUUID();
        EventoEntity evento = new EventoEntity();
        evento.setOrganizadorId(orgId);

        UsersEntity user = UsersEntity.builder()
                .userId(orgId)
                .nombre("Org")
                .email("org@test.com")
                .password("x")
                .logoUrl("http://169.254.169.254/latest/meta-data")
                .build();
        when(userRepository.findById(orgId)).thenReturn(Optional.of(user));

        SafeAssetUrlValidator validator = new SafeAssetUrlValidator("https://cdn.ozar.test");
        ReportLogoResolverService service = new ReportLogoResolverService(userRepository, validator);
        ResolvedLogo resolved = service.resolverLogoEvento(evento);

        assertEquals(ZendovBrandLogoGenerator.ORIGEN_ZENDOV, resolved.origen());
    }

    private byte[] crearPng(int w, int h) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, w, h);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "PNG", baos);
        return baos.toByteArray();
    }
}
