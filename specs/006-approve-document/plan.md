# Implementation Plan: Aprobación de documento — visto bueno digital (HU-37)

**Branch**: `feature/hu-37` (directorio de spec: `006-approve-document`) | **Date**: 2026-12-02 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/006-approve-document/spec.md`

## Summary

Nuevo endpoint `POST /api/documents/{id}/approve` que pasa un documento de En revisión a Aprobado y
registra el visto bueno. La transición se añade a `DocumentWorkflowService` (creada en HU-35) con
el mismo esquema que el envío. Primero bloquea la fila (`findForUpdateByIdAndStatus`). Luego aplica
la regla de acceso única de HU-42, exige un aprobador activo (`DocumentViewer.activeApprover`, leído
de la base en cada solicitud) y prohíbe la autoaprobación. Por último ejecuta `Document.approve()`:
`IN_REVIEW → APPROVED`, o 409 si el estado es otro. En la misma transacción inserta un evento
`APPROVED` con el ciclo vigente, el comentario y la huella SHA-256 almacenada, y registra
`APPROVE_DOC` en la bitácora. El único cambio fuera del módulo de flujo es que
`DocumentViewerResolver` también consulta el permiso de aprobar del ADMIN (R2). No hay migraciones.

## Technical Context

**Language/Version**: Java 17

**Primary Dependencies**: Spring Boot 3.5.x, Spring Data JPA (`@Lock(PESSIMISTIC_WRITE)` ya existente), Spring Security (`@PreAuthorize`), Bean Validation, MapStruct, Lombok

**Storage**: PostgreSQL; **sin migraciones** (usa `documents.workflow_status`, `documents.file_hash`, `users.can_approve` y `document_approval_events`, ya existentes)

**Testing**: JUnit 5 + Mockito (`MockitoExtension`, `@Spy` del `DocumentMapper` real), `@WebMvcTest`; `TestFixtures` (`documentInReview/Draft/Approved/Archived`, `viewerAdmin/Editor/Approver/Reader`, `userApprover`)

**Target Platform**: Servicio web REST (JVM, AWS)

**Project Type**: web-service (botón "Aprobar", condiciones de visibilidad y ventana de confirmación: cliente web)

**Performance Goals**: operación puntual: 1 `SELECT … FOR UPDATE` + 1 `exists` de permiso + 1 `INSERT` + 1 `UPDATE`; las solicitudes de un ADMIN que pasan por el visor suman 1 `exists` por PK

**Constraints**: JaCoCo ≥80% líneas / ≥65% ramas; migraciones V1–V7 inmutables; `GlobalExceptionHandler` y `BusinessErrorCode` intactos; HU-29 prevalece; no añadir bloqueos de edición por estado (HU-40); no desplegar a producción antes de HU-38 y HU-40

**Scale/Scope**: ~10.000 documentos; 3 clases nuevas de producción (3 DTO), ~7 modificadas, 6 claves i18n, 0 migraciones

No queda ningún `NEEDS CLARIFICATION` pendiente (ver [research.md](research.md)).

## Constitution Check

*GATE: pasa antes de Phase 0; re-evaluado tras Phase 1.*

| Principio | Estado | Evidencia |
|-----------|--------|-----------|
| I. Módulos por feature | ✅ | Todo en `document`. El permiso se lee con `UserService.isActiveApprover` a través del `DocumentViewerResolver` existente; no se inyecta ningún repositorio de `user`. D-4 no crece. |
| II. DI e inmutabilidad | ✅ | `DocumentWorkflowServiceImpl` conserva sus 7 colaboradores `final` (no se añade ninguno). `ApproveDocumentRequestDto` y `ApproveDocumentResponseDto` son `record`. |
| III. Simplicidad / fail fast | ✅ | `approve(Long id, ApproveDocumentRequestDto request, AuditContext audit)` recibe 3 parámetros. Las precondiciones van al inicio, en orden fijo (R3). La regla de estado está en el método de dominio `Document.approve`. Sin flags booleanos. El helper de normalización se comparte entre nota y comentario (DRY). |
| IV. Contrato de pruebas | ✅ | Se amplían `DocumentWorkflowServiceTest`, `DocumentViewerResolverTest`, `DocumentMapperTest` y `DocumentControllerWebMvcTest`. Se añaden fixtures a `TestFixtures` si hacen falta (`approveDocumentRequest(comment)`). |
| V. Cobertura | ✅ | Sin exclusiones nuevas. |
| VI. Migraciones inmutables | ✅ | No hay migraciones. No se añade `@Query`. |
| VII. Borrado lógico | ✅ | Solo se aprueban documentos `ACTIVE` (404 en otro caso). Los eventos nunca se borran. |
| VIII. Errores / i18n / auditoría | ✅ | 403 con `BusinessRuleException(FORBIDDEN)`, 409 con `ConflictException`, 404 con `ResourceNotFoundException`, todas ya mapeadas. Seis claves nuevas. `APPROVE_DOC` va por `ActivityLogService` (REQUIRES_NEW intacto). El método mutador recibe `AuditContext` como último parámetro. |
| IX. Seguridad | ✅ | `@PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')")` más la regla de acceso y el permiso en el servicio (criterio 8). `comment` lleva `@Nullable @Size(max = 1000)` y el controlador `@Valid`. El comentario no se escribe en logs. Se devuelve un `record`. |
| Restricción "CQRS en `document`" | ✅ | La transición va en `DocumentWorkflowService`, como ya prevé la constitución 1.1.0. Sin enmienda. |

