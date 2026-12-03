# Feature Specification: Aprobación de documento (visto bueno digital)

**Feature Branch**: `feature/hu-37`

**Created**: 2026-12-02

**Status**: Draft

**Input**: User description: "Con base en @docs/DocuRural_HU_v2.0_FlujoAprobacion_v1_1.md , implementa la HU-37."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - El aprobador da su visto bueno a un documento en revisión (Priority: P1)

Un usuario con permiso de aprobar (HU-32) revisa un documento que su autor envió a revisión
(HU-35). Si cumple lo requerido, lo aprueba, opcionalmente con un comentario. El documento pasa a
"Aprobado" y queda registrado el visto bueno: quién aprobó, cuándo, su comentario y la huella
SHA-256 del archivo vigente en ese momento, para poder demostrar después que el archivo aprobado
es el mismo que se consulta.

**Why this priority**: es la salida principal del estado En revisión y el momento en que un
documento se vuelve oficial (RF-07). Sin aprobación, el flujo no produce documentos oficiales.

**Independent Test**: con un documento En revisión cargado por un EDITOR A, aprobarlo como EDITOR B
con permiso de aprobar y un comentario; verificar que queda Aprobado, que existe el evento de
aprobación con aprobador, fecha, comentario y huella del archivo, y que la bitácora registra
APPROVE_DOC.

**Acceptance Scenarios**:

1. **Given** un documento En revisión cargado por el EDITOR A, **When** el EDITOR B, activo y con
   permiso de aprobar, lo aprueba, **Then** el estado del flujo cambia de En revisión (IN_REVIEW) a
   Aprobado (APPROVED).
2. **Given** esa aprobación con un comentario, **When** se consulta el registro del flujo del
   documento, **Then** existe un evento "Aprobado" (APPROVED) con el aprobador, la fecha y hora, el
   comentario, el ciclo de revisión vigente y la huella SHA-256 que tenía el archivo en ese momento.
3. **Given** una aprobación sin comentario (o con un comentario vacío o solo de espacios),
   **When** se procesa, **Then** se completa igual y el evento queda registrado sin comentario.
4. **Given** un documento En revisión sin huella registrada (cargado antes de HU-30), **When** se
   aprueba, **Then** la aprobación se completa igual, el evento queda sin huella y la respuesta
   indica "Sin hash disponible".
5. **Given** una aprobación exitosa, **When** se consulta la bitácora de actividad, **Then** existe
   una entrada con la acción APPROVE_DOC asociada al documento y al aprobador.
6. **Given** una aprobación exitosa, **When** se revisa la respuesta, **Then** incluye el mensaje
   "Documento aprobado", el nuevo estado, el aprobador, la fecha y hora y la huella registrada.
7. **Given** un comentario de más de 1000 caracteres, **When** se intenta aprobar, **Then** el
   sistema rechaza la solicitud por validación, el documento sigue En revisión y no se registra
   ningún evento ni entrada APPROVE_DOC.
8. **Given** un documento recién aprobado, **When** lo consulta cualquier usuario con acceso según
   la sensibilidad (HU-29), **Then** el documento le es visible como documento oficial (HU-42).

---

### User Story 2 - Solo un aprobador autorizado, distinto del autor, puede aprobar (Priority: P1)

La aprobación es un control: solo la ejercen las personas que el ADMIN designó como aprobadoras,
nunca sobre documentos que ellas mismas cargaron, y sobre documentos RESTRICTED o CONFIDENTIAL
solo si además son ADMIN. El permiso se comprueba en cada solicitud contra los datos vigentes, de
modo que retirarlo surte efecto de inmediato.

**Why this priority**: sin separación de funciones (D-03) el autor podría aprobar su propio
documento y el visto bueno no tendría valor de control.

**Independent Test**: con un documento En revisión cargado por un aprobador A, intentar aprobarlo
como A (rechazo por autoría), como un EDITOR sin permiso, como un ADMIN sin permiso y como un
READER (rechazos por permiso); luego retirar el permiso a un aprobador con sesión vigente e
intentar aprobar (rechazo inmediato).

**Acceptance Scenarios**:

1. **Given** un documento En revisión cargado por un usuario con permiso de aprobar, **When** ese
   mismo usuario intenta aprobarlo, **Then** el sistema rechaza la solicitud por falta de permisos
   con el mensaje "No puede aprobar un documento que usted mismo cargó" y el documento sigue En
   revisión.
