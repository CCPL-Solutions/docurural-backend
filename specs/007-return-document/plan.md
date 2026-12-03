# Implementation Plan: Devolución de documento con observaciones (HU-38)

**Branch**: `feature/hu-38` (directorio de spec: `007-return-document`) | **Date**: 2026-12-03 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/007-return-document/spec.md`

## Summary

Nuevo endpoint `POST /api/documents/{id}/return` que pasa un documento de En revisión a Borrador con
observaciones obligatorias. Es la tercera transición de `DocumentWorkflowService` y reutiliza las
piezas de HU-37:

- el bloqueo de fila `findForUpdateByIdAndStatus`;
- la regla de acceso de HU-42;
- la comprobación de aprobador activo y no autor, que se renombra a `assertCanResolveReview` y
  conserva los mismos mensajes;
- el 409 `document.workflow.already-processed`.

La regla de estado vive en `Document.returnToAuthor()`: pasa de `IN_REVIEW` a `DRAFT` sin tocar el
ciclo. En la misma transacción se inserta un evento `RETURNED` con el ciclo vigente y las
observaciones, y se registra `RETURN_DOC` en la bitácora.

Las observaciones se validan con una restricción propia, `@ReturnObservations`, que trabaja sobre el
texto sin espacios externos y da los tres mensajes exactos de la HU (R5). No hay migraciones.

## Technical Context

**Language/Version**: Java 17

**Primary Dependencies**: Spring Boot 3.5.x, Spring Data JPA (`@Lock(PESSIMISTIC_WRITE)` existente), Spring Security (`@PreAuthorize`), Bean Validation (restricción propia), MapStruct, Lombok

**Storage**: PostgreSQL; **sin migraciones**. Se reutilizan `documents.workflow_status`, `documents.cycle_number`, `users.can_approve` y `document_approval_events`; el tipo `RETURNED` ya existe en `DocumentApprovalEventType`.

**Testing**: JUnit 5 + Mockito (`@Spy` del `DocumentMapper` real), `@WebMvcTest`, prueba unitaria del validador; `TestFixtures` (`documentInReview/Draft/Approved/Archived`, `viewerAdmin/Editor/Approver/Reader`, más `returnDocumentRequest(comment)`)

**Target Platform**: Servicio web REST (JVM, AWS)

**Project Type**: web-service. El botón "Devolver con observaciones" y su ventana quedan del lado del cliente web.

**Performance Goals**: operación puntual: 1 `SELECT … FOR UPDATE` + 1 `exists` de permiso + 1 `INSERT` + 1 `UPDATE`

**Constraints**: JaCoCo ≥80 % de líneas y ≥65 % de ramas; migraciones V1–V7 inmutables; `GlobalExceptionHandler` y `BusinessErrorCode` sin cambios; HU-29 prevalece; no se añaden bloqueos de edición por estado (HU-40); no desplegar a producción antes de HU-40

**Scale/Scope**: unos 10.000 documentos; 4 clases nuevas de producción (2 DTO, la anotación y su validador), unas 7 modificadas, 4 claves i18n y ninguna migración

No queda ningún `NEEDS CLARIFICATION` (ver [research.md](research.md)).

## Constitution Check

*GATE: pasa antes de Phase 0; re-evaluado tras Phase 1.*

| Principio | Estado | Evidencia |
|-----------|--------|-----------|
| I. Módulos por feature | ✅ | Todo queda en `document`. El permiso llega por el `DocumentViewerResolver` existente; no se toca `user`, así que D-4 no crece. |
| II. DI e inmutabilidad | ✅ | `DocumentWorkflowServiceImpl` conserva sus 7 colaboradores `final`. Los DTO son `record`. |
| III. Simplicidad / fail fast | ✅ | `returnToAuthor(id, request, audit)` recibe 3 parámetros. Las precondiciones se comprueban al inicio y en orden fijo, la regla de estado vive en el dominio, no hay flags booleanos y `newEvent(...)` evita la tercera copia del builder (R7). |
| IV. Contrato de pruebas | ✅ | Se amplían `DocumentWorkflowServiceTest`, `DocumentMapperTest` y `DocumentControllerWebMvcTest`, y se crea `ReturnObservationsValidatorTest`. Se añade el fixture `returnDocumentRequest(comment)`. |
| V. Cobertura | ✅ | No hay exclusiones nuevas. El validador queda bajo `**/dto/**` (excluido del umbral, igual que `PasswordsMatchValidator`), pero se prueba igual. |
| VI. Migraciones inmutables | ✅ | No hay migraciones ni `@Query` nuevas. |
| VII. Borrado lógico | ✅ | Solo se devuelven documentos `ACTIVE`; en otro caso, 404. Los eventos son solo de adición. |
| VIII. Errores / i18n / auditoría | ✅ | 400 por Bean Validation, 403 con `BusinessRuleException(FORBIDDEN)`, 404 y 409 ya mapeados. 4 claves nuevas. `RETURN_DOC` va por `ActivityLogService` (REQUIRES_NEW). `AuditContext` es el último parámetro. |
| IX. Seguridad | ✅ | `@PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')")`, además del acceso y el permiso comprobados en el servicio. El cuerpo es obligatorio y se valida con `@Valid`. Las observaciones no se escriben en logs ni en el `detail` de la bitácora. |
| Restricción "CQRS en `document`" | ✅ | La transición va en `DocumentWorkflowService`; no hace falta enmienda. |

**Post-diseño**: sin cambios.

## Project Structure

### Documentation (this feature)

```text
specs/007-return-document/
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
src/main/
├── java/co/edu/docurural/
│   ├── activitylog/enums/ActivityAction.java                 # + RETURN_DOC
│   └── document/
│       ├── entity/Document.java                              # + returnToAuthor(String alreadyProcessedMessage)
│       ├── dto/ReturnDocumentRequestDto.java                 # NUEVO (comment con @ReturnObservations)
│       ├── dto/ReturnDocumentResponseDto.java                # NUEVO
│       ├── dto/validation/ReturnObservations.java            # NUEVO (anotación)
│       ├── dto/validation/ReturnObservationsValidator.java   # NUEVO
│       ├── mapper/DocumentMapper.java                        # + toReturnResponse(document, event, message)
│       ├── controller/DocumentController.java                # + POST /{id}/return
│       └── service/
│           ├── DocumentWorkflowService.java                  # + returnToAuthor(...)
│           └── DocumentWorkflowServiceImpl.java              # + returnToAuthor; assertCanApprove → assertCanResolveReview; newEvent(...)
└── resources/messages.properties                             # + 4 claves

src/test/java/co/edu/docurural/
├── support/TestFixtures.java                                 # + returnDocumentRequest(comment)
└── document/
    ├── dto/validation/ReturnObservationsValidatorTest.java   # NUEVO
    └── {service/DocumentWorkflowServiceTest,mapper/DocumentMapperTest,
         controller/DocumentControllerWebMvcTest}.java        # ampliadas

CHANGELOG.md, CLAUDE.md (tabla CQRS, fixtures), docs/{api-rest,seguridad}.md   # alineación
```

**Structure Decision**: mismo proyecto Spring Boot; todo cae en el módulo `document`.

### Firma de la transición en el servicio

```text
returnToAuthor(id, request, audit):          # request ya validado en el controlador (400)
  actorId  ← audit.requireActorUserId()
  document ← findForUpdateByIdAndStatus(id, ACTIVE)            → 404
  documentAccessValidator.validateAccess(document, audit)      → 403 + ACCESS_DENIED
  assertCanResolveReview(document)                             → 403 sin permiso / 403 autoría
  document.returnToAuthor(msg "already-processed")             → 409
  save(document); save(newEvent(document, RETURNED, actorId).comment(request.comment().trim()))
  activityLog RETURN_DOC "cycle_number: N"; log.info(sin observaciones)
  return mapper.toReturnResponse(document, event, msg "document.returned.success")
```

## Complexity Tracking

| Desviación | Por qué | Alternativa más simple descartada |
|------------|---------|-----------------------------------|
| Restricción Bean Validation propia (`@ReturnObservations`) en lugar de `@NotBlank` + `@Size` | Hace falta medir sin espacios externos y devolver un único mensaje determinista entre los tres que exige la HU (R5). | Con `@NotBlank` + `@Size(min=10,max=1000)`, `"   corto    "` pasa la validación y, en el texto en blanco, el mensaje que se muestra depende del orden de las violaciones. |
