package com.zendov.shared.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.zendov.shared.services.CatalogoService.EntidadesFinancieras;
import com.zendov.shared.services.CatalogoService.Pais;
import com.zendov.shared.services.CatalogoService.TipoDocumento;

/**
 * Verifica la carga de los catálogos classpath y las reglas de validación
 * de países y tipos de documento (corazón del mapeo género/documento/país).
 */
class CatalogoServiceTest {

    private CatalogoService catalogoService;

    @BeforeEach
    void setUp() {
        catalogoService = new CatalogoService();
        catalogoService.cargarCatalogos();
    }

    @Test
    void cargaPaisesDesdeRecurso() {
        assertFalse(catalogoService.obtenerPaises().isEmpty(), "Debe cargar países desde /catalogos/paises.json");
        assertTrue(catalogoService.obtenerPaises().size() > 200, "El catálogo debe tener más de 200 países");
    }

    @Test
    void paisesContienenCodigoYNombreEspanol() {
        Pais peru = catalogoService.obtenerPaises().stream()
                .filter(p -> "PE".equals(p.codigo()))
                .findFirst()
                .orElseThrow();
        assertEquals("Perú", peru.nombreEs());
    }

    @Test
    void esPaisValidoIgnoraMayusculas() {
        assertTrue(catalogoService.esPaisValido("PE"));
        assertTrue(catalogoService.esPaisValido("pe"));
        assertTrue(catalogoService.esPaisValido("CO"));
    }

    @Test
    void esPaisInvalidoConCodigosInexistentes() {
        assertFalse(catalogoService.esPaisValido("ZZ"));
        assertFalse(catalogoService.esPaisValido(null));
        assertFalse(catalogoService.esPaisValido("PER")); // 3 letras no es ISO alpha-2
    }

    @Test
    void cargaTiposDeDocumento() {
        assertEquals(3, catalogoService.obtenerTiposDocumento().size());
    }

    @Test
    void tipoDocumentoPorCodigoIgnoraMayusculas() {
        Optional<TipoDocumento> dni = catalogoService.tipoDocumentoPorCodigo("dni");
        assertTrue(dni.isPresent());
        assertEquals("DNI", dni.get().codigo());
        assertEquals("^[0-9]{8}$", dni.get().patron());
    }

    @Test
    void tipoDocumentoInexistenteDevuelveVacio() {
        assertTrue(catalogoService.tipoDocumentoPorCodigo("XYZ").isEmpty());
        assertTrue(catalogoService.tipoDocumentoPorCodigo(null).isEmpty());
    }

    @Test
    void patronDNIValidaOchoDigitos() {
        TipoDocumento dni = catalogoService.tipoDocumentoPorCodigo("DNI").orElseThrow();
        assertTrue("12345678".matches(dni.patron()));
        assertFalse("1234567".matches(dni.patron()));
        assertFalse("12345678A".matches(dni.patron()));
    }

    @Test
    void cargaEntidadesFinancieras() {
        EntidadesFinancieras ef = catalogoService.obtenerEntidadesFinancieras();
        assertNotNull(ef);
        assertEquals(8, ef.billeteras().size(), "Debe cargar 8 billeteras");
        assertEquals(19, ef.bancos().size(), "Debe cargar 19 bancos");
        assertEquals(14, ef.cajas().size(), "Debe cargar 14 cajas");

        assertTrue(ef.billeteras().contains("Yape"));
        assertTrue(ef.billeteras().contains("Plin"));
        assertTrue(ef.billeteras().contains("Agora PAY"));

        assertTrue(ef.bancos().contains("BCP"));
        assertTrue(ef.bancos().contains("BBVA"));
        assertTrue(ef.bancos().contains("Interbank"));

        assertTrue(ef.cajas().contains("Caja Arequipa"));
        assertTrue(ef.cajas().contains("Caja Huancayo"));
        assertTrue(ef.cajas().contains("Caja Cusco"));
    }
}
