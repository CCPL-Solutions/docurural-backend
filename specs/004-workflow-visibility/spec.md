# Feature Specification: Visibilidad de documentos según el estado del flujo

**Feature Branch**: `feature/hu-42`

**Created**: 2026-11-28

**Status**: Draft

**Input**: User description: "Con base en @DocuRural HU v2.0_FlujoAprobacion v1_1.md, se requiere implementar la HU 42."

## Clarifications

### Session 2026-11-28

- Q: La migración de HU-33 dejó los documentos activos preexistentes en Aprobado, pero la v1.1 del
  documento de HU (D-08 ajustada) exige que queden Sin flujo. ¿Se corrige en esta historia? → A:
  Sí, con una migración correctiva nueva que pase de APPROVED a NOT_REQUIRED (la de HU-33 no se
  modifica). Es seguro porque aún no existe forma de aprobar (HU-37), así que todo APPROVED
  proviene de la migración.
- Q: ¿El dashboard aplica la regla completa (sensibilidad + estado) o solo el estado del flujo? →
  A: La regla completa. Para EDITOR y READER los indicadores dejan de contar documentos RESTRICTED
  y CONFIDENTIAL, lo que corrige la fuga actual del dashboard respecto a HU-29.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Los borradores y documentos en revisión no circulan fuera de quienes deben verlos (Priority: P1)

Un lector, o un editor que no es autor ni aprobador, consulta el listado, la búsqueda o el
dashboard. Solo encuentra documentos oficiales: Sin flujo, Aprobados y Archivados. Los documentos
en Borrador o En revisión de otras personas no aparecen, y el sistema no da ninguna pista de que
existen.

**Why this priority**: es el objetivo de la historia (D-06): evitar que circulen versiones no
oficiales. Sin este filtro, la rama de la v2.0 no puede desplegarse (condición fijada en HU-33).

**Independent Test**: con un documento en Borrador cargado por el editor A, consultar listado,
búsqueda y dashboard como un lector y como el editor B (sin permiso de aprobar) y verificar que
el documento no aparece en ningún resultado ni contador.

**Acceptance Scenarios**:

1. **Given** documentos en Borrador y En revisión cargados por el editor A, **When** un READER
   consulta el listado o la búsqueda, **Then** esos documentos no aparecen y el total de
   resultados no los cuenta.
2. **Given** los mismos documentos, **When** el editor B (sin permiso de aprobar) consulta el
   listado o la búsqueda, **Then** tampoco aparecen.
3. **Given** documentos Sin flujo, Aprobados y Archivados de sensibilidad INTERNAL, **When**
   cualquier rol consulta el listado o la búsqueda, **Then** aparecen.
4. **Given** los mismos usuarios, **When** consultan el dashboard, **Then** los totales, el
   conteo del mes, la distribución por categoría y los "últimos 10 documentos" excluyen los
   documentos que no pueden ver.

---

### User Story 2 - Autor, aprobadores y administradores sí ven los documentos en curso (Priority: P1)

El autor de un borrador ve sus propios documentos en Borrador y En revisión para seguir su
trámite. Los usuarios activos con permiso de aprobar y los ADMIN ven los borradores y documentos
en revisión de todos, para poder revisarlos.

**Why this priority**: sin esta visibilidad el flujo queda sin salida: el autor no puede enviar
su borrador (HU-35) y el aprobador no puede encontrar lo que debe revisar (HU-37/HU-38).

**Independent Test**: con un borrador del editor A, consultar como A, como un editor con permiso
de aprobar, como un ADMIN sin permiso de aprobar y como un aprobador al que se le retiró el
permiso, y verificar quién lo ve.

**Acceptance Scenarios**:

1. **Given** un documento INTERNAL en Borrador cargado por el editor A, **When** A consulta el
   listado, la búsqueda o el dashboard, **Then** el documento aparece.
2. **Given** el mismo documento, **When** lo consulta un EDITOR activo con permiso de aprobar,
   **Then** aparece.
3. **Given** el mismo documento, **When** lo consulta un ADMIN (con o sin permiso de aprobar),
   **Then** aparece.
4. **Given** un aprobador al que el ADMIN retiró el permiso mientras tenía una sesión abierta,
   **When** vuelve a consultar, **Then** el documento ya no aparece, sin necesidad de volver a
   iniciar sesión.

---

### User Story 3 - La sensibilidad prevalece sobre el flujo (Priority: P1)

