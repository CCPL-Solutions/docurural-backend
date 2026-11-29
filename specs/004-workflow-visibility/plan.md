# Implementation Plan: Visibilidad de documentos según el estado del flujo (HU-42)

**Branch**: `feature/hu-42` (directorio de spec: `004-workflow-visibility`) | **Date**: 2026-11-28 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/004-workflow-visibility/spec.md`

## Summary

Centralizar en un `record DocumentViewer` la regla de visibilidad (sensibilidad de HU-29 + estado
del flujo) y traducirla a una única `DocumentSpecifications.visibleTo(viewer)`. Un
`DocumentViewerResolver` arma el viewer en cada solicitud con el id y rol del JWT y, para EDITOR,
`UserService.isActiveApprover` (HU-32, leído de la base). El listado/búsqueda, el dashboard y el
acceso directo (ficha, `view`, `download`) aplican esa regla; el acceso directo rechazado por estado
responde 403 y registra `ACCESS_DENIED` con `workflow_status`. Listado y búsqueda añaden el filtro
`workflowStatus` y el campo `workflowStatus` en cada fila; las opciones del panel exponen los
estados visibles por rol. El dashboard deja de usar `DocumentRepository` y consulta
`DocumentQueryService`. La migración `V6` devuelve a `NOT_REQUIRED` los documentos que V5 dejó en
`APPROVED` (D-08 v1.1).

## Technical Context

**Language/Version**: Java 17

**Primary Dependencies**: Spring Boot 3.5.x, Spring Data JPA (`JpaSpecificationExecutor`), Spring Security (`SecurityContextHolder`, `@PreAuthorize`), MapStruct, Lombok, Flyway

**Storage**: PostgreSQL; nueva migración de datos `V6__reset_migrated_documents_to_not_required.sql`; sin cambios de esquema

**Testing**: JUnit 5 + Mockito (`MockitoExtension`, `@Spy` del `DocumentMapper` real), `@WebMvcTest`; `TestFixtures`

**Target Platform**: Servicio web REST (JVM, AWS)

**Project Type**: web-service (etiquetas de color y panel de filtros son del cliente web)

**Performance Goals**: búsqueda con filtro de estado < 3 s con 10.000 documentos (RF-03); índices existentes `idx_documents_workflow_status` y `idx_documents_uploaded_by` (R7); a lo sumo un SQL extra por solicitud (`isActiveApprover`, solo EDITOR)

**Constraints**: JaCoCo ≥80% líneas / ≥65% ramas; V1–V5 inmutables; `GlobalExceptionHandler` intacto (R4); HU-29 prevalece (FR-005); sin endpoints nuevos

**Scale/Scope**: ~10.000 documentos; 2 clases nuevas de producción + 2 DTO internos, ~10 modificadas, 1 migración, 1 clave i18n

Sin `NEEDS CLARIFICATION` pendientes (ver [research.md](research.md)).

## Constitution Check

*GATE: pasa antes de Phase 0; re-evaluado tras Phase 1.*

| Principio | Estado | Evidencia |
|-----------|--------|-----------|
| I. Módulos por feature | ✅ (mejora) | `document` consulta `user` por `UserService.isActiveApprover` (sin ciclo: `user` no depende de `document`). `DashboardServiceImpl` deja de inyectar `DocumentRepository` y usa `DocumentQueryService`: **se cierra la mitad `dashboard` de D-4** (R5). La mitad `CategoryRepository`/`UserRepository` en `DocumentSearchServiceImpl` no crece y queda fuera de alcance. |
| II. DI e inmutabilidad | ✅ | Colaboradores por constructor y como interfaz (`UserService`, `DocumentQueryService`). `DocumentViewer`, `DocumentSearchFiltersDto` y `DocumentPageRequestDto` son `record`. |
| III. Simplicidad / fail fast | ✅ (mejora) | `search` pasa de 12 parámetros + flag `actorIsAdmin` a 3 (R3); `getFilterOptions(boolean)` pierde el flag. `parse` retorna `Optional`. `DocumentViewerResolver` lanza `IllegalStateException` sin principal. |
| IV. Contrato de pruebas | ✅ | Nuevas `DocumentViewerTest` y `DocumentViewerResolverTest`; se amplían `DocumentAccessValidatorTest`, `DocumentSearchServiceTest`, `DocumentQueryServiceTest`, `DashboardServiceTest`, `DocumentMapperTest`, `DocumentControllerWebMvcTest`. Fixtures nuevos en `TestFixtures` (`documentInReview`, `documentActive` con sensibilidad ya existe). |
| V. Cobertura | ✅ | La regla se prueba con la matriz completa en `DocumentViewerTest`; las lambdas de `DocumentSpecifications` siguen sin prueba directa como hoy (no hay pruebas de integración). Sin nuevas exclusiones. |
| VI. Migraciones inmutables | ✅ | V6 nueva e idempotente; V5 intacta. Condición: desplegarse antes de HU-37 (R6). |
| VII. Borrado lógico | ✅ | `isActive()` se mantiene en toda consulta; eliminados siguen en 404. |
| VIII. Errores / i18n / auditoría | ✅ | Reutiliza `BusinessErrorCode.FORBIDDEN`/`INVALID_ARGUMENT`; clave nueva `document.search.workflow-status.invalid`; `ACCESS_DENIED` por `ActivityLogService.record` (REQUIRES_NEW intacto). Sin tocar `GlobalExceptionHandler`. |
| IX. Seguridad | ✅ | Reglas de rol intactas; el filtrado se aplica en servicio, no en el cliente (FR-003). `can_approve` no se lee del JWT. Ningún `RequestDto` nuevo (los DTO nuevos son internos, sin sufijo `RequestDto`). |

**Post-diseño**: sin cambios respecto a la tabla.

## Project Structure

### Documentation (this feature)

```text
specs/004-workflow-visibility/
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
├── contracts/
│   └── documents-api.md
├── checklists/requirements.md
└── tasks.md             # /speckit-tasks (no lo crea este comando)
```

### Source Code (repository root)

```text
src/main/
├── java/co/edu/docurural/
│   ├── document/
│   │   ├── enums/DocumentWorkflowStatus.java          # + OFFICIAL, isOfficial(), parse(String)
│   │   ├── repository/DocumentSpecifications.java     # + visibleTo(viewer), workflowStatusEquals(status)
│   │   ├── dto/DocumentSummaryResponseDto.java        # + workflowStatus
│   │   ├── dto/ActiveFiltersResponseDto.java          # + workflowStatus
│   │   ├── dto/FilterOptionsResponseDto.java          # + workflowStatuses
│   │   ├── dto/DocumentSearchFiltersDto.java          # NUEVO (interno)
│   │   ├── dto/DocumentPageRequestDto.java            # NUEVO (interno)
│   │   ├── mapper/DocumentMapper.java                 # toSummary mapea workflowStatus
│   │   ├── controller/DocumentController.java         # param workflowStatus; arma los dos DTO; sin isAdmin para search/filter-options
│   │   └── service/
│   │       ├── DocumentViewer.java                    # NUEVO: record con la regla
│   │       ├── DocumentViewerResolver.java            # NUEVO: SecurityContext + UserService
│   │       ├── DocumentAccessValidator.java           # + chequeo por estado tras el de sensibilidad
│   │       ├── DocumentSearchService(.java|Impl.java) # nueva firma, visibleTo, filtro y opciones de estado
│   │       └── DocumentQueryService(.java|Impl.java)  # + countVisible, countVisibleUploadedSince, countVisibleByCategory, findRecentVisible
│   └── dashboard/service/DashboardServiceImpl.java    # DocumentRepository → DocumentQueryService
└── resources/
    ├── db/migration/V6__reset_migrated_documents_to_not_required.sql
    └── messages.properties                             # + document.search.workflow-status.invalid

