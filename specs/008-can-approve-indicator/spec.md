# Feature Specification: Indicador "puede aprobar" en la ficha del documento

**Feature Branch**: `feature/hu-37-38-can-approve`

**Created**: 2026-12-03

**Status**: Draft

**Input**: User description: "Con base en @docs/DocuRural_HU_v2.0_FlujoAprobacion_v1_1.md (HU-37, criterio 1, y HU-38, criterio 1), añade a la consulta de un documento por id (la ficha de HU-11) un indicador booleano `canApprove` que diga si el usuario autenticado puede aprobar o devolver ese documento en este momento."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - El aprobador ve en la ficha si puede aprobar o devolver (Priority: P1)

Un usuario con permiso de aprobar (HU-32) abre la ficha de un documento En revisión que cargó otra
persona. La ficha le indica que puede aprobarlo o devolverlo, de modo que el cliente web muestra los
botones "Aprobar" y "Devolver con observaciones" (HU-37 y HU-38, criterio 1). Hoy el cliente no
tiene forma de saberlo: el inicio de sesión no informa el permiso, no existe una consulta del
usuario actual y, por diseño (HU-32), el permiso no viaja en la sesión.

**Why this priority**: sin el indicador, el cliente no puede cumplir el criterio 1 de HU-37 ni el
de HU-38; tendría que mostrar los botones a todos (y dejar que fallen) o a nadie.

**Independent Test**: con un documento En revisión cargado por el EDITOR A, consultar su ficha como
el EDITOR B, activo y con permiso de aprobar; verificar que el indicador es verdadero. Aprobar el
documento como B y verificar que la acción se acepta.

**Acceptance Scenarios**:

1. **Given** un documento En revisión cargado por el EDITOR A, **When** el EDITOR B, activo y con
   permiso de aprobar, consulta la ficha, **Then** el indicador "puede aprobar" es verdadero.
2. **Given** el mismo documento, **When** un ADMIN activo con permiso de aprobar, distinto del
   autor, consulta la ficha, **Then** el indicador es verdadero.
3. **Given** un documento En revisión RESTRICTED o CONFIDENTIAL cargado por otro usuario, **When**
   un ADMIN activo con permiso de aprobar consulta la ficha, **Then** el indicador es verdadero.
4. **Given** cualquier ficha en la que el indicador es verdadero, **When** ese mismo usuario aprueba
   o devuelve el documento sin que nada haya cambiado entre medias, **Then** la acción no se
   rechaza por permiso, autoría, sensibilidad ni estado.

---

### User Story 2 - Nadie ve el indicador en verdadero si la acción se va a rechazar (Priority: P1)

Para cualquier usuario o documento que no cumpla todas las condiciones de HU-37 (criterio 1), el
indicador es falso. Así el cliente oculta los botones exactamente en los casos en que aprobar o
devolver se rechazaría.

**Why this priority**: un indicador verdadero cuando la acción falla rompe la confianza en la
interfaz y contradice el criterio 1; un indicador falso de más deja trámites sin salida visible.

**Independent Test**: consultar la ficha de un documento En revisión como su autor con permiso,
como un ADMIN y un EDITOR sin permiso y como un READER; consultar fichas de documentos Sin flujo,
en Borrador, Aprobados y Archivados como un aprobador distinto del autor. Verificar falso en todos.

**Acceptance Scenarios**:

1. **Given** un documento En revisión cargado por un usuario con permiso de aprobar, **When** ese
   mismo usuario consulta la ficha, **Then** el indicador es falso.
2. **Given** un documento En revisión, **When** un ADMIN o un EDITOR sin permiso de aprobar
   consulta la ficha, **Then** el indicador es falso.
3. **Given** un documento visible para un READER, **When** el READER consulta la ficha, **Then** el
   indicador es falso.
4. **Given** documentos Sin flujo (NOT_REQUIRED), en Borrador, Aprobados y Archivados cargados por
   otro usuario, **When** un aprobador activo consulta su ficha, **Then** el indicador es falso en
   todos.

---

### User Story 3 - El indicador refleja el permiso vigente, no el de la sesión (Priority: P1)

Si el ADMIN retira el permiso de aprobar a un usuario, o lo desactiva, la siguiente consulta de la
ficha ya muestra el indicador en falso aunque su sesión siga vigente, igual que la aprobación y la
devolución lo rechazan de inmediato.

