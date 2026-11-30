# Feature Specification: Envío de documento a revisión

**Feature Branch**: `feature/hu-35`

**Created**: 2026-11-29

**Status**: Draft

**Input**: User description: "Con base en @docs/DocuRural_HU_v2.0_FlujoAprobacion_v1_1.md , se requiere implementar la HU-35."

## Clarifications

### Session 2026-11-29

- Q: ¿Cómo se numera el ciclo de revisión en el primer envío de un borrador recién cargado? → A:
  Todo envío suma 1: el primero abre el ciclo 1 y cada reenvío tras una devolución abre el
  siguiente. La frase de la sección 6.3 del documento de HU se lee como el caso de reenvío.
- Q: Mientras no exista HU-40, ¿esta historia bloquea editar, reemplazar o eliminar documentos En
  revisión? → A: No. Se difiere íntegramente a HU-40; En revisión sigue las reglas del MVP y la
  condición de despliegue impide llegar a producción sin HU-40.
- Q: ¿La ficha del documento muestra ya la fecha del último envío o se difiere a HU-41? → A: La
  ficha muestra solo la fecha y hora del último envío, y únicamente mientras el documento está En
  revisión; la nota del autor y el historial completo quedan para HU-41.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - El autor envía su borrador a revisión (Priority: P1)

Un editor cargó un documento en una categoría que requiere aprobación (HU-33) y quedó en
Borrador. Cuando lo considera listo, lo envía a revisión, opcionalmente con una nota para el
revisor. El documento pasa a "En revisión", queda constancia del envío (quién, cuándo y la nota)
y la ficha muestra el nuevo estado y la fecha de envío.

**Why this priority**: es la única salida del estado Borrador hacia la aprobación (RF-07). Sin
envío, ningún documento llega nunca a revisión, aprobación ni devolución (HU-37/HU-38).

**Independent Test**: cargar un documento en una categoría con aprobación, enviarlo a revisión
como su autor con una nota y verificar que queda En revisión, que existe el evento de envío con
usuario, fecha y nota, que la bitácora registra SUBMIT_DOC y que la ficha muestra el estado y la
fecha de envío.

**Acceptance Scenarios**:

1. **Given** un documento en Borrador cargado por un EDITOR, **When** ese mismo EDITOR lo envía a
   revisión, **Then** el estado del flujo cambia de Borrador (DRAFT) a En revisión (IN_REVIEW).
2. **Given** ese envío con una nota para el revisor, **When** se consulta el registro del flujo
   del documento, **Then** existe un evento "Enviado a revisión" (SUBMITTED) con el usuario que
   envió, la fecha y hora y el texto de la nota.
3. **Given** un envío sin nota (o con una nota vacía o solo de espacios), **When** se procesa,
   **Then** se completa igual y el evento queda registrado sin nota.
4. **Given** un envío exitoso, **When** se consulta la bitácora de actividad, **Then** existe una
   entrada con la acción SUBMIT_DOC asociada al documento y al usuario que envió.
5. **Given** un envío exitoso, **When** se revisa la respuesta y, después, la ficha del documento,
   **Then** ambas indican el estado En revisión y la fecha y hora del envío.
6. **Given** una nota de más de 500 caracteres, **When** se intenta enviar, **Then** el sistema
   rechaza la solicitud por validación, el documento sigue en Borrador y no se registra ningún
   evento ni entrada SUBMIT_DOC.

---

### User Story 2 - Solo el autor o un ADMIN pueden enviar (Priority: P1)

El envío a revisión es una decisión del autor del documento. Un ADMIN también puede hacerlo
(por ejemplo, si el autor ya no está disponible). Ningún otro usuario puede enviar un documento
ajeno, aunque pueda verlo (por ejemplo, un EDITOR con permiso de aprobar).

**Why this priority**: sin este control, cualquier usuario podría forzar a revisión un borrador
que su autor aún está corrigiendo.

**Independent Test**: con un documento en Borrador de un EDITOR A, intentar el envío como EDITOR
B (con y sin permiso de aprobar) y como READER, y verificar el rechazo; luego enviarlo como ADMIN
y verificar que pasa a En revisión.

**Acceptance Scenarios**:

1. **Given** un documento en Borrador cargado por el EDITOR A, **When** un ADMIN lo envía a
   revisión, **Then** el envío se completa y el evento SUBMITTED registra al ADMIN como usuario
   que envió.
