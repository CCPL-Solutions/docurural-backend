# Implementation Plan: Indicador "puede aprobar" en la ficha del documento

**Branch**: `feature/hu-37-38-can-approve` (directorio de spec: `008-can-approve-indicator`) | **Date**: 2026-12-03 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/008-can-approve-indicator/spec.md`

## Summary

`GET /api/documents/{id}` añade el campo `canApprove` (boolean, siempre presente), que dice si el
usuario autenticado puede aprobar o devolver el documento en ese momento. Así el cliente puede
cumplir el criterio 1 de HU-37 y de HU-38 sin un endpoint `/me` y sin llevar el permiso en el JWT.

La regla no se copia. Pasa a vivir en el record `DocumentViewer` como predicado puro,
`canResolveReviewOf(Document)`, construido con las mismas piezas que ya usan las transiciones:

- `canSeeSensitivity`, que ya existe;
- `activeApprover`, leído de la base en cada solicitud;
- `isAuthorOf(Document)`, nuevo, que pasa a usar también `assertCanResolveReview`;
- `Document.isInReview()`, nuevo, que pasa a usar la guarda de `approve()` y `returnToAuthor()`.

`DocumentQueryServiceImpl.findDetailById` lo calcula después del control de acceso y lo pasa al
mapper. Una prueba de coherencia comprueba que el indicador es verdadero si y solo si aprobar y
devolver tienen éxito, para toda la matriz de visores y documentos (R4).

No hay migraciones, endpoints nuevos ni cambios en aprobar o devolver.

## Technical Context

**Language/Version**: Java 17

**Primary Dependencies**: Spring Boot 3.5.x, Spring Data JPA, Spring Security, MapStruct, Lombok, springdoc (`@Schema`)

**Storage**: PostgreSQL; **sin cambios de esquema**. Se leen `documents.workflow_status`, `sensitivity_level`, `uploaded_by` y `users.can_approve`/`status`/`role` (vía `UserService.isActiveApprover`).

**Testing**: JUnit 5 + Mockito (`@Spy` del `DocumentMapper` real), `@WebMvcTest`; `TestFixtures` (`documentInReview/Draft/Approved/Archived`, `documentActive(..., SensitivityLevel)`, `viewerAdmin/Editor/Approver/AdminApprover/Reader`)

**Target Platform**: Servicio web REST (JVM, AWS)

**Project Type**: web-service. Mostrar u ocultar los botones queda del lado del cliente web.

**Performance Goals**: la ficha añade como mucho una consulta `exists` por clave primaria para ADMIN/EDITOR (segunda resolución del visor, R2); READER sin consultas adicionales.

**Constraints**: JaCoCo ≥80 % de líneas y ≥65 % de ramas; migraciones inmutables; `GlobalExceptionHandler` y `BusinessErrorCode` sin cambios; HU-29/HU-42 sin cambios; `approve` y `return` sin cambios observables; listado, búsqueda y dashboard sin cambios.

**Scale/Scope**: 0 clases nuevas de producción, unas 6 modificadas (`Document`, `DocumentViewer`, `DocumentWorkflowServiceImpl`, `DocumentQueryServiceImpl`, `DocumentDetailResponseDto`, `DocumentMapper`), 0 claves i18n, 0 migraciones.

No queda ningún `NEEDS CLARIFICATION` (ver [research.md](research.md)).

## Constitution Check

*GATE: pasa antes de Phase 0; re-evaluado tras Phase 1.*

| Principio | Estado | Evidencia |
|-----------|--------|-----------|
| I. Módulos por feature | ✅ | Todo queda en `document`. El permiso llega por el `DocumentViewerResolver` existente (vía `UserService`); D-4 no crece. |
| II. DI e inmutabilidad | ✅ | `DocumentQueryServiceImpl` no gana colaboradores (ya inyecta `DocumentViewerResolver`). El DTO sigue siendo `record`. |
| III. Simplicidad / fail fast | ✅ | Predicado puro de un parámetro. El mapper recibe 3 parámetros; el `boolean` es un dato copiado, no un flag que bifurque. Las piezas de la regla se extraen una sola vez y las usan tanto las transiciones como el indicador (DRY, FR-004). |
| IV. Contrato de pruebas | ✅ | Se amplían `DocumentViewerTest` (tabla de verdad), `DocumentQueryServiceTest` (matriz de SC-001 y sin bitácora), `DocumentWorkflowServiceTest` (coherencia R4 y regresión), `DocumentMapperTest` y `DocumentControllerWebMvcTest` (campo serializado). Fixtures existentes. |
| V. Cobertura | ✅ | Sin exclusiones nuevas; el código nuevo está en `service` y `entity` (este último excluido) y se prueba igual. |
| VI. Migraciones inmutables | ✅ | Sin migraciones ni `@Query` nuevas. |
| VII. Borrado lógico | ✅ | La ficha solo carga documentos `ACTIVE`; sin cambios. |
| VIII. Errores / i18n / auditoría | ✅ | Ningún error ni mensaje nuevo. El indicador no registra en la bitácora; `ACCESS_DENIED` sigue en `DocumentAccessValidator`, antes del cálculo. Sin `AuditContext` nuevo: no muta estado. |
| IX. Seguridad | ✅ | Autorización del endpoint sin cambios. El permiso se lee de la base, no del JWT. El cálculo ocurre solo tras superar el control de acceso, así que no revela nada de documentos no visibles. |
| Restricción "CQRS en `document`" | ✅ | Lectura en `DocumentQueryService`; no depende de `DocumentWorkflowService` (R1). |

**Post-diseño**: sin cambios.

## Project Structure

### Documentation (this feature)

```text
specs/008-can-approve-indicator/
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
├── contracts/
│   └── documents-api.md
├── checklists/requirements.md
└── tasks.md             # /speckit-tasks
```

### Source Code (repository root)

```text
src/main/java/co/edu/docurural/document/
├── entity/Document.java                          # + isInReview(); approve/returnToAuthor usan !isInReview()
├── dto/DocumentDetailResponseDto.java            # + boolean canApprove (requiredMode REQUIRED)
├── mapper/DocumentMapper.java                    # toDetailResponse(document, submittedAt, canApprove)
└── service/
    ├── DocumentViewer.java                       # + isAuthorOf(Document), + canResolveReviewOf(Document)
    ├── DocumentWorkflowServiceImpl.java          # assertCanResolveReview usa viewer.isAuthorOf(document)
    └── DocumentQueryServiceImpl.java             # findDetailById calcula canApprove tras validateAccess