Un documento RESTRICTED o CONFIDENTIAL solo lo ve un ADMIN, en cualquier estado del flujo. Ni el
autor EDITOR ni un aprobador que no sea ADMIN pueden verlo, aunque el documento esté en Borrador
o En revisión.

**Why this priority**: es la exigencia de HU-29 y la Ley 1581/2012 (D-07); ningún criterio de
esta historia puede reducirla.

**Independent Test**: con un documento RESTRICTED en Borrador, consultar como su autor EDITOR,
como un aprobador EDITOR y como un ADMIN, y verificar que solo el ADMIN lo ve.

**Acceptance Scenarios**:

1. **Given** un documento RESTRICTED o CONFIDENTIAL en cualquier estado, **When** lo consulta un
   EDITOR (autor o aprobador) o un READER, **Then** no aparece en listados, búsquedas ni
   dashboard.
2. **Given** el mismo documento, **When** lo consulta un ADMIN, **Then** aparece.

---

### User Story 4 - El acceso directo a un documento no visible se rechaza y queda registrado (Priority: P1)

Un usuario que conoce el identificador de un documento que no puede ver intenta abrir su ficha,
visualizarlo o descargarlo directamente. El sistema rechaza la solicitud con un mensaje de
permisos y deja constancia del intento en la bitácora.

**Why this priority**: el filtrado de listados no sirve si se puede saltar escribiendo la URL.

**Independent Test**: como READER, pedir la ficha, la visualización y la descarga de un borrador
por su identificador y verificar el rechazo, el mensaje y la entrada ACCESS_DENIED.

**Acceptance Scenarios**:

1. **Given** un documento en Borrador o En revisión, **When** un usuario sin visibilidad pide su
   ficha, su visualización o su descarga, **Then** el sistema responde "No tiene permisos para
   acceder a este documento" con código de prohibido (403) y no entrega el contenido.
2. **Given** ese rechazo, **When** se consulta la bitácora, **Then** existe una entrada
   ACCESS_DENIED sobre el documento con detalle
   `document_id: [id], workflow_status: [estado], user_role: [rol]`.
3. **Given** un documento RESTRICTED o CONFIDENTIAL, **When** un EDITOR o READER pide su ficha,
   visualización o descarga, **Then** el rechazo y el registro siguen funcionando como hoy (HU-29).
4. **Given** un usuario con visibilidad, **When** ve o descarga un documento en Borrador o En
   revisión, **Then** el sistema lo entrega y registra VIEW o DOWNLOAD como para cualquier otro
   documento.

---

### User Story 5 - Estado del flujo visible y filtrable en listado y búsqueda (Priority: P2)

Cada fila del listado y de los resultados de búsqueda indica el estado del flujo del documento.
El usuario puede filtrar por "Estado del flujo" (Sin flujo, Borrador, En revisión, Aprobado,
Archivado), combinarlo con los filtros existentes y limpiarlo por separado. Las opciones de
estado que se le ofrecen dependen de lo que puede ver.

**Why this priority**: hasta la entrega 1.3.0 no hay bandeja de pendientes (HU-36); los
aprobadores localizan lo que deben revisar con el filtro "En revisión".

**Independent Test**: como aprobador, filtrar por "En revisión" combinado con una categoría y
verificar que solo aparecen documentos en ese estado y categoría; como lector, verificar que las
opciones de estado no incluyen Borrador ni En revisión.

**Acceptance Scenarios**:

1. **Given** cualquier consulta al listado o a la búsqueda, **When** se revisa cada resultado,
   **Then** incluye su estado del flujo.
2. **Given** un aprobador, **When** filtra por "En revisión", **Then** solo obtiene documentos en
   ese estado que además puede ver.
3. **Given** un filtro de estado combinado con categoría, área, fechas o texto, **When** se
   consulta, **Then** se aplican todos los filtros a la vez, y el filtro de estado aparece entre
   los filtros activos de la respuesta.
4. **Given** un READER, **When** pide las opciones del panel de filtros, **Then** recibe solo Sin
   flujo, Aprobado y Archivado.
5. **Given** un ADMIN, un EDITOR o un usuario con permiso de aprobar, **When** pide las opciones
   del panel de filtros, **Then** recibe los cinco estados.
6. **Given** un usuario que filtra por un estado que no puede ver (por ejemplo, un READER que
   pide Borrador manipulando la solicitud), **When** se consulta, **Then** recibe una lista
   vacía, sin error que revele la existencia de documentos.
7. **Given** un valor de estado inexistente, **When** se consulta, **Then** el sistema responde
   con un error de validación.

