# Feature Specification: Devolución de documento con observaciones

**Feature Branch**: `feature/hu-38`

**Created**: 2026-12-03

**Status**: Draft

**Input**: User description: "Con base en @docs/DocuRural_HU_v2.0_FlujoAprobacion_v1_1.md , implementa la HU-38."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - El aprobador devuelve al autor un documento que no cumple (Priority: P1)

Un usuario con permiso de aprobar (HU-32) revisa un documento que su autor envió a revisión
(HU-35). Si no cumple lo requerido, lo devuelve con observaciones obligatorias que explican qué debe
corregirse. El documento vuelve a "Borrador" para que el autor corrija metadatos, reemplace el
archivo y lo envíe de nuevo, y la devolución queda registrada en el historial del trámite.

**Why this priority**: es la segunda y única otra salida del estado En revisión (D-03). Sin
devolución, un documento que no cumple queda En revisión sin salida o tendría que aprobarse igual.

**Independent Test**: con un documento En revisión cargado por un EDITOR A, devolverlo como EDITOR B
con permiso de aprobar y observaciones válidas; verificar que queda en Borrador, que existe el
evento de devolución con usuario, fecha, ciclo y observaciones, que la bitácora registra RETURN_DOC
y que el autor puede volver a enviarlo a revisión, abriendo un ciclo nuevo.

**Acceptance Scenarios**:

1. **Given** un documento En revisión cargado por el EDITOR A, **When** el EDITOR B, activo y con
   permiso de aprobar, lo devuelve con observaciones de entre 10 y 1000 caracteres, **Then** el
   estado del flujo cambia de En revisión (IN_REVIEW) a Borrador (DRAFT).
2. **Given** esa devolución, **When** se consulta el registro del flujo del documento, **Then**
   existe un evento "Devuelto" (RETURNED) con el usuario que devolvió, la fecha y hora, las
   observaciones y el ciclo de revisión vigente.
3. **Given** una devolución exitosa, **When** se consulta la bitácora de actividad, **Then** existe
   una entrada con la acción RETURN_DOC asociada al documento y al usuario que devolvió.
4. **Given** una devolución exitosa, **When** se revisa la respuesta, **Then** incluye el mensaje
   "Documento devuelto al autor con sus observaciones", el nuevo estado, el ciclo, quién devolvió,
   la fecha y hora y las observaciones registradas.
5. **Given** un documento devuelto, **When** su autor lo envía otra vez a revisión (HU-35),
   **Then** el envío se acepta, el ciclo de revisión se incrementa y los eventos del ciclo anterior
   (envío y devolución) se conservan.
6. **Given** un documento devuelto, **When** lo consultan su autor, los aprobadores o un ADMIN,
   **Then** lo siguen viendo como borrador; los demás usuarios no lo ven (HU-42).

---

### User Story 2 - Las observaciones son obligatorias y útiles (Priority: P1)

Una devolución sin explicación deja al autor sin saber qué corregir. El sistema exige
observaciones con una extensión mínima y rechaza la devolución si no se cumplen, sin cambiar el
documento.

**Why this priority**: las observaciones son lo que distingue una devolución de un rechazo sin
trazabilidad (D-03: "observaciones obligatorias").

**Independent Test**: intentar devolver un documento En revisión sin observaciones, con solo
espacios, con 9 caracteres y con 1001 caracteres; verificar cada rechazo y que el documento sigue
En revisión sin eventos nuevos. Repetir con 10 y con 1000 caracteres y verificar que se acepta.

**Acceptance Scenarios**:

1. **Given** un documento En revisión, **When** un aprobador autorizado intenta devolverlo sin
   observaciones, con observaciones vacías o solo con espacios, **Then** el sistema rechaza la
   solicitud por validación con el mensaje "Debe indicar el motivo de la devolución".
2. **Given** un documento En revisión, **When** las observaciones tienen menos de 10 caracteres
   (sin contar espacios al inicio y al final), **Then** el sistema rechaza la solicitud por
   validación con el mensaje "Las observaciones deben tener al menos 10 caracteres".
3. **Given** un documento En revisión, **When** las observaciones superan 1000 caracteres,
   **Then** el sistema rechaza la solicitud por validación con un mensaje que indica el máximo.
4. **Given** cualquiera de los rechazos anteriores, **When** se consulta el documento, **Then**
   sigue En revisión y no se registró ningún evento ni entrada RETURN_DOC.
