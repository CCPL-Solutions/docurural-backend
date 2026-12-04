[← Volver al README](../README.md)

# API REST

**URL base:** `http://localhost:8080/api`

Todos los endpoints, excepto los explícitamente marcados como **Público**, requieren un token JWT válido en la
cabecera:

```
Authorization: Bearer <token>
```

## Autenticación

| Método | Ruta           | Acceso      | Descripción                                                                                                          |
|--------|-----------------|-------------|--------------------------------------------------------------------------------------------------------------------------|
| `POST` | `/auth/login`   | Público     | Autentica con email y contraseña. Devuelve token JWT.                                                                       |
| `POST` | `/auth/logout`  | Autenticado | Registra el cierre de sesión en el log de auditoría (el token no se invalida server-side; el cliente lo descarta).            |

## Usuarios

Todos los endpoints de usuarios requieren rol **`ADMIN`**.

| Método  | Ruta                 | Descripción                                                |
|---------|-----------------------|-----------------------------------------------------------------|
| `GET`   | `/users`              | Lista todos los usuarios. Soporta `sortBy` / `sortDir`.             |
| `GET`   | `/users/{id}`         | Obtiene un usuario por su ID.                                        |
| `POST`  | `/users`              | Crea un nuevo usuario.                                                  |
| `PUT`   | `/users/{id}`         | Actualiza los datos de un usuario existente.                              |
| `PATCH` | `/users/{id}/status`  | Activa o desactiva un usuario.                                               |

