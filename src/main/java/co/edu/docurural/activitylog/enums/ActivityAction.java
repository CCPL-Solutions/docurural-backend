package co.edu.docurural.activitylog.enums;

/**
 * Tipos de acciones auditables registradas en {@code activity_log}.
 */
public enum ActivityAction {
    LOGIN,
    LOGOUT,
    UPLOAD,
    DOWNLOAD,
    VIEW,
    EDIT_DOC,
    DELETE_DOC,
    CREATE_USER,
    EDIT_USER,
    ACTIVATE_USER,
    DEACTIVATE_USER,
    CREATE_CATEGORY,
    EDIT_CATEGORY,
    ACTIVATE_CATEGORY,
    DEACTIVATE_CATEGORY,
    SEARCH,
    ACCESS_DENIED,
    SUBMIT_DOC,
    APPROVE_DOC,
    RETURN_DOC
}