---

### User Story 6 - Sin documentos en flujo, nada cambia (Priority: P1)

Mientras ninguna categoría tenga activada la aprobación, todo usuario ve exactamente los mismos
documentos, totales y resultados que antes de esta historia.

**Why this priority**: HU-42 se entrega primero (1.1.0) precisamente porque es la de mayor
riesgo de regresión; cualquier diferencia indica un error (sección 9.3 del documento de HU).

**Independent Test**: con una base sin documentos en Borrador ni En revisión, comparar listado,
búsqueda, ficha y dashboard para cada rol antes y después del cambio.

**Acceptance Scenarios**:

1. **Given** una base sin documentos en Borrador ni En revisión, **When** cada rol consulta el
   listado, la búsqueda y la ficha, **Then** los resultados son idénticos a los actuales salvo el
   nuevo dato del estado del flujo.
2. **Given** la misma base, **When** un ADMIN consulta el dashboard, **Then** los valores son
   idénticos a los actuales; para EDITOR y READER solo cambian por la exclusión de documentos
   RESTRICTED y CONFIDENTIAL (FR-008), que es un cambio intencional.

---

### Edge Cases

- Autor desactivado: su documento en Borrador sigue visible para aprobadores y ADMIN; el autor
  no puede iniciar sesión, así que no aplica su visibilidad.
- Aprobador desactivado o al que se le cambió el rol a READER: pierde la visibilidad de
  borradores ajenos en la siguiente solicitud (permiso consultado en cada solicitud, no en el
  token).
- ADMIN sin permiso de aprobar: ve Borradores y En revisión (D-06 incluye a todo ADMIN).
- EDITOR autor de un documento RESTRICTED en Borrador: no lo ve (HU-29 prevalece; punto abierto
  P-01, opción (a) recomendada).
- Documento eliminado lógicamente: sigue sin aparecer y su acceso directo sigue respondiendo "no
  encontrado", sin importar su estado del flujo.
- Documento inexistente: "no encontrado" (404), igual que hoy; solo los documentos existentes y
  no visibles responden 403.
- Filtro `uploadedBy` (solo ADMIN): se combina con el filtro de visibilidad sin cambios.
- Fallo al registrar ACCESS_DENIED: el rechazo se mantiene (auditoría no intrusiva).
- Documentos Archivados: visibles para todos según sensibilidad, igual que Aprobados.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: El sistema MUST aplicar una única regla de visibilidad que combine sensibilidad y
  estado del flujo, para que listado, búsqueda, dashboard y acceso directo no puedan divergir:
  - un ADMIN ve todos los documentos activos;
  - un EDITOR o READER ve un documento solo si es INTERNAL **y** (su estado es Sin flujo,
    Aprobado o Archivado, **o** es su autor, **o** es un usuario activo con permiso de aprobar).
- **FR-002**: El permiso de aprobar MUST evaluarse contra el estado vigente del usuario en cada
  solicitud (activo, con el permiso y con rol distinto de READER), no contra datos fijados en la
  sesión o el token.
- **FR-003**: El listado (HU-15) y la búsqueda (HU-20/HU-21) MUST aplicar la regla de FR-001; los
  documentos no visibles MUST NOT aparecer ni contarse en el total ni en la paginación, sin
  indicar su existencia.
- **FR-004**: La ficha (consulta por ID), la visualización y la descarga de un documento activo
  que el usuario no puede ver por su estado del flujo MUST rechazarse con 403 y el mensaje
  "No tiene permisos para acceder a este documento", y MUST registrar ACCESS_DENIED con detalle
  `document_id: [id], workflow_status: [estado], user_role: [rol]`.
- **FR-005**: El rechazo por sensibilidad de HU-29 MUST mantenerse con su mensaje y su detalle
  actuales (`sensitivity_level`) y MUST evaluarse antes que el de estado del flujo.
- **FR-006**: Ver o descargar un documento en Borrador o En revisión con visibilidad MUST seguir
  registrando VIEW o DOWNLOAD.
- **FR-007**: Cada fila del listado y de la búsqueda MUST incluir el estado del flujo del
  documento.
- **FR-008**: El dashboard (HU-24/HU-25: total, cargados este mes, categoría con más documentos,
  distribución y últimos 10) MUST calcularse solo sobre los documentos que el usuario puede ver
  según la regla completa de FR-001 (sensibilidad + estado). Para EDITOR y READER esto excluye
  además los documentos RESTRICTED y CONFIDENTIAL, que hoy el dashboard sí cuenta.