> Crear y editar aceptan `canApprove` (permiso para aprobar documentos, ver
> [seguridad](seguridad.md#permiso-para-aprobar-documentos)). Si se omite al crear queda en `false` y si se omite
> al editar se conserva. No se puede activar en un `READER` (400), y cambiar el rol de un usuario a `READER` lo
> retira automáticamente. Todas las respuestas de usuario lo incluyen.

## Categorías

| Método  | Ruta                       | Acceso                | Descripción                                                                |
|---------|-----------------------------|-------------------------|---------------------------------------------------------------------------------|
| `GET`   | `/categories`               | `ADMIN`, `EDITOR`        | Lista todas las categorías con conteo de documentos activos.                        |
| `GET`   | `/categories/{id}`          | `ADMIN`, `EDITOR`        | Obtiene el detalle de una categoría por ID.                                            |
| `POST`  | `/categories`                | `ADMIN`                  | Crea una categoría documental: nombre, descripción, sensibilidad por defecto y `requiresApproval`. |
| `PUT`   | `/categories/{id}`           | `ADMIN`                  | Edita nombre, descripción, sensibilidad por defecto y `requiresApproval` de una categoría activa. |
| `PATCH` | `/categories/{id}/status`    | `ADMIN`                  | Activa o desactiva una categoría (soft delete).                                                 |

- **Sensibilidad por defecto:** si al editar se sube `defaultSensitivityLevel`, los documentos activos de la
  categoría con un nivel inferior se reclasifican al nuevo nivel.
- **`requiresApproval`** (HU-31) indica si los documentos que se carguen desde ese momento deben pasar por el flujo
  de aprobación.
  - Valor por defecto y omisión: si se omite al crear queda en `false`, y si se omite al editar se conserva.
  - Respuestas: el detalle, el listado y las respuestas de guardado siempre lo incluyen, también para `EDITOR`.
  - `approvalScopeNotice`: la respuesta del `PUT` lo incluye cuando el valor cambió. El aviso indica que el cambio
    no afecta a los documentos existentes.
  - `approverWarning`: la respuesta de `POST` y `PUT` lo incluye cuando el indicador pasa a `true` con menos de
    dos aprobadores activos. Es una advertencia no bloqueante.

## Documentos

| Método   | Ruta                          | Acceso                       | Descripción                                                                                                                            |
|----------|---------------------------------|--------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------|
| `GET`    | `/documents`                    | `ADMIN`, `EDITOR`, `READER`      | Listado paginado con búsqueda de texto (`q`) y filtros: `categoryId`, `responsibleArea`, `dateFrom`, `dateTo`, `uploadedBy` (solo ADMIN), `workflowStatus`. Solo lista los documentos visibles para el usuario (HU-42). `size` máx. 50. |
| `GET`    | `/documents/filter-options`     | `ADMIN`, `EDITOR`, `READER`      | Opciones para los selectores del panel de filtros: categorías activas, estados del flujo visibles (`workflowStatuses`) y (solo ADMIN) usuarios activos.                                       |
| `GET`    | `/documents/{id}`               | `ADMIN`, `EDITOR`, `READER`      | Ficha completa de metadatos de un documento activo, incluyendo `fileHash` SHA-256 cuando esté disponible.                                         |
| `PUT`    | `/documents/{id}`               | `ADMIN`, `EDITOR`                | Edita metadatos (`title`, `description`, `categoryId`, `responsibleArea`, `documentDate`, `sensitivityLevel`). `EDITOR` solo edita documentos propios. Restringido por estado del flujo y con `changeReason` en documentos `APPROVED` (HU-40). |
| `DELETE` | `/documents/{id}`               | `ADMIN`                          | Eliminación lógica del documento (`status` → `DELETED`). Solo en `DRAFT` o `NOT_REQUIRED` (HU-40). Registra la acción `DELETE_DOC`.                       |
| `GET`    | `/documents/{id}/view`          | `ADMIN`, `EDITOR`, `READER`      | Stream del archivo. PDF/JPG/PNG → `inline`; DOCX/XLSX → `attachment`. Registra la acción `VIEW`.                                                        |
| `GET`    | `/documents/{id}/download`      | `ADMIN`, `EDITOR`, `READER`      | Descarga el archivo con `Content-Disposition: attachment` y nombre original. Registra la acción `DOWNLOAD`.                                                |
| `POST`   | `/documents`                     | `ADMIN`, `EDITOR`                | Carga un documento (`multipart/form-data`, part `file`) con sus metadatos. Máximo 10 MB.                                                                     |
| `POST`   | `/documents/batch`               | `ADMIN`, `EDITOR`                | Carga hasta 5 documentos simultáneamente (part `files`) con metadatos comunes. Devuelve un resultado por archivo.                                              |
| `POST`   | `/documents/{id}/submit`         | `ADMIN`, `EDITOR` (autor)        | Envía a revisión un documento en `DRAFT` (HU-35). Cuerpo JSON opcional `{ "note": "..." }` (máx. 500). Registra el evento `SUBMITTED` y la acción `SUBMIT_DOC`. |
| `POST`   | `/documents/{id}/approve`        | `ADMIN`, `EDITOR` (aprobador)    | Aprueba un documento en `IN_REVIEW` (HU-37, visto bueno digital). Cuerpo JSON opcional `{ "comment": "..." }` (máx. 1000). Registra el evento `APPROVED` con la huella SHA-256 y la acción `APPROVE_DOC`. |
| `POST`   | `/documents/{id}/return`         | `ADMIN`, `EDITOR` (aprobador)    | Devuelve al autor un documento en `IN_REVIEW` (HU-38). Cuerpo JSON obligatorio `{ "comment": "..." }` (10 a 1000). Registra el evento `RETURNED` y la acción `RETURN_DOC`. |

> Los endpoints `/view` y `/download` añaden los headers `X-File-Name` y `X-File-Size` en la respuesta.

- **`workflowStatus`** (HU-33): estado del documento en el flujo de aprobación (`NOT_REQUIRED`, `DRAFT`,
  `IN_REVIEW`, `APPROVED`, `ARCHIVED`).
  - Lo fija el backend al cargar: `DRAFT` si la categoría requiere aprobación, `NOT_REQUIRED` si no. El cliente no
    puede enviarlo.
  - Respuestas: `POST /documents` (con el mensaje "Documento cargado como borrador" cuando es `DRAFT`), cada
    resultado exitoso de `POST /documents/batch` (`null` en los fallidos), `GET /documents/{id}` y
    `PUT /documents/{id}`, y cada fila del listado y la búsqueda (HU-42).
  - Editar la categoría del documento no lo recalcula.
- **Visibilidad por estado del flujo** (HU-42): `GET /documents` y el dashboard solo incluyen los documentos que el
  usuario puede ver. Los `DRAFT` e `IN_REVIEW` solo los ven su autor, los aprobadores activos y los ADMIN; los
  `RESTRICTED` y `CONFIDENTIAL` solo un ADMIN, en cualquier estado.
  - Filtro `workflowStatus` (sin distinguir mayúsculas), combinable con los demás y presente en `activeFilters`.
    Un valor desconocido responde `400` ("El estado del flujo indicado no es válido"); filtrar por un estado que el
    usuario no puede ver devuelve una lista vacía.
  - `GET /documents/filter-options` añade `workflowStatuses`: los cinco estados para ADMIN y EDITOR; `NOT_REQUIRED`,
    `APPROVED` y `ARCHIVED` para READER.
  - `GET /documents/{id}`, `/view` y `/download` de un documento que el usuario no puede ver por su estado responden
    `403` ("No tiene permisos para acceder a este documento") y registran `ACCESS_DENIED` con
    `document_id: X, workflow_status: Y, user_role: Z`.
- **Envío a revisión** (HU-35): `POST /documents/{id}/submit` pasa el documento de `DRAFT` a `IN_REVIEW` y abre el
  ciclo siguiente (el primer envío abre el ciclo 1). Solo lo envía su autor o un ADMIN; el permiso de aprobar no
  autoriza a enviar documentos ajenos. El cuerpo puede omitirse; una nota vacía se guarda como ausente.
  - `200`: `{ "id", "workflowStatus": "IN_REVIEW", "cycleNumber", "submittedAt", "message": "Documento enviado a revisión" }`.
  - `400`: la nota supera 500 caracteres.
  - `403`: READER; documento no visible para el usuario (registra `ACCESS_DENIED`); EDITOR que no es el autor
    ("No tiene permisos para enviar este documento").
  - `404`: documento inexistente o eliminado.
  - `409`: el documento no está en `DRAFT`, incluido el envío concurrente que llega segundo ("El documento ya no
    está en borrador. Actualice la pantalla").
  - `GET /documents/{id}` añade `submittedAt`: la fecha del envío del ciclo en curso si el documento está
    `IN_REVIEW`; `null` en cualquier otro estado.
- **Aprobación — visto bueno digital** (HU-37): `POST /documents/{id}/approve` pasa el documento de `IN_REVIEW` a
  `APPROVED` sin cambiar el ciclo. Solo aprueba un usuario activo con `canApprove` (leído de la base en cada
  solicitud, también para ADMIN) que no sea el autor; un documento `RESTRICTED`/`CONFIDENTIAL` solo lo aprueba un
  ADMIN aprobador. El evento `APPROVED` guarda el comentario y la huella SHA-256 vigente (`file_hash_at_event`).
  El cuerpo puede omitirse; un comentario vacío se guarda como ausente.
  - `200`: `{ "id", "workflowStatus": "APPROVED", "cycleNumber", "approvedBy", "approvedAt", "comment", "fileHash",
    "fileHashNote", "message": "Documento aprobado" }`. Sin huella: `fileHash: null` y
    `fileHashNote: "Sin hash disponible"`.
  - `400`: el comentario supera 1000 caracteres.
  - `403`: READER; documento no visible para el usuario (registra `ACCESS_DENIED`); sin permiso de aprobar vigente
    ("No tiene permisos para aprobar documentos"); el usuario es el autor ("No puede aprobar un documento que usted
    mismo cargó").
  - `404`: documento inexistente o eliminado.
  - `409`: el documento no está en `IN_REVIEW`, incluida la aprobación concurrente que llega segunda ("El documento
    ya fue procesado por otro usuario. Actualice la pantalla").
- **Devolución con observaciones** (HU-38): `POST /documents/{id}/return` pasa el documento de `IN_REVIEW` a `DRAFT`
  sin cambiar el ciclo (el siguiente envío abre el ciclo N+1). Exige las mismas condiciones que la aprobación y usa
  los mismos mensajes `403`/`409`. El evento `RETURNED` guarda las observaciones sin espacios externos.
  - Cuerpo obligatorio: `{ "comment": "..." }`, de 10 a 1000 caracteres medidos sin espacios al inicio y al final.
  - `200`: `{ "id", "workflowStatus": "DRAFT", "cycleNumber", "returnedBy", "returnedAt", "comment",
    "message": "Documento devuelto al autor con sus observaciones" }`.
  - `400`: sin cuerpo; `fieldErrors.comment` con "Debe indicar el motivo de la devolución" (ausente o en blanco),
    "Las observaciones deben tener al menos 10 caracteres" o "Las observaciones no pueden exceder 1000 caracteres".
  - `403`: READER; documento no visible (registra `ACCESS_DENIED`); sin permiso de aprobar vigente; el usuario es el
    autor.
  - `404`: documento inexistente o eliminado.
  - `409`: el documento no está en `IN_REVIEW`, incluida la aprobación o devolución concurrente que llega segunda.
- **Indicador `canApprove` en la ficha** (ajuste de HU-37/HU-38, criterio 1): `GET /documents/{id}` añade
  `canApprove` (boolean, siempre presente). Es `true` solo si el documento está `IN_REVIEW`, el usuario es un
  aprobador activo (ADMIN o EDITOR con `canApprove`, leído de la base en cada consulta, no del JWT) que no lo cargó
  y, si el documento es `RESTRICTED`/`CONFIDENTIAL`, es ADMIN; sale de las mismas reglas que `POST /approve` y
  `POST /return`. El cliente lo usa para mostrar los botones "Aprobar" y "Devolver con observaciones"; el backend
  sigue validando cada acción (`409` si otro aprobador se adelantó). Calcularlo no registra nada en la bitácora y
  no cambia el acceso a la ficha. No aparece en el listado, la búsqueda ni el dashboard.
- **Restricciones de edición y eliminación por estado** (HU-40): `PUT /documents/{id}` y `DELETE /documents/{id}`
  bloquean la fila del documento igual que las transiciones del flujo.

  | Estado | Editar metadatos | Eliminar (ADMIN) |
  |--------|------------------|------------------|
  | `NOT_REQUIRED`, `DRAFT` | Regla de HU-13 (ADMIN, o EDITOR autor) | Sí |
  | `IN_REVIEW` | Nadie, ni el ADMIN | No |
  | `APPROVED` | Solo ADMIN, con `changeReason` | No |
  | `ARCHIVED` | Nadie, ni el ADMIN | No |

  - Cuerpo de `PUT`: campo opcional `changeReason` (en la HU, `change_reason`), máx. 500 caracteres en cualquier
    estado. Obligatorio, con mínimo 10 caracteres sin espacios externos, si el documento está `APPROVED`; se ignora en
    los demás estados.
  - `400`: siempre en `fieldErrors.changeReason`: "El motivo del cambio no puede exceder 500 caracteres" y, en
    `APPROVED`, "Debe indicar el motivo del cambio" o "El motivo del cambio debe tener al menos 10 caracteres".
  - `403`: el permiso de HU-13 se evalúa antes que el estado ("No tiene permisos para editar este documento").
  - `409` en `PUT`: "El documento está en revisión y no puede modificarse", "El documento está aprobado y no puede
    modificarse" (no ADMIN) o "El documento está archivado y no puede modificarse".
  - `409` en `DELETE`: "Solo se pueden eliminar documentos en borrador o sin flujo de aprobación".
  - Una corrección con cambios de un documento `APPROVED` registra `EDIT_DOC` con
    `motivo: <texto>; campos: <campo>: <anterior> → <nuevo>, …` y el evento `METADATA_CHANGED` (ciclo vigente, motivo
    como comentario), sin cambiar el estado, el archivo ni su huella. Sin cambios, responde "No se detectaron
    cambios…" sin registrar nada.

## Dashboard

| Método | Ruta                | Acceso                      | Descripción                                                                                        |
|--------|-----------------------|--------------------------------|---------------------------------------------------------------------------------------------------------|
| `GET`  | `/dashboard/stats`    | `ADMIN`, `EDITOR`, `READER`      | Totales, distribución por categoría y últimos 10 documentos cargados, solo sobre los documentos visibles para el usuario (HU-29 + HU-42), en una sola llamada. |

## Metadata y salud

| Método | Ruta                | Acceso   | Descripción                                                                                                          |
|--------|-----------------------|-----------|---------------------------------------------------------------------------------------------------------------------|
| `GET`  | `/version`             | Público   | Versión, commit, rama y fecha de build del artefacto en ejecución. `unknown` si se arranca sin el goal `build-info`.  |
| `GET`  | `/actuator/health`     | Público   | Estado de salud de la aplicación (`{"status":"UP"}`).                                                                 |

## Almacenamiento de archivos

Todos los entornos usan S3 por defecto (`DOCURURAL_STORAGE_PROVIDER=s3`). El proveedor `local` está disponible para
desarrollo sin conectividad AWS.

| Proveedor | Ruta del archivo                                                  |
|-----------|------------------------------------------------------------------------|
| `s3`      | `{key-prefix}/{año}/{mes}/{uuid}.{ext}` dentro del bucket                  |
| `local`   | `{base-path}/{año}/{mes}/{uuid}.{ext}` en el sistema de archivos             |

En ambos casos, `documents.file_path` persiste solo la ruta relativa `{año}/{mes}/{uuid}.{ext}` para desacoplar el
registro de la ubicación física. El tipo MIME se valida por contenido real (magic bytes) mediante Apache Tika, no por
la extensión del archivo.

Durante la carga se calcula y persiste `file_hash` (SHA-256 en hexadecimal), usado para verificar que el archivo no
fue alterado. Si el cálculo falla, la carga se completa igualmente y el campo queda en `NULL`.

## Formato de errores

Todos los errores siguen la siguiente estructura (`ApiErrorResponseDto`):

```json
{
  "timestamp": "2026-05-07T10:30:00",
  "status": 400,
  "error": "Bad Request",
  "message": "Descripción legible del error",
  "fieldErrors": {
    "campo": "mensaje de validación"
  }
}
```

> `fieldErrors` solo aparece en errores de validación (HTTP 400).
