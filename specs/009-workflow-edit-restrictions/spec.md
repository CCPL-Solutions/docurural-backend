# Feature Specification: Restricciones de edición y eliminación según el estado del flujo

**Feature Branch**: `feature/hu-40`

**Created**: 2026-12-03

**Status**: Draft

**Input**: User description: "Con base en @docs/DocuRural_HU_v2.0_FlujoAprobacion_v1_1.md , implementa la HU-40."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Un documento en revisión o archivado no se puede modificar (Priority: P1)

Mientras un documento está En revisión, el aprobador evalúa una versión concreta. Si alguien
pudiera cambiar sus metadatos en ese momento, el visto bueno quedaría sobre algo distinto de lo que
se revisó. Un documento Archivado ya cerró su ciclo y queda solo para consulta. En ambos estados
nadie puede editar los metadatos, ni siquiera el ADMIN.

**Why this priority**: es la garantía que hace válido el visto bueno (HU-37). Sin este bloqueo, el
flujo de aprobación entregado en 1.2.0 no protege nada. La sección 9.3 del documento de HU lo
declara parte inseparable de HU-33, HU-35, HU-37 y HU-38.

**Independent Test**: con documentos En revisión y Archivado, intentar editar sus metadatos como
autor EDITOR y como ADMIN. Verificar el rechazo por conflicto de estado con el mensaje que nombra
el estado, que el documento no cambió y que la bitácora no registró EDIT_DOC.

**Acceptance Scenarios**:

1. **Given** un documento En revisión, **When** su autor EDITOR intenta editar sus metadatos,
   **Then** el sistema rechaza la solicitud por conflicto de estado con el mensaje "El documento
   está en revisión y no puede modificarse" y el documento no cambia.
2. **Given** un documento En revisión, **When** un ADMIN intenta editar sus metadatos, **Then**
   recibe el mismo rechazo.
3. **Given** un documento Archivado, **When** un ADMIN o su autor intenta editar sus metadatos,
   **Then** el sistema rechaza la solicitud con el mensaje "El documento está archivado y no puede
   modificarse".
4. **Given** cualquiera de los rechazos anteriores, **When** se consulta la bitácora de actividad
   y el historial del flujo, **Then** no hay entradas EDIT_DOC ni eventos nuevos de ese documento.

---

### User Story 2 - Solo se eliminan borradores y documentos sin flujo (Priority: P1)

Un documento que entró al trámite de aprobación (En revisión, Aprobado o Archivado) es parte del
registro oficial del trámite y no se puede retirar sin valoración documental. En la v2.0 el ADMIN
solo puede eliminar lógicamente documentos en Borrador o Sin flujo.

**Why this priority**: evita que un documento oficial desaparezca del repositorio sin el
procedimiento de disposición (Acuerdo 001/2024 AGN, que llega en la v4.0). También mantiene la
salida prevista para un borrador con el archivo equivocado mientras no exista el reemplazo de
archivo (sección 9.4).

**Independent Test**: como ADMIN, eliminar un documento en Borrador y uno Sin flujo (ambos se
eliminan) e intentar eliminar uno En revisión, uno Aprobado y uno Archivado (los tres se
rechazan). Verificar que los rechazados siguen activos y que no se registró DELETE_DOC.

**Acceptance Scenarios**:

1. **Given** un documento en Borrador, **When** un ADMIN lo elimina, **Then** queda eliminado
   lógicamente y se registra DELETE_DOC, igual que en el MVP.
2. **Given** un documento Sin flujo (NOT_REQUIRED), **When** un ADMIN lo elimina, **Then** el
   comportamiento es idéntico al del MVP (HU-14).
3. **Given** un documento En revisión, Aprobado o Archivado, **When** un ADMIN intenta eliminarlo,
   **Then** el sistema rechaza la solicitud por conflicto de estado con el mensaje "Solo se pueden
   eliminar documentos en borrador o sin flujo de aprobación", el documento sigue activo y no se
   registra DELETE_DOC.