5. **Given** observaciones con espacios al inicio o al final, **When** la devolución se acepta,
   **Then** se registran sin esos espacios.

---

### User Story 3 - Solo un aprobador autorizado, distinto del autor, puede devolver (Priority: P1)

Devolver exige las mismas condiciones que aprobar (HU-37): usuario activo con permiso de aprobar
vigente, que no sea el autor, y ADMIN si el documento es RESTRICTED o CONFIDENTIAL. Los rechazos
usan los mismos mensajes que la aprobación.

**Why this priority**: sin estas reglas, el autor podría devolverse y reenviarse su propio
documento, o un usuario sin permiso podría bloquear trámites ajenos.

**Independent Test**: con un documento En revisión cargado por un aprobador A, intentar devolverlo
como A (rechazo por autoría), como un EDITOR sin permiso, como un ADMIN sin permiso y como un
READER (rechazos por permiso); retirar el permiso a un aprobador con sesión vigente e intentar
devolver (rechazo inmediato).

**Acceptance Scenarios**:

1. **Given** un documento En revisión cargado por un usuario con permiso de aprobar, **When** ese
   mismo usuario intenta devolverlo, **Then** el sistema rechaza la solicitud por falta de permisos
   con el mensaje "No puede aprobar un documento que usted mismo cargó" y el documento sigue En
   revisión.
2. **Given** un documento En revisión, **When** un EDITOR o un ADMIN sin permiso de aprobar intenta
   devolverlo, **Then** el sistema rechaza la solicitud con el mensaje "No tiene permisos para
   aprobar documentos".
3. **Given** un aprobador con sesión vigente al que el ADMIN acaba de retirar el permiso, o que fue
   desactivado, **When** intenta devolver, **Then** recibe el mismo rechazo sin esperar a que su
   sesión caduque.
4. **Given** cualquier documento, **When** un READER intenta devolverlo, **Then** el sistema
   rechaza la solicitud por falta de permisos y el documento no cambia.
5. **Given** un documento En revisión RESTRICTED o CONFIDENTIAL, **When** un EDITOR con permiso de
   aprobar intenta devolverlo, **Then** el sistema responde "No tiene permisos para acceder a este
   documento" y registra ACCESS_DENIED, igual que en cualquier acceso directo por identificador.
6. **Given** un documento En revisión RESTRICTED o CONFIDENTIAL cargado por otro usuario, **When**
   un ADMIN con permiso de aprobar lo devuelve con observaciones válidas, **Then** la devolución se
   completa.

---

### User Story 4 - Devolución concurrente o sobre un documento que no está en revisión (Priority: P2)

Si el documento ya fue aprobado o devuelto por otra persona, o no está en revisión, la devolución
se rechaza indicando al usuario que actualice la pantalla, sin alterar el documento ni duplicar
eventos.

**Why this priority**: varios aprobadores pueden revisar a la vez; sin esta regla podría quedar una
devolución encima de una aprobación o dos devoluciones del mismo ciclo.

**Independent Test**: devolver un documento En revisión y repetir la devolución con otro
aprobador; verificar el rechazo y un solo evento RETURNED. Aprobar un documento y luego intentar
devolverlo. Repetir con documentos en Borrador, Sin flujo y Archivados.

**Acceptance Scenarios**:

1. **Given** un documento que otro aprobador ya aprobó o devolvió, **When** un segundo aprobador
   intenta devolverlo, **Then** el sistema rechaza la solicitud por conflicto de estado con el
   mensaje "El documento ya fue procesado por otro usuario. Actualice la pantalla".
2. **Given** dos solicitudes simultáneas sobre el mismo documento En revisión (dos devoluciones, o
   una aprobación y una devolución) de aprobadores distintos, **When** se procesan, **Then**
   exactamente una se completa y la otra recibe el rechazo por conflicto de estado; el ciclo queda
   con un solo evento de resolución (APPROVED o RETURNED).
3. **Given** un documento en Borrador, Sin flujo (NOT_REQUIRED), Aprobado o Archivado, **When** un
   aprobador autorizado intenta devolverlo, **Then** el sistema responde con el mismo rechazo por
   conflicto de estado y el documento no cambia.
4. **Given** un documento eliminado lógicamente o inexistente, **When** se intenta devolverlo,
   **Then** el sistema responde que el documento no existe, igual que en las demás operaciones
   sobre documentos.

---

### Edge Cases

- El documento lo envió a revisión un ADMIN en nombre del autor: la regla de autoría se evalúa
  sobre quien cargó el documento, no sobre quien lo envió.