src/test/java/co/edu/docurural/document/
├── service/{DocumentViewerTest,DocumentQueryServiceTest,DocumentWorkflowServiceTest}.java   # ampliadas
├── mapper/DocumentMapperTest.java                                                           # ampliada
└── controller/DocumentControllerWebMvcTest.java                                             # ampliada

CHANGELOG.md ([1.2.0] Added), docs/api-rest.md (ficha), CLAUDE.md (regla compartida)   # alineación
```

**Structure Decision**: mismo proyecto Spring Boot; todo cae en el módulo `document`.

### Flujo de la ficha

```text
findDetailById(id, audit):
  document ← findByIdAndStatus(id, ACTIVE)                       → 404 (sin cambios)
  documentAccessValidator.validateAccess(document, audit)        → 403 + ACCESS_DENIED (sin cambios)
  canApprove ← documentViewerResolver.current().canResolveReviewOf(document)   # puro, sin bitácora
  return mapper.toDetailResponse(document, currentSubmissionDate(document), canApprove)
```

### Piezas compartidas con aprobar y devolver

```text
approve / returnToAuthor:                 canResolveReviewOf(document):
  validateAccess → canSeeSensitivity  ←──→  canSeeSensitivity(level)
  assertCanResolveReview:
    activeApprover                    ←──→  activeApprover
    isAuthorOf(document)              ←──→  !isAuthorOf(document)
  document.approve/returnToAuthor:
    !isInReview() → 409               ←──→  document.isInReview()
```

## Complexity Tracking

Sin desviaciones que justificar.