**Why this priority**: es la garantía de HU-32 (el permiso se valida en cada solicitud). Si el
indicador usara datos de la sesión, la interfaz mostraría botones que el backend ya rechaza.

**Independent Test**: con un aprobador con sesión vigente que ve el indicador en verdadero, retirarle
el permiso y volver a consultar la ficha con la misma sesión; verificar falso. Repetir desactivando
al usuario en lugar de retirar el permiso.

**Acceptance Scenarios**:

1. **Given** un aprobador con sesión vigente cuyo permiso acaba de retirar el ADMIN, **When**
   consulta de nuevo la ficha de un documento En revisión ajeno, **Then** el indicador es falso.
2. **Given** un aprobador con sesión vigente que acaba de ser desactivado, **When** consulta la
   ficha con esa sesión, **Then** la autenticación vigente rechaza la solicitud como hoy (sin
   cambios); y si la regla del indicador se evalúa para un usuario inactivo, el resultado es falso.

---

### User Story 4 - La ficha no cambia en nada más (Priority: P2)

El indicador se añade a la ficha sin alterar el resto de la respuesta, las reglas de acceso (HU-29 y
HU-42), los códigos de error ni la bitácora. Los listados, la búsqueda y el panel de control no
cambian.

**Why this priority**: es un cambio aditivo para el cliente; cualquier diferencia adicional sería
una regresión.

**Independent Test**: comparar la ficha antes y después del cambio para varios documentos y
usuarios: solo aparece el indicador. Verificar que consultar la ficha no añade entradas nuevas en la
bitácora más allá de las que ya existían, y que el listado, la búsqueda y el panel no incluyen el
indicador.

**Acceptance Scenarios**:

1. **Given** cualquier ficha que el usuario puede ver, **When** la consulta, **Then** la respuesta
   incluye siempre el indicador con valor verdadero o falso, nunca vacío, y el resto de campos es
   idéntico al actual.
2. **Given** un usuario sin acceso a un documento, **When** consulta su ficha, **Then** recibe el
   mismo rechazo de acceso de hoy y se registra ACCESS_DENIED una sola vez, como hoy.
3. **Given** un usuario que sí puede ver la ficha, **When** se calcula el indicador, **Then** no se
   registra ninguna entrada adicional en la bitácora (en particular, ningún ACCESS_DENIED) y la
   consulta no falla por causa del indicador.
4. **Given** el listado, la búsqueda y el panel de control, **When** se consultan, **Then** no
   cambian.

---

### Edge Cases

- Un EDITOR con permiso de aprobar no puede ver documentos RESTRICTED o CONFIDENTIAL (HU-29): su
  consulta de la ficha se rechaza como hoy, por lo que nunca llega a ver el indicador.
- Un ADMIN con permiso de aprobar que es autor de un documento RESTRICTED En revisión: indicador
  falso (la regla de autoría aplica también al ADMIN).
- El documento lo envió a revisión un ADMIN en nombre del autor: la autoría se evalúa sobre quien
  cargó el documento, no sobre quien lo envió, igual que al aprobar.
- La categoría dejó de requerir aprobación tras el envío: el documento sigue En revisión y el
  indicador se calcula igual (HU-31, criterio 5).
- Carrera entre consultar y actuar: otro aprobador resuelve el documento después de que el usuario
  vio el indicador en verdadero; la acción posterior recibe el conflicto de estado existente
  ("El documento ya fue procesado por otro usuario. Actualice la pantalla"). El indicador no promete
  más que el estado del momento de la consulta.
- Un usuario cuyo rol cambió a READER: el permiso se le retiró automáticamente (HU-32) y el
  indicador es falso.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: La ficha de un documento (consulta por identificador, HU-11) MUST incluir el indicador
  "puede aprobar" (`canApprove`), que dice si el usuario autenticado puede aprobar o devolver ese
  documento en este momento.
- **FR-002**: El indicador MUST ser verdadero solo si se cumplen todas a la vez: el documento está En
  revisión (IN_REVIEW); el usuario está activo, tiene rol ADMIN o EDITOR y tiene el permiso "Puede
  aprobar documentos"; el usuario no es quien cargó el documento; y, si el documento es RESTRICTED o
  CONFIDENTIAL, el usuario es ADMIN. En cualquier otro caso MUST ser falso, también para un READER.
