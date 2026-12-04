# Research: Aprobación de documento (HU-37)

No había `NEEDS CLARIFICATION` en la spec. Las decisiones de diseño se resuelven sobre el código
existente de HU-35 (`DocumentWorkflowServiceImpl`, `Document.submitForReview`,
`DocumentApprovalEvent`) y la regla de visibilidad de HU-42 (`DocumentViewer`,
`DocumentViewerResolver`, `DocumentAccessValidator`).

## R1. Dónde vive la transición

- **Decision**: método nuevo `approve(Long id, ApproveDocumentRequestDto request, AuditContext audit)`
  en `DocumentWorkflowService` / `DocumentWorkflowServiceImpl`.
- **Rationale**: la constitución (enmienda 1.1.0 de HU-35) ya asigna a esa interfaz todas las
  transiciones del flujo. No hace falta enmienda nueva.
- **Alternatives considered**: `DocumentCommandService` (ya con 11 colaboradores; contradice el
  reparto CQRS vigente).

## R2. De dónde sale el permiso de aprobar del actor (también para ADMIN)

- **Decision**: `DocumentViewerResolver.current()` consulta `UserService.isActiveApprover` para
  **todo rol distinto de READER** (hoy solo lo hace para EDITOR). `DocumentViewer.activeApprover`
  pasa a significar exactamente "usuario activo con permiso de aprobar", también para el ADMIN.
  El servicio usa `viewer.activeApprover()` para FR-003.
- **Rationale**: un ADMIN sin la casilla no puede aprobar (HU-32 criterio 2), así que el permiso
  del ADMIN también debe leerse de la base en cada solicitud. Centralizarlo en el resolver evita
  inyectar `UserService` en el servicio de flujo (8.º colaborador) y deja el dato listo para
  HU-36/HU-38, que lo necesitan igual. `canSeeAllUnofficial()` (`isAdmin() || activeApprover`) no
  cambia de resultado. `isActiveApprover` ya comprueba permiso, estado `ACTIVE` y rol ≠ READER,
  por lo que cubre el token vigente de un usuario desactivado o al que se retiró el permiso.
- **Coste**: una consulta `exists` por PK más en las solicitudes de un ADMIN que pasan por el
  resolver (listado, búsqueda, ficha, dashboard). Despreciable frente al objetivo de 3 s de RF-03.
- **Alternatives considered**: inyectar `UserService` en `DocumentWorkflowServiceImpl` (duplica el
  conocimiento del resolver y suma un colaborador); método aparte `isCurrentUserActiveApprover()`
  en el resolver (dos fuentes del mismo dato dentro del visor).
- **Impacto en pruebas**: `DocumentViewerResolverTest` deja de verificar `never()` para ADMIN y pasa
  a verificar la consulta; READER sigue sin consultar.

## R3. Orden de las comprobaciones y concurrencia

- **Decision**: igual que el envío: `findForUpdateByIdAndStatus(id, ACTIVE)` (bloqueo
  `PESSIMISTIC_WRITE`, 404 si no existe) → `documentAccessValidator.validateAccess` (403 +
  `ACCESS_DENIED`) → permiso de aprobar (403) → autoría (403) → método de dominio
  `Document.approve(...)` (409 si no está `IN_REVIEW`).
- **Rationale**: el bloqueo serializa aprobaciones y devoluciones concurrentes sobre la misma fila;
  la segunda lee el estado ya confirmado y recibe 409 (FR-007). Permiso antes que estado (FR-005)
  para no revelar el estado a quien no podría aprobar. RESTRICTED/CONFIDENTIAL quedan cubiertos por
  la regla de acceso: un no-ADMIN no los ve (HU-29 prevalece).
- **Alternatives considered**: `@Version` (columna nueva y excepción nueva sin tocar el handler);
  `UPDATE` condicional (regla de estado en SQL, sin prueba unitaria).

## R4. Regla de estado en el dominio

- **Decision**: `Document.approve(String alreadyProcessedMessage)`: si `workflowStatus != IN_REVIEW`
  lanza `ConflictException(alreadyProcessedMessage)`; si no, `workflowStatus = APPROVED`. No toca
  `cycleNumber`.
- **Rationale**: mismo patrón que `submitForReview`; la regla se prueba con entidades reales desde
  la prueba del servicio. El mensaje llega resuelto porque la entidad no conoce `MessageResolver`.

## R5. Huella registrada en el visto bueno

- **Decision**: `fileHashAtEvent = document.getFileHash()` (el valor almacenado, puede ser `null`).
  No se lee ni se recalcula el archivo.
- **Rationale**: la huella se calcula en la carga (HU-30) y el archivo no puede cambiar mientras
  está En revisión (HU-34 solo reemplaza en Borrador). Leer el archivo haría fallar la aprobación si
  el almacenamiento no está disponible (edge case de la spec) y añadiría latencia sin aportar.
- **Alternatives considered**: recalcular con `DocumentHashService` (I/O sobre S3/disco en una
  transacción con bloqueo de fila).

## R6. Forma de la respuesta y "Sin hash disponible"

- **Decision**: `ApproveDocumentResponseDto(id, workflowStatus, cycleNumber, approvedBy, approvedAt,
  comment, fileHash, fileHashNote, message)`. `approvedBy` es el id del aprobador (`Long`).
  `fileHash` es `null` si no hay huella; en ese caso `fileHashNote` lleva el texto externalizado
  "Sin hash disponible" (y es `null` cuando sí hay huella).
- **Rationale**: no se mezcla un texto en un campo de hash; el cliente muestra la nota tal cual. El
  nombre del aprobador no está en el principal (solo id, email, rol) y obtenerlo exigiría una
  consulta al módulo `user`; el nombre se mostrará con el historial en HU-41.
- **Alternatives considered**: devolver `"Sin hash disponible"` dentro de `fileHash` (ambiguo);
  objeto `approvedBy {id, fullName}` (consulta extra a `UserService`, fuera del alcance de HU-37).

## R7. Comentario opcional

- **Decision**: `ApproveDocumentRequestDto(@Nullable @Size(max = 1000) String comment)`, cuerpo
  opcional (`@RequestBody(required = false)`). En blanco → `null`. Se generaliza el helper privado
  `normalizeNote` a `normalizeOptionalText(String)` y se reutiliza para la nota y el comentario.
- **Rationale**: misma convención que la nota del envío; el comentario no se escribe en logs.

## R8. Bitácora y mensajes

- **Decision**: `ActivityAction.APPROVE_DOC` (la columna `action` es `VARCHAR(50)` sin `CHECK`, no
  requiere migración). Detail: `"cycle_number: N; file_hash: <hash|none>"`. Claves i18n nuevas:
  `document.approve.forbidden`, `document.approve.own-document`,
  `document.workflow.already-processed`, `document.approved.success`, `document.approval.no-hash`,
  `validation.document.approve.comment.size`.
- **Rationale**: `document.workflow.already-processed` se reutilizará en HU-38 (mismo mensaje en la
  HU). 403 con `BusinessRuleException(FORBIDDEN)` y 409 con `ConflictException`, ya mapeadas: sin
  tocar `GlobalExceptionHandler` ni `BusinessErrorCode`.

## R9. Ficha del documento

- **Decision**: sin cambios. `submittedAt` ya solo se informa si el documento está `IN_REVIEW`
  (HU-35), por lo que tras aprobar sale vacío. El visto bueno en la ficha es de HU-41.
