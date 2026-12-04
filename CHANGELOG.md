# Changelog

Registro de las versiones de **DocuRural Backend** desplegadas a producción.

El formato sigue [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/) y el proyecto
se adhiere a [Versionado Semántico](https://semver.org/lang/es/).

La fecha de cada versión corresponde a su **paso a producción**.

---

## [Unreleased]

## [1.2.0] - YYYY-MM-DD

### Added

- Añadido el **envío de documentos a revisión** (HU-35): `POST /documents/{id}/submit` pasa un
  borrador a En revisión (solo el autor o un ADMIN, nota opcional ≤ 500 caracteres), abre un ciclo
  de revisión numerado, registra el evento `SUBMITTED` en la nueva tabla `document_approval_events`
  (migración `V7__create_document_approval_events.sql`) y la acción `SUBMIT_DOC` en la bitácora;
  responde 409 si el documento ya no está en borrador. La ficha del documento añade `submittedAt`.
- Añadida la **aprobación de documentos con visto bueno digital** (HU-37): `POST /documents/{id}/approve`
  pasa un documento En revisión a Aprobado (solo un aprobador activo distinto del autor;
  RESTRICTED/CONFIDENTIAL solo un ADMIN aprobador; comentario opcional ≤ 1000 caracteres), registra el
  evento `APPROVED` con el ciclo vigente y la huella SHA-256 del archivo, y la acción `APPROVE_DOC` en la
  bitácora; responde 409 si el documento ya fue procesado.
- Añadida la **devolución de documentos con observaciones** (HU-38): `POST /documents/{id}/return` pasa
  un documento En revisión a Borrador (mismas condiciones que aprobar: aprobador activo distinto del autor;
  RESTRICTED/CONFIDENTIAL solo un ADMIN aprobador), exige observaciones de 10 a 1000 caracteres, registra
  el evento `RETURNED` en el ciclo vigente y la acción `RETURN_DOC` en la bitácora; responde 409 si el
  documento ya fue procesado. El autor puede corregirlo y volver a enviarlo, lo que abre un ciclo nuevo.
- Añadido el indicador `canApprove` en la ficha del documento (`GET /documents/{id}`), ajuste de HU-37/HU-38
  (criterio 1): `true` solo si el documento está `IN_REVIEW`, el usuario es un aprobador activo (ADMIN o EDITOR con
  `canApprove`, leído de la base en cada consulta) distinto del autor y, en documentos `RESTRICTED`/`CONFIDENTIAL`,
  ADMIN. Sale de las mismas reglas que aprobar y devolver; siempre presente, sin cambios en el acceso, la bitácora,
  el listado ni la búsqueda.
- Añadido el **motivo del cambio** al editar metadatos de un documento aprobado (HU-40): solo un ADMIN puede
  corregirlos, con `changeReason` obligatorio de 10 a 500 caracteres; la bitácora `EDIT_DOC` registra el motivo y el
  valor anterior → nuevo de cada campo, y el historial del flujo registra el evento `METADATA_CHANGED`. El archivo y
  su huella no cambian. Los tres rechazos del motivo (ausente, corto o largo) responden 400 con
  `fieldErrors.changeReason`, mediante la nueva `FieldValidationException`.

### Changed

- Bloqueada la **edición de metadatos según el estado del flujo** (HU-40): `PUT /documents/{id}` responde 409 en
  documentos En revisión o Archivados (incluido el ADMIN) y en Aprobados para quien no es ADMIN. Borradores y
  documentos sin flujo conservan la regla de HU-13.
- Restringida la **eliminación lógica** a documentos en Borrador o sin flujo de aprobación (HU-40):
  `DELETE /documents/{id}` responde 409 en documentos En revisión, Aprobados o Archivados.
- La edición y la eliminación de documentos bloquean la fila igual que las transiciones del flujo, para que no se
  cuelen sobre un documento que acaba de cambiar de estado (HU-40).

- Enmendada la constitución a 1.1.0: `DocumentWorkflowService` se suma al reparto CQRS del módulo
  `document`.
- El permiso de aprobar del ADMIN se consulta en la base en cada solicitud (antes solo el del EDITOR):
  un ADMIN sin la casilla no puede aprobar.

## [1.1.0] - 2026-11-30

### Added

- Inicializado **Spec Kit** como flujo de trabajo de desarrollo: plantillas de especificación,
  plan, tareas y checklist, scripts de apoyo y los comandos de ciclo de vida de una funcionalidad
  (`/speckit-specify`, `/speckit-plan`, `/speckit-tasks`, `/speckit-implement`, entre otros).
- Añadida la **constitución del proyecto** (`.specify/memory/constitution.md` v1.0.0): nueve
  principios verificables sobre arquitectura modular por feature, inversión de dependencias,
  simplicidad, contrato de pruebas por capa, umbrales de cobertura, migraciones inmutables,
  borrado lógico, manejo tipificado de errores y auditoría, y seguridad por defecto.
- Añadido `CLAUDE.md` con las convenciones de detalle del proyecto: naming de clases, métodos,
  base de datos y claves i18n, niveles de log, patrón MapStruct, reparto CQRS del módulo
  `document` y plantillas de prueba.

- Añadido el **permiso para aprobar documentos** (HU-32): indicador `canApprove` en los usuarios,
  independiente del rol, que el administrador asigna al crear o editar y que se devuelve en las
  respuestas de creación, edición, detalle y listado. Los lectores no pueden tenerlo (se rechaza
  con 400 y se retira automáticamente al cambiar el rol a lector), los cambios se registran en la
  bitácora como `can_approve: a → b`, y `UserService.isActiveApprover` consulta el estado vigente
  en cada llamada. Incluye la migración `V3__add_can_approve_to_users.sql`.
- Añadida la opción **Requiere aprobación** en las categorías documentales (HU-31): indicador
  `requiresApproval` que el administrador configura al crear o editar (omitido al editar conserva
  el valor) y que se devuelve en creación, edición, detalle y listado, también para editores. Al
  cambiarlo, la respuesta avisa que solo afecta a los documentos que se carguen desde ahora y, si
  se activa con menos de dos aprobadores activos, incluye una advertencia no bloqueante. Los
  cambios se registran en la bitácora (`requires_approval: a → b`; el valor inicial al crear), y
  `CategoryQueryService.requiresApproval` expone el valor vigente para la carga de documentos.
  Incluye la migración `V4__add_requires_approval_to_categories.sql`.
- Añadido el **estado del flujo de aprobación** en la carga de documentos (HU-33): los documentos
  cargados en categorías que requieren aprobación quedan en Borrador (`DRAFT`) con el mensaje
  "Documento cargado como borrador", y los demás Sin flujo (`NOT_REQUIRED`), tanto en la carga
  individual como en la múltiple. El estado lo fija el backend a partir de la categoría vigente en
  cada carga, se expone como `workflowStatus` en las respuestas de carga (también por archivo del
  lote), detalle y edición, no se recalcula al editar la categoría y se registra en la bitácora
  (`workflow_status: X` en `UPLOAD`). Los documentos activos existentes pasan a Aprobado
  (`APPROVED`) sin aprobador registrado. Incluye la migración
  `V5__add_workflow_status_to_documents.sql`. **Condición de despliegue:** no pasar a producción
  antes de HU-42, que oculta los borradores a quien no es autor, aprobador ni administrador.
- Añadida la **visibilidad de documentos según el estado del flujo** (HU-42): los documentos en
  Borrador y En revisión solo los ven su autor, los usuarios activos con permiso de aprobar y los
  administradores; los demás ven únicamente documentos Sin flujo, Aprobados y Archivados. La
  sensibilidad de HU-29 prevalece en cualquier estado (los RESTRICTED y CONFIDENTIAL solo los ve un
  administrador). El filtro se aplica en el listado, la búsqueda, el dashboard y el acceso directo
  por ID (ficha, visualización y descarga), que responde 403 y registra `ACCESS_DENIED` con
  `workflow_status`. El listado y la búsqueda incluyen `workflowStatus` en cada fila y aceptan el
  filtro `workflowStatus` (un valor desconocido responde 400); las opciones del panel de filtros
  añaden `workflowStatuses` según lo que cada usuario puede ver. El permiso de aprobar se consulta
  en cada solicitud, por lo que retirarlo surte efecto de inmediato. Con esto la rama de la v2.0
  cumple la condición de despliegue de HU-33.

### Changed

- El **dashboard** cuenta solo los documentos visibles para el usuario: para editores y lectores
  los totales, la distribución por categoría y los últimos 10 documentos dejan de incluir los
  documentos RESTRICTED y CONFIDENTIAL. Para el administrador no cambia.
- `DocumentSearchService.search` y `getFilterOptions` reciben objetos de criterios y resuelven el
  usuario internamente, en lugar de un indicador de administrador (cambio interno, sin efecto en la API).

### Fixed

- Los documentos que existían antes del flujo de aprobación vuelven a estado Sin flujo
  (`NOT_REQUIRED`) en lugar de Aprobado, como establece la decisión D-08 (v1.1) y para que no queden
  bloqueados por HU-40. Migración correctiva `V6__reset_migrated_documents_to_not_required.sql`.
  **Condición de despliegue:** aplicarla antes de HU-37 (aprobación), porque revierte todo `APPROVED`.
- Acotada la longitud de `confirmPassword` en la edición de usuario: ahora se rechaza con 400 una
  confirmación de más de 128 caracteres.

### Removed

- Eliminados los documentos de reglas heredados (`.claude/rules/`, `docs/legacy-rules/`), cuyo
  contenido quedó repartido entre la constitución y `CLAUDE.md`.

## [1.0.0] - 2026-08-13

Primera versión productiva del sistema de gestión documental de la IERD Mina y Ticha. Cubre el
ciclo completo del archivo digital: los administrativos cargan y clasifican documentos
institucionales, y docentes y personal autorizado los consultan y descargan según su rol. Toda
acción sobre el sistema queda registrada para trazabilidad.

### Added

- Añadido sistema de **autenticación y control de acceso**: inicio y cierre de sesión con token
  JWT y tres roles (`ADMIN`, `EDITOR`, `READER`) que determinan qué puede hacer cada persona en
  el sistema.
- Añadida **gestión de usuarios**: alta, consulta, edición y activación/desactivación de cuentas
  por parte de administradores.
- Añadida taxonomía administrable de **categorías documentales**, con desactivación lógica y
  conteo de documentos asociados.
- Añadido el **ciclo de vida completo de documentos**: carga individual y por lote (hasta 5
  archivos), visualización en línea, descarga, edición de metadatos y eliminación lógica, con
  validación de tipo y tamaño de archivo.
- Añadido listado paginado con **búsqueda por texto y filtros combinables** (categoría, fechas,
  responsable, estado).
- Añadido **panel de control** con vista de resumen: totales del repositorio, distribución por
  categoría y últimos documentos cargados.
- Añadida **bitácora de auditoría** de todas las acciones relevantes (inicios de sesión, cargas,
  consultas, descargas, cambios y eliminaciones) con autor, fecha e IP.
- Añadidos **niveles de confidencialidad** con restricciones de acceso y huella SHA-256 por
  archivo para verificar que no fue alterado.
- Añadido **almacenamiento en la nube**: archivos en Amazon S3, con alternativa en disco local
  para desarrollo.

---