2. **Given** un documento En revisión, **When** un EDITOR sin permiso de aprobar intenta aprobarlo,
   **Then** el sistema rechaza la solicitud con el mensaje "No tiene permisos para aprobar
   documentos".
3. **Given** un documento En revisión, **When** un ADMIN sin permiso de aprobar intenta aprobarlo,
   **Then** recibe el mismo rechazo "No tiene permisos para aprobar documentos" (el rol ADMIN no
   otorga el permiso).
4. **Given** un aprobador con sesión vigente al que el ADMIN acaba de retirar el permiso, **When**
   intenta aprobar, **Then** el sistema rechaza la solicitud con "No tiene permisos para aprobar
   documentos", sin esperar a que su sesión caduque.
5. **Given** cualquier documento, **When** un READER intenta aprobarlo, **Then** el sistema
   rechaza la solicitud por falta de permisos y el documento no cambia.
6. **Given** un documento En revisión RESTRICTED o CONFIDENTIAL, **When** un EDITOR con permiso de
   aprobar intenta aprobarlo, **Then** el sistema responde "No tiene permisos para acceder a este
   documento" y registra ACCESS_DENIED, igual que en cualquier acceso directo por identificador.
7. **Given** un documento En revisión RESTRICTED o CONFIDENTIAL cargado por otro usuario, **When**
   un ADMIN con permiso de aprobar lo aprueba, **Then** la aprobación se completa.

---

### User Story 3 - Aprobación concurrente o sobre un documento que no está en revisión (Priority: P2)

Si el documento ya fue aprobado o devuelto por otra persona, o no está en revisión, la aprobación
se rechaza indicando al usuario que actualice la pantalla, sin alterar el documento ni duplicar
el visto bueno.

**Why this priority**: varios aprobadores pueden revisar a la vez el mismo documento; sin esta
regla quedarían dos vistos buenos o una aprobación encima de una devolución.

**Independent Test**: aprobar un documento En revisión y repetir la aprobación con otro aprobador;
verificar que la segunda se rechaza y que hay un solo evento APPROVED. Repetir con documentos en
Borrador, Sin flujo y Archivados.

**Acceptance Scenarios**:

1. **Given** un documento que otro aprobador ya aprobó, **When** un segundo aprobador intenta
   aprobarlo, **Then** el sistema rechaza la solicitud por conflicto de estado con el mensaje "El
   documento ya fue procesado por otro usuario. Actualice la pantalla".
2. **Given** dos solicitudes de aprobación simultáneas sobre el mismo documento En revisión, de
   dos aprobadores distintos, **When** se procesan, **Then** exactamente una se completa y la otra
   recibe el rechazo por conflicto de estado; queda un solo evento APPROVED y una sola entrada
   APPROVE_DOC.
3. **Given** un documento en Borrador (por ejemplo, porque otro aprobador lo devolvió), Sin flujo
   (NOT_REQUIRED) o Archivado, **When** un aprobador autorizado intenta aprobarlo, **Then** el
   sistema responde con el mismo rechazo por conflicto de estado y el documento no cambia.
4. **Given** un documento eliminado lógicamente o inexistente, **When** se intenta aprobarlo,
   **Then** el sistema responde que el documento no existe, igual que en las demás operaciones
   sobre documentos.

---

### Edge Cases

- El aprobador es el único usuario con permiso y es el autor: no puede aprobar; el documento sigue
  En revisión hasta que el ADMIN designe otro aprobador (la advertencia ya se dio en HU-31).
- El documento lo envió a revisión un ADMIN en nombre del autor: la regla de autoría se evalúa
  sobre quien cargó el documento, no sobre quien lo envió. Ese ADMIN, si tiene permiso y no es el
  autor, puede aprobarlo.
- Al aprobador se le cambió el rol a READER: el permiso se le retiró automáticamente (HU-32) y,
  además, los READER nunca aprueban.
- Aprobador desactivado con un token aún vigente: no cuenta como aprobador activo y su solicitud se
  rechaza con "No tiene permisos para aprobar documentos".
- La categoría dejó de requerir aprobación o fue desactivada después del envío: la aprobación se
  permite igual; el documento continúa su flujo normal (HU-31, criterio 5).
- El archivo físico no está disponible en disco: la aprobación no lo lee; registra la huella
  almacenada en el documento.