src/test/java/co/edu/docurural/
├── support/TestFixtures.java                           # + documentInReview(...), principal helpers si faltan
├── document/service/{DocumentViewerTest,DocumentViewerResolverTest}.java  # NUEVAS
├── document/{service,mapper,controller}/               # pruebas ampliadas
└── dashboard/service/DashboardServiceTest.java         # reescrita sobre DocumentQueryService

CHANGELOG.md, CLAUDE.md, docs/{api-rest,seguridad,modelo-datos}.md     # alineación
.specify/memory/constitution.md                          # D-4: anotar que la parte dashboard quedó corregida (PATCH)
```

**Structure Decision**: proyecto único Spring Boot existente. Todo vive en el módulo `document`
(reparto CQRS: lectura en `DocumentQueryService` y `DocumentSearchService`, acceso en
`DocumentAccessValidator`); `dashboard` pasa a consumir la interfaz de `document`. No se crean
paquetes nuevos.

## Complexity Tracking

| Desviación | Por qué | Alternativa más simple descartada |
|------------|---------|-----------------------------------|
| Refactor de la firma de `DocumentSearchService.search` / `getFilterOptions` (fuera del enunciado literal) | Añadir `workflowStatus` como parámetro 13 agravaría el incumplimiento del Principio III, y el flag `actorIsAdmin` queda obsoleto con el viewer. Cambia la llamada del controlador y las pruebas existentes. **Registrar en la descripción del PR.** | Añadir el parámetro 13 y mantener el flag. |
| `DocumentQueryServiceImpl` pasa de 4 a 5 colaboradores (`+ DocumentViewerResolver`) | El dashboard necesita conteos visibles y la lectura es responsabilidad de `DocumentQueryService` (CQRS). | Un servicio nuevo `DocumentStatsService`: una sexta interfaz CQRS para cuatro métodos de lectura. |
| Distribución del dashboard con un `COUNT` por categoría (~8) en lugar de un `GROUP BY` | Mantiene el predicado único sin código de repositorio sin pruebas (R5). | Fragmento Criteria con `GROUP BY`. |
| La enmienda PATCH de la constitución (D-4 parcialmente corregida) | La revisión de cumplimiento exige reflejar el estado real de las desviaciones registradas. | No actualizarla: dejaría D-4 describiendo código que ya no existe. |
