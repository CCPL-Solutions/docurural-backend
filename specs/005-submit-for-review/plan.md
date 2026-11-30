# Implementation Plan: Envío de documento a revisión (HU-35)

**Branch**: `feature/hu-35` (directorio de spec: `005-submit-for-review`) | **Date**: 2026-11-29 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/005-submit-for-review/spec.md`

## Summary

Nuevo endpoint `POST /api/documents/{id}/submit` que pasa un documento de Borrador a En revisión.
La transición vive en una interfaz nueva, `DocumentWorkflowService`, que también alojará approve,
return y archive (HU-37 a HU-39). Esto obliga a una enmienda MINOR de la constitución (R1). El
servicio bloquea la fila del documento (`PESSIMISTIC_WRITE`) y aplica la regla de acceso única de
HU-42. Después exige que el actor sea ADMIN o el autor, y ejecuta `Document.submitForReview()`:
`DRAFT → IN_REVIEW` y ciclo + 1, o un 409 si el estado no es `DRAFT`. En la misma transacción
inserta un evento `SUBMITTED` en la tabla nueva `document_approval_events` (`V7`), y registra
`SUBMIT_DOC` en la bitácora. La ficha añade `submittedAt`, que solo va informado si el documento
está En revisión.

## Technical Context

**Language/Version**: Java 17

**Primary Dependencies**: Spring Boot 3.5.x, Spring Data JPA (`@Lock(PESSIMISTIC_WRITE)`), Spring Security (`@PreAuthorize`), Bean Validation, MapStruct, Lombok, Flyway

**Storage**: PostgreSQL; migración nueva `V7__create_document_approval_events.sql` (tabla nueva, sin cambios en `documents` ni `activity_log`)

**Testing**: JUnit 5 + Mockito (`MockitoExtension`, `@Spy` del `DocumentMapper` real), `@WebMvcTest`; `TestFixtures` (`documentDraft/InReview/Approved/Archived`, `viewerAdmin/Editor/Approver/Reader`)

**Target Platform**: Servicio web REST (JVM, AWS)

**Project Type**: web-service (botón, ventana de confirmación y ocultamiento del botón: cliente web)

**Performance Goals**: operación puntual; a lo sumo 1 `SELECT … FOR UPDATE` + 1 `INSERT` + 1 `UPDATE` por envío; la ficha añade 1 consulta indexada solo para documentos `IN_REVIEW`

**Constraints**: JaCoCo ≥80% líneas / ≥65% ramas; V1–V6 inmutables; `GlobalExceptionHandler` intacto; HU-29 prevalece; no añadir bloqueos de edición por estado (HU-40, aclaración Q2); no desplegar a producción antes de HU-37, HU-38 y HU-40

**Scale/Scope**: ~10.000 documentos; 6 clases nuevas de producción (interfaz + impl, entidad, enum, repositorio, 2 DTO), ~6 modificadas, 1 migración, 3 claves i18n

No queda ningún `NEEDS CLARIFICATION` pendiente (ver [research.md](research.md)).

## Constitution Check

*GATE: pasa antes de Phase 0; re-evaluado tras Phase 1.*

| Principio | Estado | Evidencia |
|-----------|--------|-----------|
| I. Módulos por feature | ✅ | Todo en `document`. El evento guarda `userId` como `Long`, sin `@ManyToOne User` ni `UserRepository` (R5). La identidad del actor sale de `DocumentViewerResolver` (R4). D-4 no crece. |
| II. DI e inmutabilidad | ✅ | `DocumentWorkflowServiceImpl` usa `@RequiredArgsConstructor` y colaboradores `final` declarados como interfaz o componente. `SubmitDocumentRequestDto` y `SubmitDocumentResponseDto` son `record`. |
| III. Simplicidad / fail fast | ✅ | `submitForReview(Long id, SubmitDocumentRequestDto request, AuditContext audit)` recibe 3 parámetros. Las precondiciones van al inicio, en orden fijo (R3). La regla de estado está en un método de dominio. No hay flags booleanos. |
| IV. Contrato de pruebas | ✅ | `DocumentWorkflowServiceTest` nueva (Mockito y `@Spy` del mapper). Se amplían `DocumentQueryServiceTest`, `DocumentMapperTest` y `DocumentControllerWebMvcTest` (`@MockitoBean DocumentWorkflowService`). Se añade el fixture `approvalEventSubmitted(...)` a `TestFixtures` si hace falta. |
| V. Cobertura | ✅ | Sin exclusiones nuevas. Entidad, enum y DTO ya están excluidos por patrón. `Document.submitForReview` se ejercita desde la prueba del servicio con entidades reales. |
| VI. Migraciones inmutables | ✅ | `V7` es nueva e idempotente (`IF NOT EXISTS`). V1–V6 no se tocan. El repositorio usa solo métodos derivados, sin `@Query`. |
| VII. Borrado lógico | ✅ | Solo se envían documentos `ACTIVE` (404 en otro caso). Los eventos nunca se borran. |
| VIII. Errores / i18n / auditoría | ✅ | 403 con `BusinessRuleException(FORBIDDEN)`, 409 con `ConflictException` (ya mapeada) y 404 con `ResourceNotFoundException`. Tres claves nuevas. `SUBMIT_DOC` se registra con `ActivityLogService` (REQUIRES_NEW intacto). El método mutador recibe `AuditContext` como último parámetro. |
| IX. Seguridad | ✅ | `@PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')")` y la regla de acceso de HU-42 en el servicio. `SubmitDocumentRequestDto.note` lleva `@Nullable @Size(max = 500)` y el controlador `@Valid`. La nota no se escribe en logs. Se devuelve un `record`, nunca la entidad. |
| Restricción técnica "CQRS en `document`" | ⚠️ → ✅ con enmienda | Una sexta interfaz, `DocumentWorkflowService`, amplía la lista de cinco. Requiere una **enmienda MINOR 1.0.1 → 1.1.0** en un commit que solo toque `.specify/memory/constitution.md`, antes del código (R1, decisión del responsable). |