- **FR-003**: El estado activo y el permiso de aprobar MUST leerse de los datos vigentes en cada
  consulta, no de la sesión, igual que al aprobar o devolver.
- **FR-004**: El indicador MUST obtenerse de las mismas reglas que aplican la aprobación (HU-37) y la
  devolución (HU-38), no de una copia, de modo que nunca sea verdadero cuando esas acciones se
  rechazarían por permiso, autoría, sensibilidad o estado. Un cambio futuro en esas reglas MUST
  reflejarse en el indicador sin mantenerlo por separado.
- **FR-005**: Calcular el indicador MUST NOT lanzar errores ni registrar entradas en la bitácora de
  actividad. El control de acceso de la ficha (y su ACCESS_DENIED) MUST seguir ocurriendo antes y
  exactamente como hoy.
- **FR-006**: El indicador MUST estar siempre presente en la respuesta de la ficha, con valor
  verdadero o falso, nunca vacío.
- **FR-007**: El cambio MUST ser aditivo: el resto de la respuesta de la ficha, sus códigos de error
  y sus reglas de acceso (HU-29 y HU-42) MUST NOT cambiar.
- **FR-008**: El indicador MUST añadirse solo a la ficha de un documento. El listado, la búsqueda y
  el panel de control MUST NOT cambiar.
- **FR-009**: La aprobación y la devolución MUST conservar su comportamiento, validaciones, orden de
  comprobaciones, mensajes y códigos de respuesta actuales.
- **FR-010**: El cambio MUST documentarse en `CHANGELOG.md` y en el contrato de la API de la ficha.

### Key Entities *(include if feature involves data)*

- **Ficha del documento**: gana el indicador "puede aprobar", calculado en cada consulta; no se
  almacena.
- **Documento**: aporta su estado del flujo, su autor y su sensibilidad. No cambia.
- **Usuario autenticado**: aporta su rol, su estado activo y su permiso "Puede aprobar documentos",
  leídos de los datos vigentes en cada consulta. No cambia.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: En el 100% de los casos de la matriz de pruebas (autor aprobador, aprobador distinto
  del autor, ADMIN y EDITOR sin permiso, READER, permiso retirado o usuario desactivado con sesión
  vigente, ADMIN aprobador sobre RESTRICTED y CONFIDENTIAL, y documentos Sin flujo, Borrador,
  Aprobado y Archivado) el indicador coincide con el resultado que daría aprobar o devolver.
- **SC-002**: Cero casos en que el indicador sea verdadero y la aprobación o devolución inmediata
  (sin cambios entre medias) se rechace por permiso, autoría, sensibilidad o estado.
- **SC-003**: Tras retirar el permiso o desactivar a un usuario, la siguiente consulta de su ficha
  refleja el cambio, sin esperar a que la sesión caduque.
- **SC-004**: El cliente web puede mostrar u ocultar los botones "Aprobar" y "Devolver con
  observaciones" sin ninguna consulta adicional a la de la ficha.
- **SC-005**: Consultar la ficha no genera entradas de bitácora adicionales a las actuales, y la
  ficha, el listado, la búsqueda y el panel no presentan otras diferencias observables.

## Assumptions

- HU-32, HU-37, HU-38 y HU-42 ya están implementadas (specs 001, 004, 006 y 007) y se reutilizan:
  permiso de aprobar, regla única de visibilidad y comprobaciones de aprobación y devolución. No se
  requieren cambios de esquema.
- El indicador cubre a la vez aprobar y devolver porque HU-38 (criterio 1) usa exactamente las mismas
  condiciones de visibilidad que HU-37 (criterio 1).
- Mostrar u ocultar los botones es responsabilidad del cliente web; el backend sigue validando cada
  acción con independencia del indicador.
- Fuera de alcance: cambios en el inicio de sesión o en la sesión (JWT), una consulta del usuario
  actual, indicadores para otras acciones (enviar a revisión, archivar, editar) y cualquier cambio en
  la aprobación o la devolución.
- Es un ajuste a HU-37/HU-38 dentro de la entrega 1.2.0; los cambios deben quedar en
  `CHANGELOG.md` como establece la constitución.