**Post-diseño**: sin cambios respecto a la tabla.

## Project Structure

### Documentation (this feature)

```text
specs/006-approve-document/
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
│   ├── activitylog/enums/ActivityAction.java                 # + APPROVE_DOC
│   └── document/
│       ├── entity/Document.java                              # + approve(String alreadyProcessedMessage)
│       ├── dto/ApproveDocumentRequestDto.java                # NUEVO
│       ├── dto/ApproveDocumentResponseDto.java               # NUEVO
│       ├── dto/ApproveResponseTextsDto.java                  # NUEVO (textos resueltos para el mapper; máx. 3 parámetros)
│       ├── mapper/DocumentMapper.java                        # + toApproveResponse(document, event, ...)
│       ├── controller/DocumentController.java                # + POST /{id}/approve
│       └── service/
│           ├── DocumentWorkflowService.java                  # + approve(...)
│           ├── DocumentWorkflowServiceImpl.java              # + approve, assertCanApprove, normalizeOptionalText
│           └── DocumentViewerResolver.java                   # consulta isActiveApprover para todo rol ≠ READER
└── resources/messages.properties                             # + 6 claves

src/test/java/co/edu/docurural/
├── support/TestFixtures.java                                 # + approveDocumentRequest(comment) si hace falta
└── document/{service/DocumentWorkflowServiceTest,service/DocumentViewerResolverTest,
              mapper/DocumentMapperTest,controller/DocumentControllerWebMvcTest}.java  # ampliadas

CHANGELOG.md, CLAUDE.md, docs/{api-rest,seguridad}.md          # alineación
```

**Structure Decision**: es el mismo proyecto Spring Boot y todo cae en el módulo `document`. La
aprobación es la segunda transición de `DocumentWorkflowService`, detrás del envío.

### Firma de la transición en el servicio

```text
approve(id, request, audit):
  actorId  ← audit.requireActorUserId()
  document ← findForUpdateByIdAndStatus(id, ACTIVE)            → 404
  documentAccessValidator.validateAccess(document, audit)      → 403 + ACCESS_DENIED
  assertCanApprove(document)                                   → 403 sin permiso / 403 autoría
  document.approve(msg "already-processed")                    → 409
  save(document); save(event APPROVED, cycle, actor, comment, document.fileHash)
  activityLog APPROVE_DOC; log.info(...)
  return mapper.toApproveResponse(...)
```

## Complexity Tracking

| Desviación | Por qué | Alternativa más simple descartada |
|------------|---------|-----------------------------------|
| `DocumentViewerResolver` consulta el permiso también para ADMIN (una consulta `exists` más por solicitud de ADMIN) | Un ADMIN sin la casilla no puede aprobar (HU-32), así que su permiso debe leerse de la base. Centralizarlo en el visor evita un 8.º colaborador en el servicio de flujo y deja el dato listo para HU-36 y HU-38 (R2). | Inyectar `UserService` en `DocumentWorkflowServiceImpl` duplica la fuente del permiso y suma un colaborador. |