4. **Given** cualquier documento, **When** un EDITOR o un READER intenta eliminarlo, **Then** el
   sistema mantiene el rechazo por rol del MVP: solo el ADMIN elimina.

---

### User Story 3 - El ADMIN corrige un documento aprobado y deja constancia del motivo (Priority: P1)

Un documento aprobado puede tener un error de digitación en sus metadatos (título, fecha, área).
Volver a cargarlo duplicaría el trámite (D-04), así que el ADMIN puede corregirlo. Debe indicar un
motivo, y el cambio queda en la bitácora y en el historial del flujo con los valores anteriores y
nuevos. Nadie más puede editar un documento aprobado.

**Why this priority**: equilibra la inmutabilidad de lo aprobado con la necesidad real de corregir
errores menores. Sin el motivo y el registro, la corrección borraría lo que se aprobó.

**Independent Test**: como ADMIN, editar el título de un documento Aprobado sin motivo (rechazo),
con un motivo de 9 caracteres (rechazo) y con un motivo válido (se acepta). Verificar la entrada
EDIT_DOC con el motivo y el valor anterior y nuevo de cada campo, y el evento "Metadatos
modificados tras la aprobación". Repetir como el EDITOR autor y verificar el rechazo.

**Acceptance Scenarios**:

1. **Given** un documento Aprobado, **When** un ADMIN edita sus metadatos con un motivo del cambio
   de entre 10 y 500 caracteres, **Then** los metadatos se actualizan y el documento sigue
   Aprobado.
2. **Given** esa edición, **When** se consulta la bitácora de actividad, **Then** existe una
   entrada EDIT_DOC cuyo detalle tiene la forma "motivo: [texto]; campos: [campo: anterior →
   nuevo]" con cada campo modificado.
3. **Given** esa edición, **When** se consulta el historial del flujo del documento, **Then**
   existe un evento "Metadatos modificados tras la aprobación" (METADATA_CHANGED) con el ADMIN, la
   fecha y hora, el motivo como comentario y el ciclo vigente.
4. **Given** un documento Aprobado, **When** un ADMIN intenta editarlo sin motivo o con un motivo
   vacío o solo de espacios, **Then** el sistema rechaza la solicitud por validación con el
   mensaje "Debe indicar el motivo del cambio" y el documento no cambia.
5. **Given** un documento Aprobado, **When** el motivo tiene menos de 10 caracteres (sin contar
   espacios al inicio y al final) o más de 500, **Then** el sistema rechaza la solicitud por
   validación con el mensaje del límite incumplido.
6. **Given** un documento Aprobado, **When** su autor EDITOR intenta editar sus metadatos, con o
   sin motivo, **Then** el sistema rechaza la solicitud por conflicto de estado con el mensaje "El
   documento está aprobado y no puede modificarse".
7. **Given** un documento Aprobado, **When** el ADMIN envía un motivo válido pero ningún campo
   cambia, **Then** se responde "sin cambios" como en el MVP, sin entrada EDIT_DOC y sin evento
   del flujo.
8. **Given** una edición aceptada de un documento Aprobado, **When** se revisa el archivo y su
   huella SHA-256, **Then** no cambiaron: el archivo de un documento aprobado es inmutable.

---

### User Story 4 - Los borradores y los documentos sin flujo se editan como hasta ahora (Priority: P2)

Mientras un documento está en Borrador, su autor o el ADMIN lo siguen corrigiendo con la regla de
HU-13. Por ejemplo, después de una devolución (HU-38). Los documentos Sin flujo no cambian en nada.

**Why this priority**: esta historia no debe romper lo existente. Es un control de regresión, no
funcionalidad nueva.

**Independent Test**: editar un Borrador como autor EDITOR y como ADMIN (ambos aceptados) y como un
EDITOR que no es el autor (rechazo por permiso). Repetir con un documento Sin flujo y comparar con
el comportamiento del MVP.