- El único aprobador es el autor: no puede devolverlo; el documento sigue En revisión hasta que el
  ADMIN designe otro aprobador (la advertencia ya se dio en HU-31).
- Al aprobador se le cambió el rol a READER: el permiso se le retiró automáticamente (HU-32) y los
  READER nunca devuelven.
- La categoría dejó de requerir aprobación o fue desactivada después del envío: la devolución se
  permite igual; el documento continúa su flujo normal (HU-31, criterio 5).
- Un documento devuelto varias veces: cada devolución queda en su propio ciclo; nunca se
  sobrescriben las observaciones anteriores.
- Falla el registro en la bitácora de actividad: la devolución se completa igualmente (auditoría no
  intrusiva). Falla el registro del evento del flujo: la devolución entera se revierte, porque las
  observaciones son parte del trámite.
- Un usuario sin permiso intenta devolver un documento que ya no está En revisión: recibe el
  rechazo por permiso, no el de conflicto de estado (el permiso se evalúa antes que el estado).
- Las observaciones no válidas se rechazan antes de cualquier otra comprobación, como cualquier
  validación de datos de entrada.
- No se envía notificación al autor (las notificaciones llegan en la v2.1).

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: El sistema MUST permitir devolver un documento cuyo estado del flujo sea En revisión
  (IN_REVIEW), cambiándolo a Borrador (DRAFT).
- **FR-002**: La devolución MUST incluir observaciones obligatorias. Tras quitar los espacios al
  inicio y al final: si quedan vacías o no se envían, el sistema MUST rechazar la solicitud por
  validación con "Debe indicar el motivo de la devolución"; si tienen menos de 10 caracteres, con
  "Las observaciones deben tener al menos 10 caracteres"; si superan 1000 caracteres, con un
  mensaje que indique el máximo. Ningún rechazo de validación MUST cambiar el documento.
- **FR-003**: Una vez comprobado que el documento existe, el sistema MUST aplicar la misma regla de
  acceso directo por identificador que la consulta del documento (sensibilidad de HU-29 y estado
  del flujo de HU-42): si el usuario no puede ver el documento, MUST responder "No tiene permisos
  para acceder a este documento" y registrar ACCESS_DENIED, sin revelar más información.
- **FR-004**: Solo MUST poder devolver un usuario activo, con rol ADMIN o EDITOR y con el permiso
  "Puede aprobar documentos", comprobados contra los datos vigentes en cada solicitud. Si no se
  cumple, el sistema MUST rechazar la solicitud con "No tiene permisos para aprobar documentos"; un
  READER MUST recibir el rechazo por rol vigente para operaciones de escritura.
- **FR-005**: Un usuario MUST NOT devolver un documento que él mismo cargó, aunque tenga el permiso
  y sea ADMIN; el sistema MUST rechazarlo con "No puede aprobar un documento que usted mismo
  cargó" (mismo mensaje que HU-37, según HU-38 criterio 6).
- **FR-006**: Tras el rechazo por rol de los READER y la validación de las observaciones, las
  comprobaciones MUST evaluarse en el mismo orden que la aprobación: documento existente, acceso
  (FR-003), permiso (FR-004), autoría (FR-005) y estado del flujo (FR-007).
- **FR-007**: Si el documento no está En revisión al procesar la devolución (incluido que otro
  usuario lo haya aprobado o devuelto antes), el sistema MUST rechazar la solicitud por conflicto
  de estado con "El documento ya fue procesado por otro usuario. Actualice la pantalla", sin
  modificar el documento ni registrar eventos.
- **FR-008**: Ante solicitudes simultáneas de aprobación o devolución sobre el mismo documento, el
  sistema MUST garantizar que solo una cambie el estado; las demás MUST recibir el rechazo de
  FR-007.
- **FR-009**: Un documento inexistente o eliminado lógicamente MUST responder como documento no
  encontrado, igual que las demás operaciones sobre documentos.
- **FR-010**: Cada devolución exitosa MUST registrar un evento del flujo de tipo RETURNED con: el
  documento, el número de ciclo vigente (la devolución no abre ni incrementa el ciclo), el usuario
  que devolvió, la fecha y hora y las observaciones. El cambio de estado y el evento MUST
  confirmarse juntos o no confirmarse ninguno.
- **FR-011**: Cada devolución exitosa MUST registrar en la bitácora de actividad la acción
  RETURN_DOC asociada al documento y al usuario que devolvió. Un fallo de la bitácora MUST NOT
  impedir la devolución.