- Falla el registro en la bitácora de actividad: la aprobación se completa igualmente (auditoría
  no intrusiva). Falla el registro del evento del flujo: la aprobación entera se revierte, porque
  el visto bueno es parte del trámite y no una auditoría accesoria.
- El comentario contiene solo espacios: se trata como ausente.
- Un aprobador sin permiso intenta aprobar un documento que ya no está En revisión: recibe el
  rechazo por permiso, no el de conflicto de estado (el permiso se evalúa antes que el estado).
- No se envía notificación al autor (las notificaciones llegan en la v2.1).

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: El sistema MUST permitir aprobar un documento cuyo estado del flujo sea En revisión
  (IN_REVIEW), cambiándolo a Aprobado (APPROVED).
- **FR-002**: Una vez comprobado que el documento existe, y antes de las demás comprobaciones, el
  sistema MUST aplicar la
  misma regla de acceso directo por identificador que la consulta del documento (sensibilidad de
  HU-29 y estado del flujo de HU-42): si el usuario no puede ver el documento, MUST responder "No
  tiene permisos para acceder a este documento" y registrar ACCESS_DENIED, sin revelar más
  información. Con ello, un documento RESTRICTED o CONFIDENTIAL solo puede aprobarlo un ADMIN.
- **FR-003**: Solo MUST poder aprobar un usuario activo, con rol ADMIN o EDITOR y con el permiso
  "Puede aprobar documentos". El permiso y el estado activo MUST comprobarse contra los datos
  vigentes en cada solicitud, no contra la sesión. Si no se cumple, el sistema MUST rechazar la
  solicitud por falta de permisos con el mensaje "No tiene permisos para aprobar documentos"; un
  READER MUST recibir el rechazo por rol vigente para operaciones de escritura.
- **FR-004**: Un usuario MUST NOT aprobar un documento que él mismo cargó, aunque tenga el permiso
  y sea ADMIN. El sistema MUST rechazar la solicitud por falta de permisos con el mensaje "No puede
  aprobar un documento que usted mismo cargó".
- **FR-005**: Tras el rechazo por rol de los READER, las comprobaciones MUST evaluarse en este
  orden: documento existente, acceso
  (FR-002), permiso de aprobar (FR-003), autoría (FR-004) y estado del flujo (FR-006).
- **FR-006**: Si el documento no está En revisión en el momento de procesar la aprobación
  (incluido el caso de que otro usuario lo haya aprobado o devuelto antes), el sistema MUST
  rechazar la solicitud por conflicto de estado con el mensaje "El documento ya fue procesado por
  otro usuario. Actualice la pantalla", sin modificar el documento ni registrar eventos.
- **FR-007**: Ante solicitudes simultáneas de aprobación sobre el mismo documento, el sistema MUST
  garantizar que solo una cambie el estado; las demás MUST recibir el rechazo de FR-006.
- **FR-008**: Un documento inexistente o eliminado lógicamente MUST responder como documento no
  encontrado, igual que las demás operaciones sobre documentos.
- **FR-009**: La aprobación MAY incluir un comentario opcional de hasta 1000 caracteres. Un
  comentario de más de 1000 caracteres MUST rechazarse por validación sin cambiar el documento; un
  comentario vacío o solo de espacios MUST tratarse como ausente.
- **FR-010**: Cada aprobación exitosa MUST registrar un evento del flujo de tipo APPROVED (el
  visto bueno) con: el documento, el número de ciclo vigente (la aprobación no abre ciclo nuevo),
  el aprobador, la fecha y hora, el comentario (si existe) y la huella SHA-256 del archivo vigente
  en ese momento. Si el documento no tiene huella, el evento MUST registrarse sin ella. El cambio
  de estado y el evento MUST confirmarse juntos o no confirmarse ninguno.
- **FR-011**: Cada aprobación exitosa MUST registrar en la bitácora de actividad la acción
  APPROVE_DOC asociada al documento y al aprobador. Un fallo de la bitácora MUST NOT impedir la
  aprobación.
- **FR-012**: La respuesta de la aprobación MUST incluir el identificador del documento, su nuevo
  estado del flujo (APPROVED), el número de ciclo, el aprobador, la fecha y hora de aprobación, el
  comentario (si existe) y la huella registrada o, si no la hay, la indicación "Sin hash
  disponible", junto con el mensaje externalizado "Documento aprobado".