**Acceptance Scenarios**:

1. **Given** un documento en Borrador, **When** su autor EDITOR o un ADMIN edita sus metadatos sin
   motivo, **Then** la edición se acepta como en HU-13 y el documento sigue en Borrador.
2. **Given** un documento en Borrador o Sin flujo, **When** un EDITOR que no es el autor intenta
   editarlo, **Then** recibe el rechazo por permiso del MVP: "No tiene permisos para editar este
   documento".
3. **Given** un documento en Borrador o Sin flujo, **When** la solicitud incluye un motivo del
   cambio, **Then** el motivo se ignora y la edición sigue la regla del MVP, sin evento del flujo.
4. **Given** un documento Sin flujo, **When** se edita o se elimina, **Then** las respuestas, los
   mensajes y los registros son idénticos a los del MVP.

---

### Edge Cases

- Edición o eliminación simultánea con una transición: si el autor envía a revisión (o un aprobador
  aprueba) mientras otra solicitud edita o elimina el mismo documento, la edición o eliminación se
  evalúa contra el estado final de la transición. Nunca queda una edición sobre un documento que ya
  pasó a En revisión o Aprobado, ni un documento en revisión eliminado.
- Un EDITOR que no es el autor intenta editar un documento En revisión o Aprobado: recibe el
  rechazo por permiso (403), no el de estado. El permiso de HU-13 se evalúa antes que el estado,
  para no informar del estado a quien no puede editar.
- Un READER intenta editar o eliminar: mantiene el rechazo por rol del MVP antes de cualquier otra
  comprobación.
- Los errores de validación del cuerpo de la solicitud (título vacío, fecha ausente, etc.) se
  siguen rechazando antes que las comprobaciones de estado, como en el MVP.
- El ADMIN cambia la categoría de un documento Aprobado: se permite como cualquier otro metadato.
  El estado del flujo no se recalcula (HU-33, criterio 8).
- El ADMIN cambia la sensibilidad de un documento Aprobado: se permite con las reglas de HU-28.
  Queda registrado como un campo modificado más.
- Varias correcciones sucesivas de un documento Aprobado: cada una deja su propia entrada EDIT_DOC
  y su propio evento METADATA_CHANGED en el ciclo vigente. Ninguna sobrescribe a las anteriores.
- Falla el registro en la bitácora de actividad: la edición o eliminación se completa igualmente
  (auditoría no intrusiva). Falla el registro del evento METADATA_CHANGED: la edición del documento
  Aprobado se revierte entera, porque el evento es parte del historial del trámite.
- Documento inexistente o eliminado lógicamente: se responde como documento no encontrado antes de
  evaluar el estado, igual que hoy.
- La categoría dejó de requerir aprobación después de la carga: las restricciones dependen del
  estado del documento, no de la configuración actual de su categoría.
- El ADMIN eleva la sensibilidad mínima de una categoría (HU-28B): la reclasificación automática
  sube también la sensibilidad de sus documentos Aprobados y Archivados. No exige motivo ni
  registra METADATA_CHANGED en su historial, porque no es una edición de metadatos de un usuario
  sino una medida de protección de datos que solo endurece el acceso. HU-29 prevalece sobre el
  flujo (D-07).

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: El sistema MUST aplicar las restricciones de edición de metadatos y de eliminación
  según el estado del flujo del documento, con independencia de la interfaz y de quién llame.
- **FR-002**: En Borrador (DRAFT), la edición de metadatos MUST seguir la regla de HU-13 (autor
  EDITOR o ADMIN) sin exigir motivo, y el ADMIN MUST poder eliminar el documento lógicamente.
- **FR-003**: En En revisión (IN_REVIEW), el sistema MUST rechazar toda edición de metadatos, de
  cualquier rol incluido el ADMIN, por conflicto de estado con el mensaje "El documento está en
  revisión y no puede modificarse".