2. **Given** un documento en Borrador cargado por el EDITOR A, **When** el EDITOR B, que tiene
   permiso de aprobar y por tanto puede ver el borrador (HU-42), intenta enviarlo, **Then** el
   sistema rechaza la solicitud con el mensaje "No tiene permisos para enviar este documento" y
   el documento sigue en Borrador.
3. **Given** cualquier documento, **When** un READER intenta enviarlo, **Then** el sistema
   rechaza la solicitud por falta de permisos y el documento no cambia.
4. **Given** un documento en Borrador que el usuario no puede ver según las reglas de visibilidad
   (HU-29 y HU-42), **When** intenta enviarlo, **Then** el sistema responde "No tiene permisos para
   acceder a este documento" y registra ACCESS_DENIED, igual que en cualquier acceso directo por
   identificador.

---

### User Story 3 - Envío concurrente o sobre un documento que no está en Borrador (Priority: P2)

Si el documento ya no está en Borrador (otro usuario lo envió antes, o nunca entró al flujo), el
envío se rechaza indicando al usuario que actualice la pantalla, sin alterar el documento ni
duplicar eventos.

**Why this priority**: autor y ADMIN pueden actuar a la vez sobre el mismo borrador; sin esta
regla se generarían envíos duplicados y ciclos de revisión mal numerados.

**Independent Test**: enviar un borrador a revisión y repetir el envío; verificar que el segundo
se rechaza, que hay un solo evento SUBMITTED y que el contador de ciclos se incrementó una sola
vez. Repetir con documentos Sin flujo, Aprobados y Archivados.

**Acceptance Scenarios**:

1. **Given** un documento que ya está En revisión, **When** su autor intenta enviarlo otra vez,
   **Then** el sistema rechaza la solicitud por conflicto de estado con el mensaje "El documento
   ya no está en borrador. Actualice la pantalla".
2. **Given** dos solicitudes de envío simultáneas sobre el mismo borrador (autor y ADMIN),
   **When** se procesan, **Then** exactamente una se completa y la otra recibe el rechazo por
   conflicto de estado; queda un solo evento SUBMITTED y una sola entrada SUBMIT_DOC.
3. **Given** un documento Sin flujo (NOT_REQUIRED), Aprobado o Archivado, **When** se intenta
   enviarlo a revisión, **Then** el sistema responde con el mismo rechazo por conflicto de estado
   y el documento no cambia.
4. **Given** un documento eliminado lógicamente o inexistente, **When** se intenta enviarlo,
   **Then** el sistema responde que el documento no existe, igual que en las demás operaciones
   sobre documentos.

---

### User Story 4 - Ciclos de revisión numerados (Priority: P2)

Cada envío a revisión abre un ciclo numerado. El primer envío abre el ciclo 1; si el documento
es devuelto (HU-38) y se vuelve a enviar, el nuevo envío abre el ciclo 2, y así sucesivamente.
Los eventos de ciclos anteriores se conservan.

**Why this priority**: permite al historial (HU-41) agrupar envío, devolución y aprobación por
ronda de revisión, y saber cuántas veces se corrigió un documento antes de aprobarse.

**Independent Test**: enviar un borrador recién cargado (ciclo 0) y verificar que pasa a ciclo 1
y que el evento SUBMITTED pertenece al ciclo 1. Con un documento en Borrador cuyo contador ya es
1 (devuelto), enviarlo y verificar que pasa a 2 y que el evento del ciclo 1 sigue registrado.

**Acceptance Scenarios**:

1. **Given** un documento en Borrador recién cargado (contador de ciclos en 0), **When** se envía
   a revisión, **Then** el contador queda en 1 y el evento SUBMITTED queda asociado al ciclo 1.
2. **Given** un documento en Borrador con contador de ciclos N (fue devuelto N veces), **When** se
   envía de nuevo, **Then** el contador queda en N + 1 y el nuevo evento SUBMITTED queda asociado
   al ciclo N + 1.
3. **Given** un documento reenviado, **When** se consultan sus eventos del flujo, **Then** los
   eventos de los ciclos anteriores siguen presentes y sin modificaciones.

---

### Edge Cases

- La categoría del documento dejó de requerir aprobación después de la carga: el borrador se
  puede enviar igual; continúa su flujo normal (HU-31, criterio 5).
- La categoría del documento fue desactivada: el envío se permite; el estado de la categoría no
  interviene en el flujo del documento.
- No hay ningún aprobador activo, o el único aprobador es el autor: el envío se permite igual; el
  documento queda En revisión a la espera de un aprobador (la advertencia ya se dio en HU-31).