- **FR-012**: La respuesta MUST incluir el identificador del documento, su nuevo estado (DRAFT), el
  número de ciclo, quién devolvió, la fecha y hora y las observaciones, junto con el mensaje
  externalizado "Documento devuelto al autor con sus observaciones".
- **FR-013**: Devolver MUST NOT modificar el archivo, su huella, los metadatos, la sensibilidad, la
  categoría ni el contador de ciclos; solo el estado del flujo. El siguiente envío a revisión
  (HU-35) MUST seguir aceptándose desde el estado Borrador resultante e incrementar el ciclo.
- **FR-014**: Todos los mensajes nuevos (observaciones obligatorias, mínimo, máximo, confirmación)
  MUST externalizarse como el resto de mensajes del sistema; los mensajes de permiso, autoría y
  conflicto MUST reutilizar los de HU-37.
- **FR-015**: Los documentos Sin flujo (NOT_REQUIRED) MUST conservar el comportamiento del MVP: no
  se pueden devolver y ninguna otra operación cambia para ellos.

### Key Entities *(include if feature involves data)*

- **Documento**: su estado del flujo pasa de En revisión a Borrador; aporta su autor, su
  sensibilidad y su ciclo vigente. No cambia nada más.
- **Evento del flujo de aprobación** (existe desde HU-35): esta historia empieza a generar el tipo
  RETURNED, con las observaciones como comentario obligatorio.
- **Usuario aprobador**: aporta su rol, su estado activo y su permiso "Puede aprobar documentos",
  leídos en cada solicitud.
- **Entrada de bitácora de actividad**: nueva acción RETURN_DOC.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Un aprobador devuelve un documento en revisión en una sola acción y ve de inmediato la
  confirmación con el estado "Borrador" y sus observaciones registradas.
- **SC-002**: El 100% de las devoluciones exitosas dejan exactamente un evento de devolución con
  usuario, fecha, ciclo y observaciones de al menos 10 caracteres, y una entrada RETURN_DOC.
- **SC-003**: Ningún autor logra devolver su propio documento y ningún usuario sin permiso vigente
  logra devolver, ni siquiera llamando directamente al servicio o con una sesión anterior al retiro
  del permiso.
- **SC-004**: Ante resoluciones repetidas o simultáneas (aprobar o devolver) del mismo documento,
  cada ciclo de revisión queda con una sola resolución registrada.
- **SC-005**: El 100% de los documentos devueltos pueden reenviarse a revisión por su autor, y el
  historial conserva todos los ciclos anteriores.
- **SC-006**: Los documentos Sin flujo no cambian en nada observable para el usuario respecto al
  MVP.

## Assumptions

- HU-31, HU-32, HU-33, HU-35, HU-37 y HU-42 ya están implementadas y se reutilizan: el estado del
  flujo, el contador de ciclos, el permiso de aprobar, la regla única de visibilidad, el bloqueo de
  la fila para transiciones concurrentes, las comprobaciones de HU-37 y el registro de eventos del
  flujo (con el tipo RETURNED ya previsto). Esta historia no requiere cambios de esquema.
- El botón "Devolver con observaciones", sus condiciones de visibilidad (criterio 1) y los mensajes
  de la ventana (criterio 2) son responsabilidad del cliente web; el backend aplica las mismas
  validaciones con independencia de la interfaz.
- Mostrar destacadas en la ficha las observaciones de la última devolución (criterio 4, "HU-41")
  corresponde a HU-41 y queda fuera de alcance; esta historia las registra y las devuelve en la
  respuesta de la devolución.
- Las acciones que el autor podrá hacer sobre el borrador (criterio 5): volver a enviar (HU-35) ya
  existe; editar metadatos (HU-13) sigue la regla vigente; reemplazar el archivo corresponde a
  HU-34 (entrega 1.3.0) y los bloqueos por estado a HU-40.
- Las observaciones se consideran a partir del texto sin espacios al inicio y al final; la longitud
  se mide en caracteres.
- Condición de despliegue: HU-33, HU-35, HU-37, HU-38 y HU-40 forman una unidad (sección 9.3 del
  documento de HU); esta historia MUST NOT desplegarse a producción antes que HU-40.
- No hay notificaciones en la v2.0; la devolución no avisa al autor.
- Los cambios de esta historia deben quedar en `CHANGELOG.md` como establece la constitución.