- **FR-004**: En Archivado (ARCHIVED), el sistema MUST rechazar toda edición de metadatos, de
  cualquier rol incluido el ADMIN, por conflicto de estado con el mensaje "El documento está
  archivado y no puede modificarse".
- **FR-005**: En Aprobado (APPROVED), solo un ADMIN MUST poder editar metadatos. Cualquier otro
  usuario que supere la regla de HU-13 (es decir, el EDITOR autor) MUST recibir el rechazo por
  conflicto de estado con el mensaje "El documento está aprobado y no puede modificarse".
- **FR-006**: La edición de un documento Aprobado MUST exigir un motivo del cambio. Si falta o
  queda vacío sin los espacios externos: rechazo por validación con "Debe indicar el motivo del
  cambio". Si tiene menos de 10 caracteres sin los espacios externos: rechazo con "El motivo del
  cambio debe tener al menos 10 caracteres". El tope de 500 caracteres MUST aplicarse al motivo
  recibido en cualquier estado, como cota de entrada: "El motivo del cambio no puede exceder 500
  caracteres". Ningún rechazo MUST modificar el documento.
- **FR-007**: Cada edición con cambios de un documento Aprobado MUST registrar en la bitácora la
  acción EDIT_DOC con el detalle "motivo: [texto]; campos: [campo: anterior → nuevo]", con todos
  los campos modificados.
- **FR-008**: Cada edición con cambios de un documento Aprobado MUST registrar un evento del flujo
  METADATA_CHANGED con el documento, el ciclo vigente, el ADMIN, la fecha y hora y el motivo como
  comentario. El cambio de metadatos y el evento MUST confirmarse juntos o no confirmarse ninguno.
- **FR-009**: Editar un documento Aprobado MUST NOT cambiar su estado del flujo, su archivo, su
  huella ni su contador de ciclos.
- **FR-010**: Una edición sin cambios de un documento Aprobado MUST responder "sin cambios" como en
  el MVP, sin entrada EDIT_DOC ni evento METADATA_CHANGED.
- **FR-011**: El sistema MUST rechazar la eliminación lógica de un documento cuyo estado no sea
  Borrador ni Sin flujo, por conflicto de estado con el mensaje "Solo se pueden eliminar documentos
  en borrador o sin flujo de aprobación", sin modificar el documento ni registrar DELETE_DOC.
- **FR-012**: El orden de las comprobaciones de la edición MUST ser: rol de escritura y validación
  del cuerpo (como hoy), documento existente, categoría válida, permiso de HU-13 (403), estado del
  flujo (409), motivo del cambio cuando el documento está Aprobado (400) y reglas de sensibilidad
  de HU-28. En la eliminación: rol ADMIN, documento existente y estado del flujo.
- **FR-013**: La comprobación del estado y la modificación o eliminación MUST ser atómicas respecto
  de las transiciones del flujo (envío, aprobación, devolución). Ninguna edición o eliminación MUST
  completarse sobre un estado que ya no la permite.
- **FR-014**: En Borrador y Sin flujo, un motivo del cambio enviado MUST ignorarse: no se exige el
  mínimo ni se registra (solo aplica la cota de 500 caracteres de FR-006).
- **FR-015**: Los documentos Sin flujo (NOT_REQUIRED) MUST conservar exactamente el comportamiento
  del MVP en la edición (HU-13) y en la eliminación (HU-14).
- **FR-016**: Todos los mensajes nuevos (tres mensajes de bloqueo por estado, mensaje de
  eliminación no permitida, motivo obligatorio y límites del motivo) MUST externalizarse como el
  resto de mensajes del sistema.

### Key Entities *(include if feature involves data)*

- **Documento**: su estado del flujo determina qué operaciones de edición y eliminación se
  permiten. Aporta su autor, su ciclo vigente y sus metadatos (título, categoría, área
  responsable, fecha, descripción, sensibilidad).