- Un EDITOR autor de un documento RESTRICTED o CONFIDENTIAL en una categoría con flujo no puede
  verlo (HU-29 prevalece, punto abierto P-01, opción a) y por tanto tampoco puede enviarlo: recibe
  el rechazo de acceso y se registra ACCESS_DENIED. Solo un ADMIN puede enviarlo.
- Al autor se le cambió el rol a READER después de cargar: ya no puede enviar (los READER nunca
  envían); un ADMIN puede hacerlo por él.
- Al ADMIN que envía se le aplica la misma regla de estado: solo envía documentos en Borrador.
- Falla el registro en la bitácora de actividad: el envío se completa igualmente (auditoría no
  intrusiva). Falla el registro del evento del flujo: el envío entero se revierte, porque el
  evento es parte del trámite y no una auditoría accesoria.
- La nota contiene solo espacios: se trata como ausente.
- No se envía notificación al revisor (las notificaciones llegan en la v2.1); los aprobadores
  localizan los pendientes con el filtro "En revisión" del listado (HU-42) hasta que exista la
  bandeja (HU-36).

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: El sistema MUST permitir enviar a revisión un documento cuyo estado del flujo sea
  Borrador (DRAFT), cambiándolo a En revisión (IN_REVIEW).
- **FR-002**: Solo MUST poder enviar el documento su autor (el usuario que lo cargó), si es ADMIN
  o EDITOR, o cualquier ADMIN. Cualquier otro ADMIN/EDITOR MUST recibir un rechazo por falta de
  permisos con el mensaje "No tiene permisos para enviar este documento"; un READER MUST recibir
  el rechazo por rol vigente para operaciones de escritura. El permiso de aprobar no otorga la
  facultad de enviar documentos ajenos.
- **FR-003**: Antes de evaluar el permiso de envío, el sistema MUST aplicar la misma regla de
  acceso directo por identificador que la consulta del documento (sensibilidad de HU-29 y estado
  del flujo de HU-42): si el usuario no puede ver el documento, MUST responder "No tiene permisos
  para acceder a este documento" y registrar ACCESS_DENIED, sin revelar más información.
- **FR-004**: Si el documento no está en Borrador en el momento de procesar el envío (incluido el
  caso de que otro usuario lo haya enviado antes), el sistema MUST rechazar la solicitud por
  conflicto de estado con el mensaje "El documento ya no está en borrador. Actualice la pantalla",
  sin modificar el documento ni registrar eventos.
- **FR-005**: Ante solicitudes de envío simultáneas sobre el mismo borrador, el sistema MUST
  garantizar que solo una cambie el estado; las demás MUST recibir el rechazo de FR-004.
- **FR-006**: Un documento inexistente o eliminado lógicamente MUST responder como documento no
  encontrado, igual que las demás operaciones sobre documentos.
- **FR-007**: El envío MAY incluir una nota opcional para el revisor de hasta 500 caracteres. Una
  nota de más de 500 caracteres MUST rechazarse por validación sin cambiar el documento; una nota
  vacía o solo de espacios MUST tratarse como ausente.
- **FR-008**: Cada envío MUST incrementar en 1 el contador de ciclos de revisión del documento: el
  primer envío pasa de 0 a 1 y cada reenvío tras una devolución abre el ciclo siguiente.
- **FR-009**: Cada envío exitoso MUST registrar un evento del flujo de tipo SUBMITTED con: el
  documento, el número de ciclo resultante, el usuario que envió, la fecha y hora del envío y la
  nota (si existe). El cambio de estado, el incremento del ciclo y el evento MUST confirmarse
  juntos o no confirmarse ninguno.
- **FR-010**: El registro de eventos del flujo MUST ser solo de adición: ningún evento ya creado
  se modifica ni se elimina, y los eventos de ciclos anteriores se conservan. Este registro es la
  fuente del historial del flujo que usarán HU-37, HU-38, HU-39 y HU-41, por lo que MUST admitir
  los tipos SUBMITTED, RETURNED, APPROVED, ARCHIVED y METADATA_CHANGED, aunque esta historia solo
  genere SUBMITTED.
- **FR-011**: Cada envío exitoso MUST registrar en la bitácora de actividad la acción SUBMIT_DOC
  asociada al documento y al usuario. Un fallo de la bitácora MUST NOT impedir el envío.
- **FR-012**: La respuesta del envío MUST incluir el identificador del documento, su nuevo estado
  del flujo (IN_REVIEW), el número de ciclo y la fecha y hora del envío, con un mensaje de
  confirmación externalizado.
