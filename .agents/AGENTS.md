# Directrices y Gobierno de Arquitectura para Agentes (OZAR-BACKEND)

> **MANDATO OBLIGATORIO PARA CUALQUIER AGENTE O PLANIFICADOR**:
> Antes de diseñar un plan o ejecutar cualquier tarea, es mandatorio verificar que la solución respete la integridad arquitectónica del sistema y **NO** sea un parche rápido para silenciar un error.

---

## 1. Principio Fundamental: Integridad Arquitectónica vs. Parche Rápido (*No Quick-Fix*)

1. **Prohibición de Parches que Degeneren Tipos:**
   - **PROHIBIDO** relajar tipos estrictos (`Enum`, `UUID`, DTOs tipados) a `String` o `Object` en Controllers o Services solo para admitir un valor anómalo o silenciar un `MethodArgumentTypeMismatchException`.
   - Si un parámetro no pertenece a un Enum contable/transaccional (ejemplo: `SIN_TARIFA` no es un `EstadoPagoEnum`), **NO** se debe forzar el Enum ni convertir el endpoint a `String`. Se debe modelar la dimensión adecuada (ejemplo: `Boolean sinTarifa`).

2. **Separación Limpia de Conceptos (Domain-Driven Design):**
   - **Estados Contables / Transaccionales:** Representan balances financieros auditables (`PENDIENTE`, `PARCIAL`, `COMPLETADO`, `EXONERADO`).
   - **Condiciones Operativas / Reglas de Negocio:** Representan flags o estados de configuración (ej. presencia de tarifas, vigencia, origen). Deben viajar como filtros independientes en la API.

3. **Contratos API y Documentación (OpenAPI / Swagger):**
   - Los endpoints deben ser explícitos y autodescriptivos.
   - Cada parámetro de consulta o cuerpo debe reflejar su tipo y restricción real.

---

## 2. Checklist Obligatorio de Arquitectura en Cada Tarea

Antes de dar por completado un plan o código, el agente debe verificar los siguientes 5 puntos:

- [ ] **1. Respeto al Modelo de Dominio:** ¿Los campos y estados reflejan la realidad contable y operativa, o se están mezclando conceptos diferentes en un solo campo?
- [ ] **2. Type-Safety de Extremo a Extremo:** ¿Se mantuvieron los Enums, Records y validaciones `@Valid` sin recurrir a tipos comodín?
- [ ] **3. Coherencia en Capas:**
  - `Controller`: Valida tipos HTTP, ownership (`TenantOwnershipGuard`) y mapea al servicio.
  - `Service`: Lógica pura de negocio y orquestación transaccional (`@Transactional`).
  - `Repository`: Consultas JPQL / SQL nativo optimizadas e indexadas, sin condiciones mágicas o forzadas.
- [ ] **4. Impacto en Contratos Frontend:** ¿El cambio respeta la interfaz TypeScript y el servicio Axios sin requerir hacks en el cliente?
- [ ] **5. Pruebas Automatizadas:** ¿Se verificó con tests unitarios e integración que demuestren el comportamiento correcto de los contratos?

---

## 3. Reglas Estrictas de Modificación

1. **Cero Suposiciones:** Si una anomalía proviene de una discrepancia entre frontend y backend, identificar la fuente de verdad (el backend) y corregir la causa raíz en el diseño, no con un `fallback` parcheado.
2. **Minimalismo y Necesidad:** Prohibido el código supletorio o código con fallbacks innecesarios. Implementar únicamente lo que el diseño y el requerimiento exigen.
