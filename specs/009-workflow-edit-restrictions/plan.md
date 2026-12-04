# Implementation Plan: Restricciones de edición y eliminación según el estado del flujo (HU-40)

**Branch**: `feature/hu-40` (directorio de spec: `009-workflow-edit-restrictions`) | **Date**: 2026-12-03 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/009-workflow-edit-restrictions/spec.md`

## Summary

Se añaden bloqueos por estado del flujo a los dos endpoints existentes `PUT /api/documents/{id}`
(HU-13) y `DELETE /api/documents/{id}` (HU-14). No hay endpoints nuevos ni migraciones.

- **Reglas en el dominio.** `Document` gana tres predicados: `isMetadataLockedFor(role)`,
  `requiresChangeReason()` e `isDeletable()` (R1).
- **Aplicación de las reglas.** `DocumentCommandServiceImpl` los aplica después de la regla de
  HU-13: 409 con un mensaje por estado y 400 si falta el motivo.
- **Concurrencia.** Edición y eliminación pasan a cargar el documento con el mismo bloqueo de
  fila que las transiciones (`findForUpdateByIdAndStatus`, R3).
- **Corrección de un Aprobado por el ADMIN.** Exige `changeReason` (nuevo componente opcional del
  DTO, máximo 500). Deja `EDIT_DOC` con el detalle `motivo; campos: anterior → nuevo` (gracias a
  `FieldUpdater.changes()`, R5) y un evento `METADATA_CHANGED` en la misma transacción (R6).

## Technical Context

**Language/Version**: Java 17

**Primary Dependencies**:

- Spring Boot 3.5.x.
- Spring Data JPA (se reutiliza `@Lock(PESSIMISTIC_WRITE)`).
- Spring Security (`@PreAuthorize` sin cambios).
- Bean Validation (`@Size`).
- MapStruct y Lombok.

**Storage**: PostgreSQL. **Sin migraciones**: se reutilizan:

- `documents.workflow_status` y `documents.cycle_number`.
- `document_approval_events`; `METADATA_CHANGED` ya existe en `DocumentApprovalEventType`.
- `activity_log`: `EDIT_DOC` y `DELETE_DOC`.

**Testing**:

- JUnit 5 + Mockito, con `@Spy` del `DocumentMapper` real.
- `@WebMvcTest`.
- Pruebas unitarias de dominio (`DocumentTest`) y de `FieldUpdater`.
- `TestFixtures`: `documentDraft/InReview/Approved/Archived`, `userAdmin/userEditor`,
  `uploadDocumentRequest`, más un builder nuevo
  `updateDocumentMetadataRequest(document, changeReason)`.

**Target Platform**: servicio web REST (JVM, AWS).

**Project Type**: web-service. La etiqueta "Bloqueado" y el ocultamiento de acciones quedan del
lado del cliente web.

**Performance Goals**: sin coste nuevo apreciable. La lectura con bloqueo sustituye la lectura
con `@EntityGraph`, y en un Aprobado con cambios se añade un `INSERT` de evento.

**Constraints**:

- JaCoCo ≥80 % de líneas y ≥65 % de ramas.
- Migraciones V1–V7 inmutables.
- `GlobalExceptionHandler` y `BusinessErrorCode` sin cambios.
- Los documentos `NOT_REQUIRED` conservan exactamente el comportamiento del MVP.
- `raiseSensitivityForCategory` no se restringe (R8).

**Scale/Scope**:

- Unos 10.000 documentos.
- 1 clase nueva de producción (`FieldChange`) y unas 6 modificadas (`Document`,
  `DocumentCommandServiceImpl`, `UpdateDocumentMetadataRequestDto`, `FieldUpdater`,
  `DocumentController` solo en OpenAPI, `messages.properties`).
- 7 claves i18n.
- 2 clases de prueba nuevas.

No queda ningún `NEEDS CLARIFICATION` (ver [research.md](research.md)).

## Constitution Check

*GATE: pasa antes de Phase 0; re-evaluado tras Phase 1.*

| Principio | Estado | Evidencia |
|-----------|--------|-----------|
| I. Módulos por feature | ✅ | Todo queda en `document`, salvo `FieldChange`/`FieldUpdater` en `shared/util`, que ya es compartido. `DocumentApprovalEventRepository` es del mismo módulo. No crecen las desviaciones D-4: se siguen usando `CategoryRepository` y `UserRepository`, que ya estaban. |
| II. DI e inmutabilidad | ✅ | El colaborador nuevo es `final` y se inyecta por constructor. El DTO sigue siendo `record`. `FieldChange` es `record`. |
| III. Simplicidad / fail fast | ✅ | Firmas sin cambios (3 parámetros). Precondiciones al inicio y en orden fijo (R2). Predicados de dominio sin flags. `FieldUpdater` se extiende sin duplicar la detección de cambios. No se retorna `null`. |
| IV. Contrato de pruebas | ✅ | Se amplían `DocumentCommandServiceTest` y `DocumentControllerWebMvcTest`. Se crean `DocumentTest` y `FieldUpdaterTest` (unitarias puras). Fixtures desde `TestFixtures`. Nombres `<accion>_<contexto>_<resultado>`. |
| V. Cobertura | ✅ | Sin exclusiones nuevas. Los predicados de `Document` caen bajo `**/entity/**` (excluido del umbral), pero se prueban igual. |
| VI. Migraciones inmutables | ✅ | No hay migraciones ni `@Query` nuevas: se reutiliza el método derivado con `@Lock`. |
| VII. Borrado lógico | ✅ | La eliminación sigue siendo lógica y ahora se restringe por estado. Los eventos son solo de adición. |
| VIII. Errores / i18n / auditoría | ✅ | 409 con `ConflictException` y 400 con `BusinessRuleException(INVALID_ARGUMENT)` o Bean Validation. 7 claves nuevas. `EDIT_DOC` sigue por `ActivityLogService` (REQUIRES_NEW). El evento va en la transacción de negocio. `AuditContext` sigue siendo el último parámetro. |
| IX. Seguridad | ✅ | Reglas `@PreAuthorize` sin cambios. `changeReason` lleva `@Nullable` y `@Size(max = 500)`. El motivo no se escribe en `log.*` (sí en la bitácora, como exige la HU). |
| Restricción "CQRS en `document`" | ✅ | Editar y eliminar son responsabilidad de `DocumentCommandService`. `METADATA_CHANGED` no es una transición, así que no va a `DocumentWorkflowService` (R6). |

**Post-diseño**: sin cambios.

## Project Structure

### Documentation (this feature)

```text
specs/009-workflow-edit-restrictions/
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
│   ├── shared/util/FieldChange.java                       # NUEVO record (field, previous, current)
│   ├── shared/util/FieldUpdater.java                      # + changes(); changedFields() intacto
│   └── document/
│       ├── entity/Document.java                           # + isMetadataLockedFor(role), requiresChangeReason(), isDeletable()
│       ├── dto/UpdateDocumentMetadataRequestDto.java      # + @Nullable @Size(max=500) changeReason
│       ├── controller/DocumentController.java             # solo OpenAPI: 409 en PUT y DELETE
│       └── service/DocumentCommandServiceImpl.java        # bloqueo de fila, reglas por estado, motivo, detalle, evento
└── resources/messages.properties                          # + 7 claves

src/test/java/co/edu/docurural/
├── support/TestFixtures.java                              # + updateDocumentMetadataRequest(...)
├── shared/util/FieldUpdaterTest.java                      # NUEVO
└── document/
    ├── entity/DocumentTest.java                           # NUEVO (matriz estado × rol)
    ├── service/DocumentCommandServiceTest.java            # ampliada (US1–US4, orden, lock)
    └── controller/DocumentControllerWebMvcTest.java       # ampliada (400 changeReason, 409)

CHANGELOG.md, CLAUDE.md (CQRS: reglas de edición; fixtures), docs/{api-rest,seguridad,modelo-datos}.md   # alineación
```

**Structure Decision**: mismo proyecto Spring Boot. Todo cae en el módulo `document`, más una
extensión aditiva de `shared/util`.

### Flujo de los métodos modificados

```text
updateMetadata(id, request, audit):              # request ya validado (400, incl. changeReason > 500)
  document ← findForUpdateByIdAndStatus(id, ACTIVE)                  → 404
  category ← activa                                                  → 404
  actor    ← userRepository                                          → 404
  regla HU-13 (ADMIN o EDITOR autor)                                 → 403 document.edit.forbidden
  if document.isMetadataLockedFor(actor.role)                        → 409 lockedMessageKey(status)
  if document.requiresChangeReason(): motivo obligatorio y ≥ 10      → 400
  sensibilidad HU-28
  changes ← applyMetadataUpdates(...)       # List<FieldChange>
  vacío → "sin cambios" (sin bitácora ni evento)
  save(document)
  if requiresChangeReason: save(METADATA_CHANGED, ciclo vigente, motivo); detail "motivo: …; campos: …"
  else: detail "Campos modificados: [...]" (formato actual)
  activityLog EDIT_DOC

deleteLogical(id, audit):
  document ← findForUpdateByIdAndStatus(id, ACTIVE)                  → 404
  if !document.isDeletable()                                         → 409 document.delete.not-allowed
  markAsDeleted; save; activityLog DELETE_DOC (sin cambios)
```

## Complexity Tracking

No hay desviaciones que justificar. `DocumentCommandServiceImpl` pasa de 11 a 12 colaboradores
(`DocumentApprovalEventRepository`). Ya superaba la guía de `CLAUDE.md` ("2-3 colaboradores"),
que es convención, no principio. Se acepta así porque extraer un componente para un único `save`
añade indirección sin reducir responsabilidades (R6). Partir `DocumentCommandService` queda como
mejora futura.