- **FR-013**: La ficha del documento (consulta por ID) MUST incluir la fecha y hora del último
  envío a revisión cuando el documento esté En revisión, además del estado del flujo que ya expone.
  En cualquier otro estado ese dato MUST ir vacío. La ficha MUST NOT incluir la nota del autor ni
  otros eventos del flujo (corresponden a HU-41).
- **FR-014**: Todos los mensajes nuevos (permiso de envío, conflicto de estado, confirmación)
  MUST externalizarse como el resto de mensajes del sistema.
- **FR-015**: Enviar a revisión MUST NOT modificar el archivo, su huella SHA-256, los metadatos,
  la sensibilidad ni la categoría del documento; solo su estado del flujo y su contador de ciclos.
- **FR-016**: Los documentos Sin flujo (NOT_REQUIRED) MUST conservar el comportamiento del MVP: no
  se pueden enviar a revisión y ninguna otra operación cambia para ellos.

### Key Entities *(include if feature involves data)*

- **Documento**: su estado del flujo pasa de Borrador a En revisión y su contador de ciclos se
  incrementa en cada envío. Ambos campos ya existen (HU-33).
- **Evento del flujo de aprobación** (nuevo): registro inmutable de cada paso del trámite de un
  documento. Atributos: documento, número de ciclo, tipo de evento (SUBMITTED, RETURNED, APPROVED,
  ARCHIVED, METADATA_CHANGED), usuario que lo ejecutó, comentario o nota opcional, huella del
  archivo en el momento del evento (opcional; se usará en APPROVED) y fecha y hora. Se consulta por
  documento y por documento y ciclo.
- **Entrada de bitácora de actividad**: nueva acción SUBMIT_DOC.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: El autor envía un borrador a revisión en una sola acción y ve de inmediato el estado
  "En revisión" y la fecha de envío, sin recargar ni buscar el documento.
- **SC-002**: El 100% de los envíos exitosos dejan exactamente un evento de envío con usuario,
  fecha y ciclo, y una entrada SUBMIT_DOC en la bitácora.
- **SC-003**: Ningún usuario distinto del autor o de un ADMIN logra enviar un documento a
  revisión, ni siquiera llamando directamente al servicio.
- **SC-004**: Ante envíos repetidos o simultáneos del mismo borrador, el documento termina con un
  solo envío registrado y su contador de ciclos incrementado una sola vez.
- **SC-005**: Tras N devoluciones y reenvíos, el documento muestra N + 1 ciclos de envío, cada uno
  con su evento, sin pérdida de los anteriores.
- **SC-006**: Los documentos Sin flujo no cambian en nada observable para el usuario respecto al
  MVP.

## Assumptions

- HU-31, HU-32, HU-33 y HU-42 ya están implementadas y se reutilizan sin cambios: el estado del
  flujo y el contador de ciclos ya existen en el documento, los documentos preexistentes quedaron
  Sin flujo (D-08, v1.1) y la regla única de visibilidad (sensibilidad + estado) ya se aplica al
  acceso directo por identificador.
- Esta historia es la primera que necesita el registro de eventos del flujo (sección 6.4 del
  documento de HU), por lo que lo crea. Las historias posteriores solo añaden tipos de evento en
  uso, no cambian su estructura.
- Los botones y la ventana de confirmación (criterios 1 y 2 de la HU), y ocultar el botón a quien
  no puede enviar (criterio 6), son responsabilidad del cliente web. El backend aplica las mismas
  reglas con independencia de la interfaz.
- El bloqueo de edición, reemplazo y eliminación mientras el documento está En revisión ("Mientras
  esté en revisión no podrá modificarlo") corresponde a HU-40 y queda fuera de alcance. Hasta
  entonces, un documento En revisión sigue las reglas de edición y eliminación del MVP; esta
  historia MUST NOT añadir bloqueos parciales por estado.
- Condición de despliegue: HU-33, HU-35, HU-37, HU-38 y HU-40 forman una unidad (sección 9.3 del
  documento de HU). Un documento En revisión sin aprobación ni devolución queda sin salida, por lo
  que esta historia MUST NOT desplegarse a producción antes que HU-37, HU-38 y HU-40.
- La consulta del historial completo (HU-41) y la bandeja de pendientes con su contador (HU-36)
  quedan fuera de alcance; esta historia solo expone la fecha del último envío en la ficha.
- No hay notificaciones en la v2.0; el envío no avisa a ningún aprobador.
- La numeración de migraciones del documento de HU (V6–V9) es orientativa; se usa la siguiente
  versión libre del repositorio.
- Los cambios de esta historia deben quedar en `CHANGELOG.md` como establece la constitución.