- **FR-009**: El listado y la búsqueda MUST aceptar un filtro opcional por estado del flujo con
  uno de los cinco valores, combinable con los filtros existentes; MUST figurar en los filtros
  activos de la respuesta y en el detalle SEARCH de la bitácora cuando se use. Un valor
  desconocido MUST responder con error de validación (400).
- **FR-010**: Las opciones del panel de filtros MUST incluir los estados del flujo que el
  usuario puede ver: los cinco para ADMIN, EDITOR y usuarios con permiso de aprobar; Sin flujo,
  Aprobado y Archivado para READER.
- **FR-011**: Filtrar por un estado no visible MUST devolver resultados vacíos (filtrado
  silencioso), nunca un error.
- **FR-012**: El filtrado por estado del flujo MUST NOT llevar la búsqueda por encima de 3
  segundos en repositorios de hasta 10.000 documentos (RF-03).
- **FR-013**: Los mensajes nuevos MUST externalizarse como el resto de mensajes del sistema.
- **FR-014**: Una actualización correctiva MUST devolver a Sin flujo (NOT_REQUIRED) los
  documentos que la actualización de HU-33 dejó en Aprobado, conforme a D-08 (v1.1). MUST NOT
  modificarse la actualización ya existente. Tras aplicarla, ningún documento queda en Aprobado ni
  tiene aprobador registrado.

### Key Entities *(include if feature involves data)*

- **Documento**: se consultan su estado del flujo, su sensibilidad y su autor para decidir la
  visibilidad. No se añaden campos (el estado y su índice ya existen desde HU-33).
- **Usuario**: aporta el rol, el estado (activo/inactivo) y el permiso de aprobar (HU-32), leídos
  en cada solicitud.
- **Entrada de bitácora ACCESS_DENIED**: nueva variante de detalle con `workflow_status` en lugar
  de `sensitivity_level`.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: El 0% de los documentos en Borrador o En revisión aparece en listados, búsquedas o
  dashboard de usuarios que no son su autor, aprobadores activos ni ADMIN.
- **SC-002**: El 100% de los intentos de acceso directo a un documento no visible se rechaza y
  queda registrado en la bitácora.
- **SC-003**: Ningún documento RESTRICTED o CONFIDENTIAL es visible para un usuario no ADMIN en
  ningún estado del flujo.
- **SC-004**: Retirar el permiso de aprobar surte efecto en la siguiente consulta del usuario,
  sin cerrar su sesión.
- **SC-005**: Sin documentos en flujo, los resultados del listado, la búsqueda y la ficha son
  idénticos a los anteriores para cada rol.
- **SC-006**: La búsqueda con filtro de estado responde en menos de 3 segundos con 10.000
  documentos.
- **SC-007**: Un aprobador localiza todos los documentos que esperan revisión con un solo filtro.
- **SC-008**: Tras la actualización correctiva, el 100% de los documentos preexistentes aparecen
  Sin flujo.

## Assumptions

- HU-29 (sensibilidad), HU-32 (permiso de aprobar, consulta `isActiveApprover`) y HU-33 (estado
  del flujo, índice `idx_documents_workflow_status`) ya están implementadas; esta historia no
  añade columnas ni índices, solo la actualización correctiva de datos de FR-014.
- La especificación de HU-33 (FR-012, User Story 5) queda superada por FR-014 en lo relativo al
  estado de los documentos preexistentes.
- El endpoint `/approval-history` aún no existe (llega con HU-41, entrega 1.3.0). La regla de
  acceso directo de esta historia queda lista para reutilizarse allí; HU-41 solo debe invocarla.
- "Autor" es el usuario que cargó el documento (`uploaded_by`).
- EDITOR recibe las cinco opciones de estado en el panel de filtros porque puede ser autor de
  borradores; los resultados siguen sujetos a FR-001.
- La etiqueta de color del estado es responsabilidad del cliente web (HU-41); el backend entrega
  el valor del estado.
- Punto abierto P-01 se resuelve con la opción (a) recomendada: HU-29 prevalece sin excepciones.
- La bandeja de pendientes (HU-36), el envío, la aprobación, la devolución y el archivo quedan
  fuera de alcance; en 1.1.0 ningún documento entra al flujo, así que los cambios visibles se
  limitan al nuevo dato y filtro de estado.
- Los cambios de esta historia deben quedar en `CHANGELOG.md` como establece la constitución.
