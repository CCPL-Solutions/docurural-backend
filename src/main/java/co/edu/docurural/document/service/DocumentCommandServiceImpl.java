package co.edu.docurural.document.service;

import co.edu.docurural.activitylog.enums.ActivityAction;
import co.edu.docurural.activitylog.service.ActivityLogService;
import co.edu.docurural.category.entity.Category;
import co.edu.docurural.category.enums.CategoryStatus;
import co.edu.docurural.category.repository.CategoryRepository;
import co.edu.docurural.category.service.CategoryQueryService;
import co.edu.docurural.document.dto.DeleteDocumentResponseDto;
import co.edu.docurural.document.dto.UpdateDocumentMetadataRequestDto;
import co.edu.docurural.document.dto.UpdateDocumentMetadataResponseDto;
import co.edu.docurural.document.dto.UploadDocumentRequestDto;
import co.edu.docurural.document.dto.UploadDocumentResponseDto;
import co.edu.docurural.document.entity.Document;
import co.edu.docurural.document.entity.DocumentApprovalEvent;
import co.edu.docurural.document.enums.DocumentApprovalEventType;
import co.edu.docurural.document.enums.DocumentFormat;
import co.edu.docurural.document.enums.DocumentStatus;
import co.edu.docurural.document.enums.DocumentWorkflowStatus;
import co.edu.docurural.document.mapper.DocumentMapper;
import co.edu.docurural.document.repository.DocumentApprovalEventRepository;
import co.edu.docurural.document.repository.DocumentRepository;
import co.edu.docurural.document.storage.FileStorageService;
import co.edu.docurural.document.storage.StoredFile;
import co.edu.docurural.shared.audit.AuditContext;
import co.edu.docurural.shared.enums.SensitivityLevel;
import co.edu.docurural.shared.exception.BusinessErrorCode;
import co.edu.docurural.shared.exception.BusinessRuleException;
import co.edu.docurural.shared.exception.ConflictException;
import co.edu.docurural.shared.exception.FieldValidationException;
import co.edu.docurural.shared.exception.ResourceNotFoundException;
import co.edu.docurural.shared.util.FieldChange;
import co.edu.docurural.shared.util.FieldUpdater;
import co.edu.docurural.shared.util.FileNameSanitizer;
import co.edu.docurural.shared.util.MessageResolver;
import co.edu.docurural.user.entity.User;
import co.edu.docurural.user.enums.UserRole;
import co.edu.docurural.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Operaciones de escritura sobre documentos (DOC-03..DOC-06 / HU-09..HU-14).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentCommandServiceImpl implements DocumentCommandService {

    private static final int MIN_CHANGE_REASON_LENGTH = 10;
    /** Nombre del campo del request en {@code fieldErrors} (HU-40). */
    private static final String CHANGE_REASON_FIELD = "changeReason";
    private static final String SENSITIVITY_FIELD = "sensitivityLevel";

    private final DocumentRepository documentRepository;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final ActivityLogService activityLogService;
    private final FileValidationService fileValidationService;
    private final DocumentHashService documentHashService;
    private final FileStorageService fileStorageService;
    private final MessageResolver messageResolver;
    private final DocumentMapper documentMapper;
    private final SensitivityPolicy sensitivityPolicy;
    private final CategoryQueryService categoryQueryService;
    private final DocumentApprovalEventRepository documentApprovalEventRepository;

    @Override
    @Transactional
    public UploadDocumentResponseDto upload(UploadDocumentRequestDto request, MultipartFile file, AuditContext audit) {
        Long actorId = requireActorUserId(audit);

        Category category = categoryRepository.findById(request.categoryId())
                .filter(c -> c.getStatus() == CategoryStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException(
                        messageResolver.get("document.category.not-found")));

        User actor = userRepository.findById(actorId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        messageResolver.get("user.not-found", actorId)));

        sensitivityPolicy.validateRequestedLevel(request.sensitivityLevel(), category.getDefaultSensitivityLevel());
        sensitivityPolicy.validateRolePermission(actor.getRole(), request.sensitivityLevel());

        Document saved = processSingleFile(
                file, request.title(), category,
                request.responsibleArea(), request.documentDate(), request.description(),
                request.sensitivityLevel(), "Archivo: ", actorId, audit);

        log.info("Documento cargado: id={} title='{}' format={} sensitivityLevel={} workflowStatus={} uploadedBy={}",
                saved.getId(), saved.getTitle(), saved.getFileFormat(), saved.getSensitivityLevel(),
                saved.getWorkflowStatus(), actorId);

        return documentMapper.toUploadResponse(saved,
                messageResolver.get(uploadMessageKey(saved.getWorkflowStatus())));
    }

    @Override
    @Transactional
    public UpdateDocumentMetadataResponseDto updateMetadata(Long id, UpdateDocumentMetadataRequestDto request, AuditContext audit) {
        Long actorId = requireActorUserId(audit);

        Document document = findActiveForUpdate(id);

        Category category = categoryRepository.findById(request.categoryId())
                .filter(c -> c.getStatus() == CategoryStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException(
                        messageResolver.get("document.category.not-found")));

        User actor = userRepository.findById(actorId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        messageResolver.get("user.not-found", actorId)));

        assertCanEditMetadata(document, actor);
        Optional<String> changeReason = requireChangeReasonIfApproved(document, request.changeReason());

        sensitivityPolicy.validateRequestedLevel(request.sensitivityLevel(), category.getDefaultSensitivityLevel());
        sensitivityPolicy.validateRolePermission(actor.getRole(), request.sensitivityLevel());

        List<FieldChange> changes = applyMetadataUpdates(document, request, category);
        if (changes.isEmpty()) {
            log.info("Edición de metadatos sin cambios: documentId={} requestedBy={}", id, actorId);
            return documentMapper.toUpdateMetadataResponse(
                    document, messageResolver.get("document.updated.no-changes"));
        }

        Document updated = documentRepository.save(document);
        // El evento va antes que la bitácora (REQUIRES_NEW): si falla, no queda un EDIT_DOC de una edición revertida.
        changeReason.ifPresent(reason -> recordMetadataChangedEvent(updated, reason, actorId));
        activityLogService.record(ActivityAction.EDIT_DOC, audit, updated.getId(),
                editDetail(changes, changeReason));

        log.info("Metadatos actualizados: documentId={} modifiedFields={} requestedBy={}",
                updated.getId(), changes.stream().map(FieldChange::field).toList(), actorId);

        return documentMapper.toUpdateMetadataResponse(updated, messageResolver.get("document.updated.success"));
    }

    @Override
    @Transactional
    public DeleteDocumentResponseDto deleteLogical(Long id, AuditContext audit) {
        Long actorId = requireActorUserId(audit);

        Document document = findActiveForUpdate(id);

        // Los documentos oficiales del trámite no se eliminan sin valoración documental (HU-40, D-10).
        if (!document.isDeletable()) {
            throw new ConflictException(messageResolver.get("document.delete.not-allowed"));
        }

        document.markAsDeleted();
        Document deleted = documentRepository.save(document);

        activityLogService.record(ActivityAction.DELETE_DOC, audit, deleted.getId(),
                "Título: " + deleted.getTitle());

        log.info("Documento eliminado lógicamente: documentId={} requestedBy={}", deleted.getId(), actorId);

        return documentMapper.toDeleteResponse(deleted, messageResolver.get("document.deleted.success"));
    }

    @Override
    @Transactional
    public Document uploadSingleForBatch(MultipartFile file, String title, Long categoryId,
                                          String responsibleArea, LocalDate documentDate,
                                          SensitivityLevel sensitivityLevel, AuditContext audit) {
        Long actorId = requireActorUserId(audit);

        Category category = categoryRepository.findById(categoryId)
                .filter(c -> c.getStatus() == CategoryStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException(
                        messageResolver.get("document.category.not-found")));

        User actor = userRepository.findById(actorId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        messageResolver.get("user.not-found", actorId)));

        sensitivityPolicy.validateRequestedLevel(sensitivityLevel, category.getDefaultSensitivityLevel());
        sensitivityPolicy.validateRolePermission(actor.getRole(), sensitivityLevel);

        Document saved = processSingleFile(
                file, title, category, responsibleArea, documentDate,
                null, sensitivityLevel, "Carga múltiple — Archivo: ", actorId, audit);

        log.info("Documento cargado (lote): id={} title='{}' format={} sensitivityLevel={} workflowStatus={} uploadedBy={}",
                saved.getId(), saved.getTitle(), saved.getFileFormat(), saved.getSensitivityLevel(),
                saved.getWorkflowStatus(), actorId);

        return saved;
    }

    /**
     * Regla de HU-13 (ADMIN, o EDITOR autor) y, después, el bloqueo por estado del flujo (HU-40). El
     * permiso va primero para no revelar el estado a quien no puede editar.
     */
    private void assertCanEditMetadata(Document document, User actor) {
        boolean canEditAny = actor.getRole() == UserRole.ADMIN;
        boolean canEditOwn = actor.getRole() == UserRole.EDITOR
                && actor.getId().equals(document.getUploadedBy().getId());
        if (!canEditAny && !canEditOwn) {
            throw new BusinessRuleException(BusinessErrorCode.FORBIDDEN,
                    messageResolver.get("document.edit.forbidden"));
        }
        if (document.isMetadataLockedFor(actor.getRole())) {
            throw new ConflictException(messageResolver.get(lockedMessageKey(document.getWorkflowStatus())));
        }
    }

    private static String lockedMessageKey(DocumentWorkflowStatus status) {
        return switch (status) {
            case IN_REVIEW -> "document.edit.locked.in-review";
            case APPROVED -> "document.edit.locked.approved";
            case ARCHIVED -> "document.edit.locked.archived";
            default -> throw new IllegalStateException("Estado sin bloqueo de edición: " + status);
        };
    }

    /**
     * Motivo del cambio sin espacios externos, obligatorio solo en documentos aprobados (HU-40). En los
     * demás estados se ignora y el resultado es vacío.
     */
    private Optional<String> requireChangeReasonIfApproved(Document document, String rawReason) {
        if (!document.requiresChangeReason()) {
            return Optional.empty();
        }
        if (rawReason == null || rawReason.isBlank()) {
            throw new FieldValidationException(CHANGE_REASON_FIELD,
                    messageResolver.get("document.change-reason.required"));
        }
        String reason = rawReason.strip();
        if (reason.length() < MIN_CHANGE_REASON_LENGTH) {
            throw new FieldValidationException(CHANGE_REASON_FIELD,
                    messageResolver.get("document.change-reason.min", MIN_CHANGE_REASON_LENGTH));
        }
        return Optional.of(reason);
    }

    /** Evento del historial en la misma transacción que la edición: si falla, la edición se revierte. */
    private void recordMetadataChangedEvent(Document document, String reason, Long actorId) {
        documentApprovalEventRepository.save(DocumentApprovalEvent.builder()
                .documentId(document.getId())
                .cycleNumber(document.getCycleNumber())
                .eventType(DocumentApprovalEventType.METADATA_CHANGED)
                .userId(actorId)
                .comment(reason)
                .build());
    }

    /**
     * Detalle de EDIT_DOC. Con motivo (documento aprobado): valores anterior y nuevo de cada campo
     * (HU-40 criterio 6). Sin motivo: el formato del MVP, que solo detalla la transición de sensibilidad.
     */
    private static String editDetail(List<FieldChange> changes, Optional<String> changeReason) {
        return changeReason
                .map(reason -> "motivo: " + reason + "; campos: "
                        + changes.stream().map(FieldChange::describe).collect(Collectors.joining(", ")))
                .orElseGet(() -> "Campos modificados: " + legacyFieldNames(changes));
    }

    private static List<String> legacyFieldNames(List<FieldChange> changes) {
        return changes.stream()
                .map(change -> SENSITIVITY_FIELD.equals(change.field()) ? change.describe() : change.field())
                .toList();
    }

    private List<FieldChange> applyMetadataUpdates(Document document,
                                                   UpdateDocumentMetadataRequestDto request,
                                                   Category category) {
        List<FieldChange> changes = new ArrayList<>(
                FieldUpdater.of(document)
                        .setIfChanged("title", request.title(), document::getTitle, document::setTitle)
                        .setIfChanged("responsibleArea", request.responsibleArea(),
                                document::getResponsibleArea, document::setResponsibleArea)
                        .setIfChanged("documentDate", request.documentDate(),
                                document::getDocumentDate, document::setDocumentDate)
                        .setIfPresent("description", request.description(),
                                document::getDescription, document::setDescription)
                        .changes());

        Long previousCategoryId = document.getCategory().getId();
        if (!category.getId().equals(previousCategoryId)) {
            document.setCategory(category);
            changes.add(new FieldChange("categoryId", previousCategoryId, category.getId()));
        }

        SensitivityLevel previousLevel = document.getSensitivityLevel();
        if (previousLevel != request.sensitivityLevel()) {
            document.setSensitivityLevel(request.sensitivityLevel());
            changes.add(new FieldChange(SENSITIVITY_FIELD, previousLevel, request.sensitivityLevel()));
        }

        return changes;
    }

    private Document processSingleFile(MultipartFile file, String title, Category category,
                                       String responsibleArea, LocalDate documentDate,
                                       String description, SensitivityLevel sensitivityLevel,
                                       String activityDetailPrefix, Long actorId, AuditContext audit) {
        validateFile(file);
        String fileHash = documentHashService.calculateSha256(file).orElse(null);
        DocumentFormat format = fileValidationService.validate(file);
        // Se consulta en cada carga para que un cambio del indicador aplique desde la siguiente (HU-33).
        DocumentWorkflowStatus workflowStatus = DocumentWorkflowStatus.initialFor(
                categoryQueryService.requiresApproval(category.getId()));
        StoredFile stored = storeWithRollback(file, format);
        Document document = buildDocument(title, category, responsibleArea, documentDate,
                description, sensitivityLevel, stored, format, file, actorId, fileHash);
        document.setWorkflowStatus(workflowStatus);
        Document saved = documentRepository.save(document);
        activityLogService.record(ActivityAction.UPLOAD, audit, saved.getId(),
                activityDetailPrefix + saved.getOriginalFileName()
                        + "; workflow_status: " + saved.getWorkflowStatus().name());
        return saved;
    }

    private static String uploadMessageKey(DocumentWorkflowStatus workflowStatus) {
        return workflowStatus == DocumentWorkflowStatus.DRAFT
                ? "document.uploaded.draft"
                : "document.uploaded.success";
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessRuleException(BusinessErrorCode.INVALID_ARGUMENT,
                    messageResolver.get("document.file.empty"));
        }
    }

    private StoredFile storeWithRollback(MultipartFile file, DocumentFormat format) {
        StoredFile stored = fileStorageService.store(file, format);
        String relativePath = stored.relativePath();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK || status == STATUS_UNKNOWN) {
                        fileStorageService.delete(relativePath);
                    }
                }
            });
        }
        return stored;
    }

    private Document buildDocument(String title, Category category, String responsibleArea,
                                   LocalDate documentDate, String description,
                                   SensitivityLevel sensitivityLevel, StoredFile stored,
                                   DocumentFormat format, MultipartFile file, Long actorId,
                                   String fileHash) {
        return Document.builder()
                .title(title)
                .description(description)
                .category(category)
                .responsibleArea(responsibleArea)
                .documentDate(documentDate)
                .filePath(stored.relativePath())
                .originalFileName(FileNameSanitizer.sanitize(file.getOriginalFilename()))
                .fileFormat(format)
                .fileSizeBytes(file.getSize())
                .fileHash(fileHash)
                .uploadedBy(userRepository.getReferenceById(actorId))
                .sensitivityLevel(sensitivityLevel)
                .build();
    }

    @Override
    @Transactional
    public int raiseSensitivityForCategory(Long categoryId, SensitivityLevel newLevel, AuditContext audit) {
        Collection<SensitivityLevel> levelsToUpdate = Arrays.stream(SensitivityLevel.values())
                .filter(level -> level.compareTo(newLevel) < 0)
                .collect(Collectors.toList());

        if (levelsToUpdate.isEmpty()) {
            return 0;
        }

        int updated = documentRepository.raiseSensitivityForActiveDocuments(categoryId, newLevel, levelsToUpdate);
        log.info("Documentos reclasificados por cambio de categoría: categoryId={} newLevel={} count={}",
                categoryId, newLevel, updated);
        return updated;
    }

    /**
     * Mismo bloqueo de fila que las transiciones del flujo: la edición o eliminación se evalúa
     * contra el estado final (HU-40 FR-013).
     */
    private Document findActiveForUpdate(Long id) {
        return documentRepository.findForUpdateByIdAndStatus(id, DocumentStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException(
                        messageResolver.get("document.not-found", id)));
    }

    private static Long requireActorUserId(AuditContext audit) {
        if (audit == null) throw new IllegalArgumentException("audit no puede ser null");
        return audit.requireActorUserId();
    }
}