- **FR-013**: Aprobar MUST NOT modificar el archivo, su huella, los metadatos, la sensibilidad, la
  categoría ni el contador de ciclos del documento; solo su estado del flujo.
- **FR-014**: Todos los mensajes nuevos (permiso de aprobar, autoría, conflicto de estado, sin
  huella disponible, confirmación) MUST externalizarse como el resto de mensajes del sistema.
- **FR-015**: Retirar después el permiso a un aprobador MUST NOT alterar los vistos buenos que ya
  registró (registro solo de adición, HU-32 criterio 7).
- **FR-016**: Los documentos Sin flujo (NOT_REQUIRED) MUST conservar el comportamiento del MVP: no
  se pueden aprobar y ninguna otra operación cambia para ellos.

### Key Entities *(include if feature involves data)*

- **Documento**: su estado del flujo pasa de En revisión a Aprobado; aporta su autor (quien lo
  cargó), su sensibilidad, su ciclo de revisión vigente y su huella SHA-256. No cambia nada más.
- **Evento del flujo de aprobación** (ya existe desde HU-35): esta historia empieza a generar el
  tipo APPROVED, que es el visto bueno digital, y usa por primera vez la huella del archivo en el
  momento del evento.
- **Usuario aprobador**: aporta su rol, su estado activo y su permiso "Puede aprobar documentos",
  leídos en cada solicitud.
- **Entrada de bitácora de actividad**: nueva acción APPROVE_DOC.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Un aprobador aprueba un documento en revisión en una sola acción y ve de inmediato la
  confirmación con el estado "Aprobado" y los datos de su visto bueno.
- **SC-002**: El 100% de las aprobaciones exitosas dejan exactamente un visto bueno con aprobador,
  fecha, ciclo y huella del archivo (o la constancia de que no la había), y una entrada APPROVE_DOC.
- **SC-003**: Ningún autor logra aprobar su propio documento y ningún usuario sin permiso vigente
  logra aprobar, ni siquiera llamando directamente al servicio ni con una sesión anterior al retiro
  del permiso.
- **SC-004**: Ante aprobaciones repetidas o simultáneas del mismo documento, queda un solo visto
  bueno registrado.
- **SC-005**: Para todo documento aprobado con huella, la huella del visto bueno coincide con la
  huella del archivo que el sistema sirve al descargarlo.
- **SC-006**: Los documentos Sin flujo no cambian en nada observable para el usuario respecto al
  MVP.

## Assumptions

- HU-30, HU-31, HU-32, HU-33, HU-35 y HU-42 ya están implementadas y se reutilizan: el estado del
  flujo, el contador de ciclos, el permiso de aprobar, la huella SHA-256, la regla única de
  visibilidad y el registro de eventos del flujo (con el tipo APPROVED y el campo de huella ya
  previstos) existen; esta historia no requiere cambios de esquema.
- El botón "Aprobar", sus condiciones de visibilidad (criterio 1) y la ventana de confirmación
  (criterio 2) son responsabilidad del cliente web. El backend aplica las mismas reglas con
  independencia de la interfaz (criterio 8).
- Mostrar el visto bueno en la ficha del documento y el historial del flujo (criterio 9, "visible
  en la ficha (HU-41)") corresponde a HU-41 y queda fuera de alcance; esta historia lo registra y
  lo devuelve en la respuesta de la aprobación. La fecha del último envío que expone la ficha (HU-35)
  deja de mostrarse al salir el documento de En revisión, como ya establece esa historia.
- El bloqueo del documento aprobado ("quedará bloqueado y no podrá modificarse") corresponde a
  HU-40 y queda fuera de alcance; esta historia MUST NOT añadir bloqueos parciales por estado.
- Condición de despliegue: HU-33, HU-35, HU-37, HU-38 y HU-40 forman una unidad (sección 9.3 del
  documento de HU); esta historia MUST NOT desplegarse a producción antes que HU-38 y HU-40.
- El visto bueno es un registro de aprobación, no una firma electrónica con validez legal en los
  términos de la Ley 527/1999.
- El orden de comprobaciones (permiso antes que estado) se elige para no revelar a usuarios sin
  permiso el estado de un documento y para que el rechazo por conflicto solo lo vea quien podría
  haber aprobado.
- No hay notificaciones en la v2.0; la aprobación no avisa al autor.
- Los cambios de esta historia deben quedar en `CHANGELOG.md` como establece la constitución.