**Post-diseño**: sin cambios respecto a la tabla. La puerta se cumple condicionada a la enmienda,
que es la primera tarea.

## Project Structure

### Documentation (this feature)

```text
specs/005-submit-for-review/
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
│   ├── activitylog/enums/ActivityAction.java                 # + SUBMIT_DOC
│   └── document/
│       ├── entity/Document.java                              # + submitForReview(String notDraftMessage)
│       ├── entity/DocumentApprovalEvent.java                 # NUEVA (solo adición)
│       ├── enums/DocumentApprovalEventType.java              # NUEVO
│       ├── repository/DocumentRepository.java                # + findForUpdateByIdAndStatus (@Lock PESSIMISTIC_WRITE)
│       ├── repository/DocumentApprovalEventRepository.java   # NUEVO
│       ├── dto/SubmitDocumentRequestDto.java                 # NUEVO
│       ├── dto/SubmitDocumentResponseDto.java                # NUEVO
│       ├── dto/DocumentDetailResponseDto.java                # + submittedAt
│       ├── mapper/DocumentMapper.java                        # toDetailResponse(document, submittedAt); toSubmitResponse(...)
│       ├── controller/DocumentController.java                # + POST /{id}/submit
│       └── service/
│           ├── DocumentWorkflowService.java                  # NUEVA interfaz
│           ├── DocumentWorkflowServiceImpl.java              # NUEVA
│           └── DocumentQueryServiceImpl.java                 # submittedAt en findDetailById
└── resources/
    ├── db/migration/V7__create_document_approval_events.sql
    └── messages.properties                                   # + 3 claves

src/test/java/co/edu/docurural/
├── support/TestFixtures.java                                 # + approvalEventSubmitted(...) si hace falta
├── document/service/DocumentWorkflowServiceTest.java         # NUEVA
└── document/{service/DocumentQueryServiceTest,mapper/DocumentMapperTest,controller/DocumentControllerWebMvcTest}.java  # ampliadas

.specify/memory/constitution.md                               # enmienda MINOR 1.1.0 (commit propio, primero)
CHANGELOG.md, CLAUDE.md, docs/{api-rest,modelo-datos,seguridad}.md   # alineación
```

**Structure Decision**: es el mismo proyecto Spring Boot y todo cae en el módulo `document`. La
interfaz `DocumentWorkflowService` se suma al reparto CQRS como responsable de las transiciones
del flujo de aprobación. `DocumentQueryService` sigue a cargo de la lectura (la ficha).

### Colaboradores de `DocumentWorkflowServiceImpl`

`DocumentRepository`, `DocumentApprovalEventRepository`, `DocumentAccessValidator`,
`DocumentViewerResolver`, `ActivityLogService`, `MessageResolver` y `DocumentMapper` (7). Todos son
del módulo, salvo la bitácora y los mensajes, que son transversales.

## Complexity Tracking

| Desviación | Por qué | Alternativa más simple descartada |
|------------|---------|-----------------------------------|
| Sexta interfaz CQRS, `DocumentWorkflowService`, con enmienda MINOR de la constitución | `DocumentCommandServiceImpl` ya tiene 11 colaboradores, y HU-37, HU-38 y HU-39 añadirán tres transiciones más con precondiciones propias (bloqueo, estado de origen, eventos). Decisión del responsable del proyecto. **Registrar en la descripción del PR.** | Añadir `submitForReview` a `DocumentCommandService` (13 colaboradores, en aumento). |
| Bloqueo pesimista (`SELECT … FOR UPDATE`) | FR-005 exige que solo un envío concurrente gane. La regla de estado queda en el dominio y se prueba en unitarias (R2). | Un `UPDATE` condicional con `@Modifying` deja la regla en SQL sin pruebas. `@Version` exige una columna más y traducir una excepción nueva sin tocar el handler. |
| `DocumentQueryServiceImpl` suma `DocumentApprovalEventRepository` como colaborador | La ficha necesita la fecha del envío en curso (FR-013, aclaración Q3). Es del mismo módulo. | Una columna `submitted_at` en `documents` duplicaría el dato del evento. |