- **Solicitud de edición de metadatos**: incorpora un motivo del cambio opcional, que pasa a ser
  obligatorio solo cuando el documento está Aprobado.
- **Evento del flujo de aprobación** (existe desde HU-35): esta historia empieza a generar el tipo
  METADATA_CHANGED, con el motivo como comentario.
- **Entrada de bitácora de actividad**: EDIT_DOC con detalle ampliado (motivo y valores anterior y
  nuevo) para documentos Aprobados. DELETE_DOC sin cambios.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: El 100% de los intentos de editar un documento En revisión o Archivado, o de eliminar
  uno En revisión, Aprobado o Archivado, se rechazan, para cualquier rol y llamando directamente al
  servicio.
- **SC-002**: El 100% de las correcciones de documentos Aprobados quedan con motivo, con los
  valores anterior y nuevo de cada campo y con un evento visible en el historial del documento.
- **SC-003**: Ningún usuario distinto del ADMIN logra modificar un documento Aprobado.
- **SC-004**: El archivo y la huella de un documento aprobado no cambian en ninguna operación de
  edición.
- **SC-005**: Los documentos en Borrador y Sin flujo se editan y eliminan con las mismas
  respuestas, mensajes y registros que antes de esta historia (cero regresiones en las pruebas
  existentes de HU-13 y HU-14).
- **SC-006**: Cada rechazo indica al usuario en un solo mensaje por qué no puede hacer la operación
  (el estado del documento o la regla de eliminación).

## Assumptions

- HU-31, HU-32, HU-33, HU-35, HU-37, HU-38 y HU-42 ya están implementadas. Se reutilizan el estado
  del flujo, el contador de ciclos, el registro de eventos (con el tipo METADATA_CHANGED ya
  previsto) y el bloqueo de fila de las transiciones. No se requieren cambios de esquema.
- El reemplazo de archivo (HU-34, entrega 1.3.0) aún no existe. El rechazo de reemplazar el
  archivo de un documento bloqueado (criterio 7) y la regla "el archivo se puede reemplazar en
  Borrador" (criterio 1) se implementarán con HU-34. Esta historia garantiza que ninguna operación
  existente modifica el archivo.
- HU-40 no lo precisa para el EDITOR autor de un documento Aprobado. Se le responde con el rechazo
  por estado (409, "aprobado y no puede modificarse"), porque la causa es el estado y no su permiso
  sobre el documento. El EDITOR que no es el autor sigue recibiendo el 403 de HU-13.
- Los mensajes de validación del motivo no están en el documento de HU. Se adoptan "Debe indicar
  el motivo del cambio", "al menos 10 caracteres" y "no puede exceder 500 caracteres", en paralelo
  con los tres de HU-38.
- El formato ampliado del detalle de EDIT_DOC (motivo y valores anterior y nuevo) se aplica solo a
  documentos Aprobados. En Borrador y Sin flujo se conserva el detalle actual ("Campos
  modificados: [...]") para no alterar el MVP.
- La etiqueta "Bloqueado" con su motivo y el ocultamiento de acciones (criterio 9) son
  responsabilidad del cliente web. Puede derivarlos del estado del flujo, el rol y el autor, que
  la ficha ya expone. El backend aplica las reglas con independencia de la interfaz.
- Mostrar el evento "Metadatos modificados tras la aprobación" en la ficha corresponde a HU-41
  (historial). Esta historia lo registra.
- La eliminación sigue siendo exclusiva del ADMIN (HU-14). Esta historia solo añade la restricción
  por estado.
- Condición de despliegue: HU-33, HU-35, HU-37, HU-38 y HU-40 forman una unidad (sección 9.3). Con
  esta historia se completa la entrega 1.2.0 del backend.
- Los cambios de esta historia deben quedar en `CHANGELOG.md` como establece la constitución.
