package co.edu.docurural.document.service;

import co.edu.docurural.activitylog.enums.ActivityAction;
import co.edu.docurural.activitylog.service.ActivityLogService;
import co.edu.docurural.category.entity.Category;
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
import co.edu.docurural.shared.exception.ConflictException;
import co.edu.docurural.shared.exception.FieldValidationException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import co.edu.docurural.document.enums.DocumentFormat;
import co.edu.docurural.document.enums.DocumentStatus;
import co.edu.docurural.document.enums.DocumentWorkflowStatus;
import co.edu.docurural.document.repository.DocumentApprovalEventRepository;
import co.edu.docurural.document.repository.DocumentRepository;
import co.edu.docurural.document.storage.FileStorageService;
import co.edu.docurural.document.storage.StoredFile;
import co.edu.docurural.shared.audit.AuditContext;
import co.edu.docurural.shared.enums.SensitivityLevel;
import co.edu.docurural.shared.exception.BusinessErrorCode;
import co.edu.docurural.shared.exception.BusinessRuleException;
import co.edu.docurural.shared.exception.ResourceNotFoundException;
import co.edu.docurural.shared.util.MessageResolver;
import co.edu.docurural.support.TestFixtures;
import co.edu.docurural.user.entity.User;
import co.edu.docurural.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import co.edu.docurural.document.mapper.DocumentMapper;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import co.edu.docurural.user.enums.UserRole;

import java.util.Collection;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentCommandServiceTest {

    private static final Long ACTOR_ID = 10L;
    private static final AuditContext AUDIT = new AuditContext(ACTOR_ID, "127.0.0.1");

    @Mock
    DocumentRepository documentRepository;
    @Mock
    CategoryRepository categoryRepository;
    @Mock
    UserRepository userRepository;
    @Mock
    ActivityLogService activityLogService;
    @Mock
    FileValidationService fileValidationService;
    @Mock
    DocumentHashService documentHashService;
    @Mock
    FileStorageService fileStorageService;
    @Mock
    MessageResolver messageResolver;
    @Mock
    SensitivityPolicy sensitivityPolicy;
    @Mock
    CategoryQueryService categoryQueryService;
    @Mock
    DocumentApprovalEventRepository documentApprovalEventRepository;
    @Spy
    DocumentMapper documentMapper = Mappers.getMapper(DocumentMapper.class);

    @InjectMocks
    DocumentCommandServiceImpl documentCommandService;

    @BeforeEach
    void stubMessageResolver() {
        lenient().when(messageResolver.get(anyString()))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(messageResolver.get(anyString(), any()))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(documentHashService.calculateSha256(any()))
                .thenReturn(Optional.empty());
        lenient().when(categoryQueryService.requiresApproval(any()))
                .thenReturn(false);
    }

    // ------------------------------------------------------------------
    // upload() - happy path
    // ------------------------------------------------------------------

    @Test
    void upload_persistsDocumentAndLogsActivity_whenAllValid() {
        Category category = TestFixtures.categoryActive(1L, "Actas");
        User uploader = TestFixtures.userAdmin(ACTOR_ID);
        UploadDocumentRequestDto request = TestFixtures.uploadDocumentRequest(1L);
        MockMultipartFile file = new MockMultipartFile("file", "acta.pdf", "application/pdf", new byte[100]);

        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(uploader));
        when(fileValidationService.validate(file)).thenReturn(DocumentFormat.PDF);
        when(fileStorageService.store(file, DocumentFormat.PDF))
                .thenReturn(new StoredFile("2026/05/uuid.pdf"));
        when(userRepository.getReferenceById(ACTOR_ID)).thenReturn(uploader);
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> {
            Document d = inv.getArgument(0);
            d.setId(48L);
            return d;
        });

        UploadDocumentResponseDto response = documentCommandService.upload(request, file, AUDIT);

        assertThat(response.id()).isEqualTo(48L);
        assertThat(response.category()).isEqualTo("Actas");
        assertThat(response.fileFormat()).isEqualTo("PDF");
        assertThat(response.originalFileName()).isEqualTo("acta.pdf");
        assertThat(response.fileSizeBytes()).isEqualTo(100L);

        ArgumentCaptor<Document> captor = ArgumentCaptor.forClass(Document.class);
        verify(documentRepository).save(captor.capture());
        assertThat(captor.getValue().getFilePath()).isEqualTo("2026/05/uuid.pdf");
        assertThat(captor.getValue().getUploadedBy()).isEqualTo(uploader);

        verify(activityLogService).record(eq(ActivityAction.UPLOAD), eq(AUDIT), eq(48L), anyString());
    }

    @Test
    void upload_throwsOnNullAudit() {
        UploadDocumentRequestDto request = TestFixtures.uploadDocumentRequest(1L);
        MockMultipartFile file = new MockMultipartFile("file", "f.pdf", "application/pdf", new byte[10]);

        assertThatThrownBy(() -> documentCommandService.upload(request, file, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void upload_throwsOnAuditWithNullActorId() {
        UploadDocumentRequestDto request = TestFixtures.uploadDocumentRequest(1L);
        MockMultipartFile file = new MockMultipartFile("file", "f.pdf", "application/pdf", new byte[10]);

        assertThatThrownBy(() -> documentCommandService.upload(request, file, new AuditContext(null, "127.0.0.1")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void upload_throwsNotFound_whenCategoryDoesNotExist() {
        UploadDocumentRequestDto request = TestFixtures.uploadDocumentRequest(99L);
        MockMultipartFile file = new MockMultipartFile("file", "f.pdf", "application/pdf", new byte[10]);

        when(categoryRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> documentCommandService.upload(request, file, AUDIT))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(fileValidationService, never()).validate(any());
        verify(documentRepository, never()).save(any());
    }

    @Test
    void upload_throwsNotFound_whenCategoryIsInactive() {
        Category inactive = TestFixtures.categoryInactive(1L, "Actas");
        UploadDocumentRequestDto request = TestFixtures.uploadDocumentRequest(1L);
        MockMultipartFile file = new MockMultipartFile("file", "f.pdf", "application/pdf", new byte[10]);

        when(categoryRepository.findById(1L)).thenReturn(Optional.of(inactive));

        assertThatThrownBy(() -> documentCommandService.upload(request, file, AUDIT))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void upload_propagatesPayloadTooLarge_fromValidationService() {
        Category category = TestFixtures.categoryActive(1L, "Actas");
        User uploader = TestFixtures.userAdmin(ACTOR_ID);
        UploadDocumentRequestDto request = TestFixtures.uploadDocumentRequest(1L);
        MockMultipartFile file = new MockMultipartFile("file", "big.pdf", "application/pdf", new byte[100]);

        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(uploader));
        when(fileValidationService.validate(file))
                .thenThrow(new BusinessRuleException(BusinessErrorCode.PAYLOAD_TOO_LARGE, "too large"));

        assertThatThrownBy(() -> documentCommandService.upload(request, file, AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .extracting(e -> ((BusinessRuleException) e).getCode())
                .isEqualTo(BusinessErrorCode.PAYLOAD_TOO_LARGE);

        verify(documentRepository, never()).save(any());
    }

    @Test
    void upload_propagatesUnsupportedMediaType_fromValidationService() {
        Category category = TestFixtures.categoryActive(1L, "Actas");
        User uploader = TestFixtures.userAdmin(ACTOR_ID);
        UploadDocumentRequestDto request = TestFixtures.uploadDocumentRequest(1L);
        MockMultipartFile file = new MockMultipartFile("file", "hack.pdf", "text/plain", new byte[100]);

        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(uploader));
        when(fileValidationService.validate(file))
                .thenThrow(new BusinessRuleException(BusinessErrorCode.UNSUPPORTED_MEDIA_TYPE, "bad mime"));

        assertThatThrownBy(() -> documentCommandService.upload(request, file, AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .extracting(e -> ((BusinessRuleException) e).getCode())
                .isEqualTo(BusinessErrorCode.UNSUPPORTED_MEDIA_TYPE);
    }

    // ------------------------------------------------------------------
    // updateMetadata()
    // ------------------------------------------------------------------

    @Test
    void updateMetadata_updatesAndLogs_whenAdminAndChangesDetected() {
        Category currentCategory = TestFixtures.categoryActive(1L, "Actas");
        Category newCategory = TestFixtures.categoryActive(2L, "Informes");
        User admin = TestFixtures.userAdmin(ACTOR_ID);
        User uploader = TestFixtures.userEditor(33L);
        Document doc = TestFixtures.documentActive(48L, currentCategory, uploader);
        UpdateDocumentMetadataRequestDto request = new UpdateDocumentMetadataRequestDto(
                "Acta Consejo Directivo Marzo 2026 - Revisado", 2L, "Secretaría",
                doc.getDocumentDate().plusDays(1), "Versión corregida del acta", SensitivityLevel.INTERNAL, null);

        when(documentRepository.findForUpdateByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(doc));
        when(categoryRepository.findById(2L)).thenReturn(Optional.of(newCategory));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(admin));
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdateDocumentMetadataResponseDto response = documentCommandService.updateMetadata(48L, request, AUDIT);

        assertThat(response.id()).isEqualTo(48L);
        assertThat(response.title()).isEqualTo("Acta Consejo Directivo Marzo 2026 - Revisado");
        assertThat(response.category()).isEqualTo("Informes");
        assertThat(response.responsibleArea()).isEqualTo("Secretaría");

        verify(documentRepository).save(doc);
        verify(activityLogService).record(eq(ActivityAction.EDIT_DOC), eq(AUDIT), eq(48L), anyString());
    }

    @Test
    void updateMetadata_keepsDescription_whenDescriptionOmitted() {
        Category category = TestFixtures.categoryActive(1L, "Actas");
        User admin = TestFixtures.userAdmin(ACTOR_ID);
        User uploader = TestFixtures.userEditor(20L);
        Document doc = TestFixtures.documentActive(48L, category, uploader);
        String originalDescription = doc.getDescription();
        UpdateDocumentMetadataRequestDto request = new UpdateDocumentMetadataRequestDto(
                "Acta Consejo Directivo Marzo 2026 - Revisado", 1L,
                doc.getResponsibleArea(), doc.getDocumentDate(), null, SensitivityLevel.INTERNAL, null);

        when(documentRepository.findForUpdateByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(doc));
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(admin));
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> inv.getArgument(0));

        documentCommandService.updateMetadata(48L, request, AUDIT);

        assertThat(doc.getDescription()).isEqualTo(originalDescription);
        verify(activityLogService).record(eq(ActivityAction.EDIT_DOC), eq(AUDIT), eq(48L), anyString());
    }

    @Test
    void updateMetadata_returnsSuccessWithoutSavingOrLogging_whenNoChangesDetected() {
        Category category = TestFixtures.categoryActive(1L, "Actas");
        User admin = TestFixtures.userAdmin(ACTOR_ID);
        Document doc = TestFixtures.documentActive(48L, category, TestFixtures.userEditor(30L));
        UpdateDocumentMetadataRequestDto request = new UpdateDocumentMetadataRequestDto(
                doc.getTitle(), category.getId(), doc.getResponsibleArea(), doc.getDocumentDate(), null, SensitivityLevel.INTERNAL, null);

        when(documentRepository.findForUpdateByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(doc));
        when(categoryRepository.findById(category.getId())).thenReturn(Optional.of(category));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(admin));

        UpdateDocumentMetadataResponseDto response = documentCommandService.updateMetadata(48L, request, AUDIT);

        assertThat(response.id()).isEqualTo(48L);
        assertThat(response.message()).isEqualTo("document.updated.no-changes");
        verify(documentRepository, never()).save(any());
        verify(activityLogService, never()).record(eq(ActivityAction.EDIT_DOC), any(), anyLong(), anyString());
    }

    @Test
    void updateMetadata_throwsForbidden_whenEditorAttemptsToEditForeignDocument() {
        Long editorActorId = 50L;
        AuditContext editorAudit = new AuditContext(editorActorId, "127.0.0.1");
        Category category = TestFixtures.categoryActive(1L, "Actas");
        User editor = TestFixtures.userEditor(editorActorId);
        User foreignUploader = TestFixtures.userEditor(77L);
        Document doc = TestFixtures.documentActive(48L, category, foreignUploader);
        UpdateDocumentMetadataRequestDto request = TestFixtures.updateDocumentMetadataRequest(1L);

        when(documentRepository.findForUpdateByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(doc));
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(userRepository.findById(editorActorId)).thenReturn(Optional.of(editor));
        when(messageResolver.get("document.edit.forbidden")).thenReturn("No tiene permisos para editar este documento");

        assertThatThrownBy(() -> documentCommandService.updateMetadata(48L, request, editorAudit))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(ex -> {
                    BusinessRuleException businessEx = (BusinessRuleException) ex;
                    assertThat(businessEx.getCode()).isEqualTo(BusinessErrorCode.FORBIDDEN);
                    assertThat(businessEx.getMessage()).isEqualTo("No tiene permisos para editar este documento");
                });

        verify(documentRepository, never()).save(any());
        verify(activityLogService, never()).record(eq(ActivityAction.EDIT_DOC), any(), anyLong(), anyString());
    }

    @Test
    void updateMetadata_throwsNotFound_whenCategoryIsInactive() {
        Category inactiveCategory = TestFixtures.categoryInactive(9L, "Actas");
        Document doc = TestFixtures.documentActive(48L, TestFixtures.categoryActive(1L, "Actas"), TestFixtures.userEditor(12L));
        UpdateDocumentMetadataRequestDto request = TestFixtures.updateDocumentMetadataRequest(9L);

        when(documentRepository.findForUpdateByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(doc));
        when(categoryRepository.findById(9L)).thenReturn(Optional.of(inactiveCategory));

        assertThatThrownBy(() -> documentCommandService.updateMetadata(48L, request, AUDIT))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(documentRepository, never()).save(any());
        verify(activityLogService, never()).record(eq(ActivityAction.EDIT_DOC), any(), anyLong(), anyString());
    }

    // ------------------------------------------------------------------
    // deleteLogical()
    // ------------------------------------------------------------------

    @Test
    void deleteLogical_marksDocumentAsDeletedAndLogs_whenDocumentIsActive() {
        Category category = TestFixtures.categoryActive(1L, "Actas");
        User uploader = TestFixtures.userAdmin(20L);
        Document doc = TestFixtures.documentActive(48L, category, uploader);

        when(documentRepository.findForUpdateByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(doc));
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> inv.getArgument(0));

        DeleteDocumentResponseDto response = documentCommandService.deleteLogical(48L, AUDIT);

        assertThat(response.id()).isEqualTo(48L);
        assertThat(response.message()).isEqualTo("document.deleted.success");
        assertThat(doc.getStatus()).isEqualTo(DocumentStatus.DELETED);

        verify(documentRepository).save(doc);
        verify(activityLogService).record(
                eq(ActivityAction.DELETE_DOC), eq(AUDIT), eq(48L), eq("Título: " + doc.getTitle()));
        verify(fileStorageService, never()).delete(anyString());
    }

    @Test
    void deleteLogical_throwsNotFound_whenDocumentMissingOrAlreadyDeleted() {
        when(documentRepository.findForUpdateByIdAndStatus(99L, DocumentStatus.ACTIVE)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> documentCommandService.deleteLogical(99L, AUDIT))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(documentRepository, never()).save(any());
        verify(activityLogService, never()).record(eq(ActivityAction.DELETE_DOC), any(), anyLong(), anyString());
        verify(fileStorageService, never()).delete(anyString());
    }

    // ------------------------------------------------------------------
    // Compensación de archivo huérfano (C-2)
    // ------------------------------------------------------------------

    @Test
    void upload_deletesStoredFile_whenTransactionIsRolledBack() throws Exception {
        Category category = TestFixtures.categoryActive(1L, "Actas");
        User uploader = TestFixtures.userAdmin(ACTOR_ID);
        UploadDocumentRequestDto request = TestFixtures.uploadDocumentRequest(1L);
        MockMultipartFile file = new MockMultipartFile("file", "acta.pdf", "application/pdf", new byte[100]);

        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(uploader));
        when(fileValidationService.validate(file)).thenReturn(DocumentFormat.PDF);
        when(fileStorageService.store(file, DocumentFormat.PDF)).thenReturn(new StoredFile("2026/05/uuid.pdf"));
        when(userRepository.getReferenceById(ACTOR_ID)).thenReturn(uploader);
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> {
            Document d = inv.getArgument(0);
            d.setId(48L);
            return d;
        });

        TransactionSynchronizationManager.initSynchronization();
        try {
            documentCommandService.upload(request, file, AUDIT);

            List<TransactionSynchronization> synchronizations =
                    TransactionSynchronizationManager.getSynchronizations();
            assertThat(synchronizations).isNotEmpty();
            synchronizations.forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

            verify(fileStorageService).delete("2026/05/uuid.pdf");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void upload_deletesStoredFile_whenTransactionCompletesWithUnknownStatus() throws Exception {
        Category category = TestFixtures.categoryActive(1L, "Actas");
        User uploader = TestFixtures.userAdmin(ACTOR_ID);
        UploadDocumentRequestDto request = TestFixtures.uploadDocumentRequest(1L);
        MockMultipartFile file = new MockMultipartFile("file", "acta.pdf", "application/pdf", new byte[100]);

        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(uploader));
        when(fileValidationService.validate(file)).thenReturn(DocumentFormat.PDF);
        when(fileStorageService.store(file, DocumentFormat.PDF)).thenReturn(new StoredFile("2026/05/uuid.pdf"));
        when(userRepository.getReferenceById(ACTOR_ID)).thenReturn(uploader);
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> {
            Document d = inv.getArgument(0);
            d.setId(48L);
            return d;
        });

        TransactionSynchronizationManager.initSynchronization();
        try {
            documentCommandService.upload(request, file, AUDIT);

            List<TransactionSynchronization> synchronizations =
                    TransactionSynchronizationManager.getSynchronizations();
            assertThat(synchronizations).isNotEmpty();
            synchronizations.forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_UNKNOWN));

            verify(fileStorageService).delete("2026/05/uuid.pdf");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void upload_keepsStoredFile_whenTransactionCommitsSuccessfully() throws Exception {
        Category category = TestFixtures.categoryActive(1L, "Actas");
        User uploader = TestFixtures.userAdmin(ACTOR_ID);
        UploadDocumentRequestDto request = TestFixtures.uploadDocumentRequest(1L);
        MockMultipartFile file = new MockMultipartFile("file", "acta.pdf", "application/pdf", new byte[100]);

        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(uploader));
        when(fileValidationService.validate(file)).thenReturn(DocumentFormat.PDF);
        when(fileStorageService.store(file, DocumentFormat.PDF)).thenReturn(new StoredFile("2026/05/uuid.pdf"));
        when(userRepository.getReferenceById(ACTOR_ID)).thenReturn(uploader);
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> {
            Document d = inv.getArgument(0);
            d.setId(48L);
            return d;
        });

        TransactionSynchronizationManager.initSynchronization();
        try {
            documentCommandService.upload(request, file, AUDIT);

            List<TransactionSynchronization> synchronizations =
                    TransactionSynchronizationManager.getSynchronizations();
            synchronizations.forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED));

            verify(fileStorageService, never()).delete(anyString());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void upload_persistsFileHash_whenSha256IsCalculated() {
        Category category = TestFixtures.categoryActive(1L, "Actas");
        User uploader = TestFixtures.userAdmin(ACTOR_ID);
        UploadDocumentRequestDto request = TestFixtures.uploadDocumentRequest(1L);
        MockMultipartFile file = new MockMultipartFile("file", "acta.pdf", "application/pdf", new byte[100]);

        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(uploader));
        when(documentHashService.calculateSha256(file))
                .thenReturn(Optional.of("3a6eb0790f39ac87c94f3856b2dd2c5d110e6811602261a9a923d3bb23adc8b7"));
        when(fileValidationService.validate(file)).thenReturn(DocumentFormat.PDF);
        when(fileStorageService.store(file, DocumentFormat.PDF)).thenReturn(new StoredFile("2026/05/uuid.pdf"));
        when(userRepository.getReferenceById(ACTOR_ID)).thenReturn(uploader);
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> {
            Document d = inv.getArgument(0);
            d.setId(48L);
            return d;
        });

        documentCommandService.upload(request, file, AUDIT);

        ArgumentCaptor<Document> captor = ArgumentCaptor.forClass(Document.class);
        verify(documentRepository).save(captor.capture());
        assertThat(captor.getValue().getFileHash())
                .isEqualTo("3a6eb0790f39ac87c94f3856b2dd2c5d110e6811602261a9a923d3bb23adc8b7");
    }

    @Test
    void upload_persistsNullFileHash_whenSha256CannotBeCalculated() {
        Category category = TestFixtures.categoryActive(1L, "Actas");
        User uploader = TestFixtures.userAdmin(ACTOR_ID);
        UploadDocumentRequestDto request = TestFixtures.uploadDocumentRequest(1L);
        MockMultipartFile file = new MockMultipartFile("file", "acta.pdf", "application/pdf", new byte[100]);

        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(uploader));
        when(documentHashService.calculateSha256(file)).thenReturn(Optional.empty());
        when(fileValidationService.validate(file)).thenReturn(DocumentFormat.PDF);
        when(fileStorageService.store(file, DocumentFormat.PDF)).thenReturn(new StoredFile("2026/05/uuid.pdf"));
        when(userRepository.getReferenceById(ACTOR_ID)).thenReturn(uploader);
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> {
            Document d = inv.getArgument(0);
            d.setId(48L);
            return d;
        });

        documentCommandService.upload(request, file, AUDIT);

        ArgumentCaptor<Document> captor = ArgumentCaptor.forClass(Document.class);
        verify(documentRepository).save(captor.capture());
        assertThat(captor.getValue().getFileHash()).isNull();
    }

    // ------------------------------------------------------------------
    // HU-28 — Clasificación de sensibilidad documental
    // ------------------------------------------------------------------

    @Test
    void upload_levelBelowCategoryDefault_throwsBusinessRule() {
        Category category = TestFixtures.categoryActive(1L, "Matrículas", SensitivityLevel.RESTRICTED);
        User uploader = TestFixtures.userAdmin(ACTOR_ID);
        UploadDocumentRequestDto request = TestFixtures.uploadDocumentRequest(1L, SensitivityLevel.INTERNAL);
        MockMultipartFile file = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[100]);

        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(uploader));
        doThrow(new BusinessRuleException(BusinessErrorCode.INVALID_ARGUMENT,
                "document.sensitivity.below-category-default"))
                .when(sensitivityPolicy).validateRequestedLevel(SensitivityLevel.INTERNAL, SensitivityLevel.RESTRICTED);

        assertThatThrownBy(() -> documentCommandService.upload(request, file, AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .extracting(e -> ((BusinessRuleException) e).getCode())
                .isEqualTo(BusinessErrorCode.INVALID_ARGUMENT);

        verify(documentRepository, never()).save(any());
    }

    @Test
    void upload_editorRequestsConfidential_throwsForbidden() {
        Category category = TestFixtures.categoryActive(1L, "Actas");
        User editor = TestFixtures.userEditor(ACTOR_ID);
        UploadDocumentRequestDto request = TestFixtures.uploadDocumentRequest(1L, SensitivityLevel.CONFIDENTIAL);
        MockMultipartFile file = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[100]);

        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(editor));
        doThrow(new BusinessRuleException(BusinessErrorCode.FORBIDDEN,
                "document.sensitivity.confidential.forbidden-for-editor"))
                .when(sensitivityPolicy).validateRolePermission(UserRole.EDITOR, SensitivityLevel.CONFIDENTIAL);

        assertThatThrownBy(() -> documentCommandService.upload(request, file, AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .extracting(e -> ((BusinessRuleException) e).getCode())
                .isEqualTo(BusinessErrorCode.FORBIDDEN);

        verify(documentRepository, never()).save(any());
    }

    @Test
    void upload_persistsSensitivityLevel_fromRequest() {
        Category category = TestFixtures.categoryActive(1L, "Actas");
        User uploader = TestFixtures.userAdmin(ACTOR_ID);
        UploadDocumentRequestDto request = TestFixtures.uploadDocumentRequest(1L, SensitivityLevel.RESTRICTED);
        MockMultipartFile file = new MockMultipartFile("file", "acta.pdf", "application/pdf", new byte[100]);

        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(uploader));
        when(fileValidationService.validate(file)).thenReturn(DocumentFormat.PDF);
        when(fileStorageService.store(file, DocumentFormat.PDF)).thenReturn(new StoredFile("2026/05/uuid.pdf"));
        when(userRepository.getReferenceById(ACTOR_ID)).thenReturn(uploader);
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> {
            Document d = inv.getArgument(0);
            d.setId(50L);
            return d;
        });

        documentCommandService.upload(request, file, AUDIT);

        ArgumentCaptor<Document> captor = ArgumentCaptor.forClass(Document.class);
        verify(documentRepository).save(captor.capture());
        assertThat(captor.getValue().getSensitivityLevel()).isEqualTo(SensitivityLevel.RESTRICTED);
    }

    @Test
    void updateMetadata_changesSensitivityLevel_appendsTransitionToActivityDetail() {
        Category category = TestFixtures.categoryActive(1L, "Actas");
        User admin = TestFixtures.userAdmin(ACTOR_ID);
        Document doc = TestFixtures.documentActive(48L, category, TestFixtures.userEditor(20L));
        UpdateDocumentMetadataRequestDto request = new UpdateDocumentMetadataRequestDto(
                doc.getTitle(), 1L, doc.getResponsibleArea(), doc.getDocumentDate(), null,
                SensitivityLevel.RESTRICTED, null);

        when(documentRepository.findForUpdateByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(doc));
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(admin));
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> inv.getArgument(0));

        documentCommandService.updateMetadata(48L, request, AUDIT);

        ArgumentCaptor<String> detailCaptor = ArgumentCaptor.forClass(String.class);
        verify(activityLogService).record(eq(ActivityAction.EDIT_DOC), eq(AUDIT), eq(48L), detailCaptor.capture());
        assertThat(detailCaptor.getValue()).contains("sensitivityLevel: INTERNAL → RESTRICTED");
    }

    @Test
    void updateMetadata_levelBelowCategoryDefault_throwsBusinessRule() {
        Category category = TestFixtures.categoryActive(1L, "Matrículas", SensitivityLevel.RESTRICTED);
        User admin = TestFixtures.userAdmin(ACTOR_ID);
        Document doc = TestFixtures.documentActive(48L, category, TestFixtures.userEditor(20L));
        UpdateDocumentMetadataRequestDto request = new UpdateDocumentMetadataRequestDto(
                doc.getTitle(), 1L, doc.getResponsibleArea(), doc.getDocumentDate(), null,
                SensitivityLevel.INTERNAL, null);

        when(documentRepository.findForUpdateByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(doc));
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(admin));
        doThrow(new BusinessRuleException(BusinessErrorCode.INVALID_ARGUMENT,
                "document.sensitivity.below-category-default"))
                .when(sensitivityPolicy).validateRequestedLevel(SensitivityLevel.INTERNAL, SensitivityLevel.RESTRICTED);

        assertThatThrownBy(() -> documentCommandService.updateMetadata(48L, request, AUDIT))
                .isInstanceOf(BusinessRuleException.class)
                .extracting(e -> ((BusinessRuleException) e).getCode())
                .isEqualTo(BusinessErrorCode.INVALID_ARGUMENT);

        verify(documentRepository, never()).save(any());
    }

    @Test
    void raiseSensitivityForCategory_returnsZero_whenNewLevelIsLowest() {
        int result = documentCommandService.raiseSensitivityForCategory(1L, SensitivityLevel.INTERNAL, AUDIT);

        assertThat(result).isEqualTo(0);
        verify(documentRepository, never()).raiseSensitivityForActiveDocuments(any(), any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void raiseSensitivityForCategory_passesLowerLevelsToRepo_whenNewLevelIsRestricted() {
        when(documentRepository.raiseSensitivityForActiveDocuments(
                eq(5L), eq(SensitivityLevel.RESTRICTED), any())).thenReturn(3);

        int result = documentCommandService.raiseSensitivityForCategory(5L, SensitivityLevel.RESTRICTED, AUDIT);

        assertThat(result).isEqualTo(3);
        ArgumentCaptor<Collection> levelsCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(documentRepository).raiseSensitivityForActiveDocuments(
                eq(5L), eq(SensitivityLevel.RESTRICTED), levelsCaptor.capture());
        assertThat(levelsCaptor.getValue())
                .containsExactlyInAnyOrder(SensitivityLevel.INTERNAL);
    }

    @Test
    @SuppressWarnings("unchecked")
    void raiseSensitivityForCategory_passesAllLowerLevelsToRepo_whenNewLevelIsConfidential() {
        when(documentRepository.raiseSensitivityForActiveDocuments(
                eq(5L), eq(SensitivityLevel.CONFIDENTIAL), any())).thenReturn(7);

        int result = documentCommandService.raiseSensitivityForCategory(5L, SensitivityLevel.CONFIDENTIAL, AUDIT);

        assertThat(result).isEqualTo(7);
        ArgumentCaptor<Collection> levelsCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(documentRepository).raiseSensitivityForActiveDocuments(
                eq(5L), eq(SensitivityLevel.CONFIDENTIAL), levelsCaptor.capture());
        assertThat(levelsCaptor.getValue())
                .containsExactlyInAnyOrder(SensitivityLevel.INTERNAL, SensitivityLevel.RESTRICTED);
    }

    // ------------------------------------------------------------------
    // HU-33 - estado inicial del flujo de aprobación
    // ------------------------------------------------------------------

    private static final String FILE_HASH = "3a6eb0790f39ac87c94f3856b2dd2c5d110e6811602261a9a923d3bb23adc8b7";

    @Test
    void upload_createsDraft_whenCategoryRequiresApproval() {
        MockMultipartFile file = pdfFile();
        stubSuccessfulUpload(TestFixtures.categoryRequiringApproval(1L, "Actas"), file);
        when(categoryQueryService.requiresApproval(1L)).thenReturn(true);

        documentCommandService.upload(TestFixtures.uploadDocumentRequest(1L), file, AUDIT);

        Document saved = captureSavedDocument();
        assertThat(saved.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.DRAFT);
        assertThat(saved.getCycleNumber()).isZero();
    }

    @Test
    void upload_returnsDraftMessageAndStatus_whenCategoryRequiresApproval() {
        MockMultipartFile file = pdfFile();
        stubSuccessfulUpload(TestFixtures.categoryRequiringApproval(1L, "Actas"), file);
        when(categoryQueryService.requiresApproval(1L)).thenReturn(true);

        UploadDocumentResponseDto response =
                documentCommandService.upload(TestFixtures.uploadDocumentRequest(1L), file, AUDIT);

        assertThat(response.workflowStatus()).isEqualTo("DRAFT");
        assertThat(response.message()).isEqualTo("document.uploaded.draft");
    }

    @Test
    void upload_logsWorkflowStatusDraft_whenCategoryRequiresApproval() {
        MockMultipartFile file = pdfFile();
        stubSuccessfulUpload(TestFixtures.categoryRequiringApproval(1L, "Actas"), file);
        when(categoryQueryService.requiresApproval(1L)).thenReturn(true);

        documentCommandService.upload(TestFixtures.uploadDocumentRequest(1L), file, AUDIT);

        verify(activityLogService).record(eq(ActivityAction.UPLOAD), eq(AUDIT), eq(48L),
                eq("Archivo: acta.pdf; workflow_status: DRAFT"));
    }

    @Test
    void upload_calculatesHash_whenDocumentIsDraft() {
        MockMultipartFile file = pdfFile();
        stubSuccessfulUpload(TestFixtures.categoryRequiringApproval(1L, "Actas"), file);
        when(categoryQueryService.requiresApproval(1L)).thenReturn(true);
        when(documentHashService.calculateSha256(file)).thenReturn(Optional.of(FILE_HASH));

        documentCommandService.upload(TestFixtures.uploadDocumentRequest(1L), file, AUDIT);

        Document saved = captureSavedDocument();
        assertThat(saved.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.DRAFT);
        assertThat(saved.getFileHash()).isEqualTo(FILE_HASH);
    }

    @Test
    void upload_readsRequiresApprovalOnEachUpload_whenCalledTwice() {
        MockMultipartFile file = pdfFile();
        stubSuccessfulUpload(TestFixtures.categoryRequiringApproval(1L, "Actas"), file);
        when(categoryQueryService.requiresApproval(1L)).thenReturn(true, false);

        documentCommandService.upload(TestFixtures.uploadDocumentRequest(1L), file, AUDIT);
        documentCommandService.upload(TestFixtures.uploadDocumentRequest(1L), file, AUDIT);

        ArgumentCaptor<Document> captor = ArgumentCaptor.forClass(Document.class);
        verify(documentRepository, times(2)).save(captor.capture());
        assertThat(captor.getAllValues())
                .extracting(Document::getWorkflowStatus)
                .containsExactly(DocumentWorkflowStatus.DRAFT, DocumentWorkflowStatus.NOT_REQUIRED);
        verify(categoryQueryService, times(2)).requiresApproval(1L);
    }

    @Test
    void upload_createsNotRequired_whenCategoryDoesNotRequireApproval() {
        MockMultipartFile file = pdfFile();
        stubSuccessfulUpload(TestFixtures.categoryActive(1L, "Informes"), file);

        documentCommandService.upload(TestFixtures.uploadDocumentRequest(1L), file, AUDIT);

        Document saved = captureSavedDocument();
        assertThat(saved.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.NOT_REQUIRED);
        assertThat(saved.getCycleNumber()).isZero();
    }

    @Test
    void upload_keepsSuccessMessage_whenCategoryDoesNotRequireApproval() {
        MockMultipartFile file = pdfFile();
        stubSuccessfulUpload(TestFixtures.categoryActive(1L, "Informes"), file);

        UploadDocumentResponseDto response =
                documentCommandService.upload(TestFixtures.uploadDocumentRequest(1L), file, AUDIT);

        assertThat(response.workflowStatus()).isEqualTo("NOT_REQUIRED");
        assertThat(response.message()).isEqualTo("document.uploaded.success");
    }

    @Test
    void upload_logsWorkflowStatusNotRequired_whenCategoryDoesNotRequireApproval() {
        MockMultipartFile file = pdfFile();
        stubSuccessfulUpload(TestFixtures.categoryActive(1L, "Informes"), file);

        documentCommandService.upload(TestFixtures.uploadDocumentRequest(1L), file, AUDIT);

        verify(activityLogService).record(eq(ActivityAction.UPLOAD), eq(AUDIT), eq(48L),
                eq("Archivo: acta.pdf; workflow_status: NOT_REQUIRED"));
    }

    @Test
    void upload_doesNotQueryApproval_whenCategoryIsInactive() {
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(TestFixtures.categoryInactive(1L, "Actas")));

        assertThatThrownBy(() -> documentCommandService.upload(
                TestFixtures.uploadDocumentRequest(1L), pdfFile(), AUDIT))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(categoryQueryService, never()).requiresApproval(any());
    }

    @Test
    void upload_doesNotQueryApproval_whenFileValidationFails() {
        MockMultipartFile file = pdfFile();
        when(categoryRepository.findById(1L))
                .thenReturn(Optional.of(TestFixtures.categoryRequiringApproval(1L, "Actas")));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(TestFixtures.userAdmin(ACTOR_ID)));
        when(fileValidationService.validate(file))
                .thenThrow(new BusinessRuleException(BusinessErrorCode.UNSUPPORTED_MEDIA_TYPE, "unsupported"));

        assertThatThrownBy(() -> documentCommandService.upload(TestFixtures.uploadDocumentRequest(1L), file, AUDIT))
                .isInstanceOf(BusinessRuleException.class);

        verify(categoryQueryService, never()).requiresApproval(any());
        verify(documentRepository, never()).save(any());
        verify(activityLogService, never()).record(eq(ActivityAction.UPLOAD), any(), anyLong(), anyString());
    }

    @Test
    void uploadSingleForBatch_createsDraftAndLogsBatchDetail_whenCategoryRequiresApproval() {
        MockMultipartFile file = pdfFile();
        stubSuccessfulUpload(TestFixtures.categoryRequiringApproval(1L, "Actas"), file);
        when(categoryQueryService.requiresApproval(1L)).thenReturn(true);

        Document saved = documentCommandService.uploadSingleForBatch(file, "Acta enero", 1L,
                "Rectoría", LocalDate.of(2026, 1, 15), SensitivityLevel.INTERNAL, AUDIT);

        assertThat(saved.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.DRAFT);
        verify(activityLogService).record(eq(ActivityAction.UPLOAD), eq(AUDIT), eq(48L),
                eq("Carga múltiple — Archivo: acta.pdf; workflow_status: DRAFT"));
    }

    @Test
    void uploadSingleForBatch_createsNotRequired_whenCategoryDoesNotRequireApproval() {
        MockMultipartFile file = pdfFile();
        stubSuccessfulUpload(TestFixtures.categoryActive(1L, "Informes"), file);

        Document saved = documentCommandService.uploadSingleForBatch(file, "Informe enero", 1L,
                "Rectoría", LocalDate.of(2026, 1, 15), SensitivityLevel.INTERNAL, AUDIT);

        assertThat(saved.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.NOT_REQUIRED);
        verify(activityLogService).record(eq(ActivityAction.UPLOAD), eq(AUDIT), eq(48L),
                eq("Carga múltiple — Archivo: acta.pdf; workflow_status: NOT_REQUIRED"));
    }

    @Test
    void updateMetadata_keepsDraft_whenCategoryChangesToOneWithoutApproval() {
        Document doc = TestFixtures.documentDraft(48L,
                TestFixtures.categoryRequiringApproval(1L, "Actas"), TestFixtures.userEditor(33L));
        stubMetadataUpdate(doc, TestFixtures.categoryActive(2L, "Informes"));

        UpdateDocumentMetadataResponseDto response = documentCommandService.updateMetadata(
                48L, TestFixtures.updateDocumentMetadataRequest(2L), AUDIT);

        assertThat(doc.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.DRAFT);
        assertThat(response.category()).isEqualTo("Informes");
        assertThat(response.workflowStatus()).isEqualTo("DRAFT");
        verify(categoryQueryService, never()).requiresApproval(any());
    }

    @Test
    void updateMetadata_keepsNotRequired_whenCategoryChangesToOneRequiringApproval() {
        Document doc = TestFixtures.documentActive(48L,
                TestFixtures.categoryActive(1L, "Informes"), TestFixtures.userEditor(33L));
        stubMetadataUpdate(doc, TestFixtures.categoryRequiringApproval(2L, "Actas"));

        UpdateDocumentMetadataResponseDto response = documentCommandService.updateMetadata(
                48L, TestFixtures.updateDocumentMetadataRequest(2L), AUDIT);

        assertThat(doc.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.NOT_REQUIRED);
        assertThat(response.workflowStatus()).isEqualTo("NOT_REQUIRED");
        verify(categoryQueryService, never()).requiresApproval(any());
    }

    @Test
    void deleteLogical_keepsWorkflowStatus_whenDocumentIsDraft() {
        Document doc = TestFixtures.documentDraft(48L,
                TestFixtures.categoryRequiringApproval(1L, "Actas"), TestFixtures.userAdmin(20L));
        when(documentRepository.findForUpdateByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(doc));
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> inv.getArgument(0));

        documentCommandService.deleteLogical(48L, AUDIT);

        assertThat(doc.getStatus()).isEqualTo(DocumentStatus.DELETED);
        assertThat(doc.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.DRAFT);
    }

    private static MockMultipartFile pdfFile() {
        return new MockMultipartFile("file", "acta.pdf", "application/pdf", new byte[100]);
    }

    private void stubSuccessfulUpload(Category category, MockMultipartFile file) {
        User uploader = TestFixtures.userAdmin(ACTOR_ID);
        when(categoryRepository.findById(category.getId())).thenReturn(Optional.of(category));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(uploader));
        when(fileValidationService.validate(file)).thenReturn(DocumentFormat.PDF);
        when(fileStorageService.store(file, DocumentFormat.PDF)).thenReturn(new StoredFile("2026/05/uuid.pdf"));
        when(userRepository.getReferenceById(ACTOR_ID)).thenReturn(uploader);
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> {
            Document d = inv.getArgument(0);
            d.setId(48L);
            return d;
        });
    }

    private void stubMetadataUpdate(Document doc, Category newCategory) {
        when(documentRepository.findForUpdateByIdAndStatus(doc.getId(), DocumentStatus.ACTIVE)).thenReturn(Optional.of(doc));
        when(categoryRepository.findById(newCategory.getId())).thenReturn(Optional.of(newCategory));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(TestFixtures.userAdmin(ACTOR_ID)));
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private Document captureSavedDocument() {
        ArgumentCaptor<Document> captor = ArgumentCaptor.forClass(Document.class);
        verify(documentRepository).save(captor.capture());
        return captor.getValue();
    }

    // HU-40: restricciones de edición y eliminación según el estado del flujo
    // ------------------------------------------------------------------

    private static final Long AUTHOR_ID = 33L;
    private static final AuditContext AUTHOR_AUDIT = new AuditContext(AUTHOR_ID, "127.0.0.1");
    private static final String VALID_REASON = "Se corrige la fecha del acta digitada mal";

    private void stubEditContext(Document doc, User actor) {
        Category category = doc.getCategory();
        when(documentRepository.findForUpdateByIdAndStatus(doc.getId(), DocumentStatus.ACTIVE))
                .thenReturn(Optional.of(doc));
        when(categoryRepository.findById(category.getId())).thenReturn(Optional.of(category));
        when(userRepository.findById(actor.getId())).thenReturn(Optional.of(actor));
    }

    private void assertNoEditEffects(Document doc, String originalTitle) {
        assertThat(doc.getTitle()).isEqualTo(originalTitle);
        verify(documentRepository, never()).save(any());
        verify(activityLogService, never()).record(any(), any(), any(), any());
        verify(documentApprovalEventRepository, never()).save(any());
    }

    private static void assertConflict(ThrowingCallable call, String expectedKey) {
        assertThatThrownBy(call)
                .isInstanceOf(ConflictException.class)
                .hasMessage(expectedKey);
    }

    /** El motivo del cambio se rechaza como error del campo {@code changeReason} (HU-40). */
    private static void assertChangeReasonFieldError(ThrowingCallable call, String expectedKey) {
        assertThatThrownBy(call)
                .isInstanceOf(FieldValidationException.class)
                .hasMessage(expectedKey)
                .satisfies(ex -> assertThat(((FieldValidationException) ex).getField()).isEqualTo("changeReason"));
    }

    @Test
    void updateMetadata_throwsConflictInReview_whenAuthorEditorEdits() {
        User author = TestFixtures.userEditor(AUTHOR_ID);
        Document doc = TestFixtures.documentInReview(48L, TestFixtures.categoryRequiringApproval(1L, "Actas"), author);
        String originalTitle = doc.getTitle();
        stubEditContext(doc, author);

        assertConflict(() -> documentCommandService.updateMetadata(
                48L, TestFixtures.updateDocumentMetadataRequest(1L), AUTHOR_AUDIT), "document.edit.locked.in-review");

        assertNoEditEffects(doc, originalTitle);
    }

    @Test
    void updateMetadata_throwsConflictInReview_whenAdminEdits() {
        User admin = TestFixtures.userAdmin(ACTOR_ID);
        Document doc = TestFixtures.documentInReview(48L, TestFixtures.categoryRequiringApproval(1L, "Actas"),
                TestFixtures.userEditor(AUTHOR_ID));
        String originalTitle = doc.getTitle();
        stubEditContext(doc, admin);

        assertConflict(() -> documentCommandService.updateMetadata(
                48L, TestFixtures.updateDocumentMetadataRequest(1L, VALID_REASON), AUDIT), "document.edit.locked.in-review");

        assertNoEditEffects(doc, originalTitle);
    }

    @Test
    void updateMetadata_throwsConflictArchived_whenAdminEdits() {
        User admin = TestFixtures.userAdmin(ACTOR_ID);
        Document doc = TestFixtures.documentArchived(48L, TestFixtures.categoryRequiringApproval(1L, "Actas"),
                TestFixtures.userEditor(AUTHOR_ID));
        String originalTitle = doc.getTitle();
        stubEditContext(doc, admin);

        assertConflict(() -> documentCommandService.updateMetadata(
                48L, TestFixtures.updateDocumentMetadataRequest(1L, VALID_REASON), AUDIT), "document.edit.locked.archived");

        assertNoEditEffects(doc, originalTitle);
    }

    @Test
    void updateMetadata_throwsConflictArchived_whenAuthorEditorEdits() {
        User author = TestFixtures.userEditor(AUTHOR_ID);
        Document doc = TestFixtures.documentArchived(48L, TestFixtures.categoryRequiringApproval(1L, "Actas"), author);
        String originalTitle = doc.getTitle();
        stubEditContext(doc, author);

        assertConflict(() -> documentCommandService.updateMetadata(
                48L, TestFixtures.updateDocumentMetadataRequest(1L), AUTHOR_AUDIT), "document.edit.locked.archived");

        assertNoEditEffects(doc, originalTitle);
    }

    @Test
    void updateMetadata_throwsForbidden_whenForeignEditorEditsInReview() {
        User foreignEditor = TestFixtures.userEditor(50L);
        Document doc = TestFixtures.documentInReview(48L, TestFixtures.categoryRequiringApproval(1L, "Actas"),
                TestFixtures.userEditor(AUTHOR_ID));
        String originalTitle = doc.getTitle();
        stubEditContext(doc, foreignEditor);

        assertThatThrownBy(() -> documentCommandService.updateMetadata(
                48L, TestFixtures.updateDocumentMetadataRequest(1L), new AuditContext(50L, "127.0.0.1")))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(ex -> {
                    BusinessRuleException businessEx = (BusinessRuleException) ex;
                    assertThat(businessEx.getCode()).isEqualTo(BusinessErrorCode.FORBIDDEN);
                    assertThat(businessEx.getMessage()).isEqualTo("document.edit.forbidden");
                });

        assertNoEditEffects(doc, originalTitle);
    }

    @Test
    void updateMetadata_throwsConflict_beforeSensitivityRules_whenInReview() {
        User admin = TestFixtures.userAdmin(ACTOR_ID);
        Document doc = TestFixtures.documentInReview(48L, TestFixtures.categoryRequiringApproval(1L, "Actas"),
                TestFixtures.userEditor(AUTHOR_ID));
        stubEditContext(doc, admin);

        assertConflict(() -> documentCommandService.updateMetadata(
                48L, TestFixtures.updateDocumentMetadataRequest(1L, SensitivityLevel.RESTRICTED), AUDIT),
                "document.edit.locked.in-review");

        verify(sensitivityPolicy, never()).validateRequestedLevel(any(), any());
        verify(sensitivityPolicy, never()).validateRolePermission(any(), any());
    }

    @ParameterizedTest
    @EnumSource(value = DocumentWorkflowStatus.class, names = {"IN_REVIEW", "APPROVED", "ARCHIVED"})
    void deleteLogical_throwsConflict_whenDocumentIsNotDeletable(DocumentWorkflowStatus workflowStatus) {
        Document doc = TestFixtures.documentActive(48L, TestFixtures.categoryRequiringApproval(1L, "Actas"),
                TestFixtures.userEditor(AUTHOR_ID));
        doc.setWorkflowStatus(workflowStatus);
        when(documentRepository.findForUpdateByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(doc));

        assertConflict(() -> documentCommandService.deleteLogical(48L, AUDIT), "document.delete.not-allowed");

        assertThat(doc.getStatus()).isEqualTo(DocumentStatus.ACTIVE);
        verify(documentRepository, never()).save(any());
        verify(activityLogService, never()).record(any(), any(), any(), any());
    }

    @Test
    void updateMetadata_updatesApprovedAndRecordsEvent_whenAdminGivesValidReason() {
        User admin = TestFixtures.userAdmin(ACTOR_ID);
        Document doc = TestFixtures.documentApproved(48L, TestFixtures.categoryRequiringApproval(1L, "Actas"),
                TestFixtures.userEditor(AUTHOR_ID));
        doc.setCycleNumber(2);
        doc.setFileHash("a".repeat(64));
        String originalPath = doc.getFilePath();
        stubEditContext(doc, admin);
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdateDocumentMetadataResponseDto response = documentCommandService.updateMetadata(
                48L, TestFixtures.updateDocumentMetadataRequest(1L, "  " + VALID_REASON + "  "), AUDIT);

        assertThat(response.workflowStatus()).isEqualTo("APPROVED");
        assertThat(doc.getWorkflowStatus()).isEqualTo(DocumentWorkflowStatus.APPROVED);
        assertThat(doc.getFilePath()).isEqualTo(originalPath);
        assertThat(doc.getFileHash()).isEqualTo("a".repeat(64));
        assertThat(doc.getCycleNumber()).isEqualTo(2);

        ArgumentCaptor<DocumentApprovalEvent> eventCaptor = ArgumentCaptor.forClass(DocumentApprovalEvent.class);
        verify(documentApprovalEventRepository).save(eventCaptor.capture());
        DocumentApprovalEvent event = eventCaptor.getValue();
        assertThat(event.getDocumentId()).isEqualTo(48L);
        assertThat(event.getEventType()).isEqualTo(DocumentApprovalEventType.METADATA_CHANGED);
        assertThat(event.getCycleNumber()).isEqualTo(2);
        assertThat(event.getUserId()).isEqualTo(ACTOR_ID);
        assertThat(event.getComment()).isEqualTo(VALID_REASON);
        assertThat(event.getFileHashAtEvent()).isNull();

        ArgumentCaptor<String> detailCaptor = ArgumentCaptor.forClass(String.class);
        verify(activityLogService).record(eq(ActivityAction.EDIT_DOC), eq(AUDIT), eq(48L), detailCaptor.capture());
        assertThat(detailCaptor.getValue())
                .startsWith("motivo: " + VALID_REASON + "; campos: ")
                .contains("title: Acta Consejo Directivo Marzo 2026 → Acta Consejo Directivo Marzo 2026 - Revisado");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void updateMetadata_throwsBadRequest_whenApprovedAndReasonMissing(String reason) {
        User admin = TestFixtures.userAdmin(ACTOR_ID);
        Document doc = TestFixtures.documentApproved(48L, TestFixtures.categoryRequiringApproval(1L, "Actas"),
                TestFixtures.userEditor(AUTHOR_ID));
        String originalTitle = doc.getTitle();
        stubEditContext(doc, admin);

        assertChangeReasonFieldError(() -> documentCommandService.updateMetadata(
                48L, TestFixtures.updateDocumentMetadataRequest(1L, reason), AUDIT), "document.change-reason.required");

        assertNoEditEffects(doc, originalTitle);
    }

    @Test
    void updateMetadata_throwsBadRequest_whenApprovedAndReasonTooShort() {
        User admin = TestFixtures.userAdmin(ACTOR_ID);
        Document doc = TestFixtures.documentApproved(48L, TestFixtures.categoryRequiringApproval(1L, "Actas"),
                TestFixtures.userEditor(AUTHOR_ID));
        String originalTitle = doc.getTitle();
        stubEditContext(doc, admin);

        assertChangeReasonFieldError(() -> documentCommandService.updateMetadata(
                48L, TestFixtures.updateDocumentMetadataRequest(1L, "  corto    "), AUDIT), "document.change-reason.min");

        assertNoEditEffects(doc, originalTitle);
        verify(sensitivityPolicy, never()).validateRequestedLevel(any(), any());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {VALID_REASON})
    void updateMetadata_throwsConflictApproved_whenAuthorEditorEdits(String reason) {
        User author = TestFixtures.userEditor(AUTHOR_ID);
        Document doc = TestFixtures.documentApproved(48L, TestFixtures.categoryRequiringApproval(1L, "Actas"), author);
        String originalTitle = doc.getTitle();
        stubEditContext(doc, author);

        assertConflict(() -> documentCommandService.updateMetadata(
                48L, TestFixtures.updateDocumentMetadataRequest(1L, reason), AUTHOR_AUDIT), "document.edit.locked.approved");

        assertNoEditEffects(doc, originalTitle);
    }

    @Test
    void updateMetadata_returnsNoChanges_whenApprovedReasonValidAndNothingChanged() {
        User admin = TestFixtures.userAdmin(ACTOR_ID);
        Document doc = TestFixtures.documentApproved(48L, TestFixtures.categoryRequiringApproval(1L, "Actas"),
                TestFixtures.userEditor(AUTHOR_ID));
        stubEditContext(doc, admin);
        UpdateDocumentMetadataRequestDto request = new UpdateDocumentMetadataRequestDto(
                doc.getTitle(), 1L, doc.getResponsibleArea(), doc.getDocumentDate(), null,
                doc.getSensitivityLevel(), VALID_REASON);

        UpdateDocumentMetadataResponseDto response = documentCommandService.updateMetadata(48L, request, AUDIT);

        assertThat(response.message()).isEqualTo("document.updated.no-changes");
        verify(documentRepository, never()).save(any());
        verify(activityLogService, never()).record(any(), any(), any(), any());
        verify(documentApprovalEventRepository, never()).save(any());
    }

    @Test
    void updateMetadata_includesCategoryAndSensitivityTransitions_whenApprovedAndBothChange() {
        User admin = TestFixtures.userAdmin(ACTOR_ID);
        Document doc = TestFixtures.documentApproved(48L, TestFixtures.categoryRequiringApproval(1L, "Actas"),
                TestFixtures.userEditor(AUTHOR_ID));
        Category newCategory = TestFixtures.categoryRequiringApproval(5L, "Resoluciones");
        when(documentRepository.findForUpdateByIdAndStatus(48L, DocumentStatus.ACTIVE)).thenReturn(Optional.of(doc));
        when(categoryRepository.findById(5L)).thenReturn(Optional.of(newCategory));
        when(userRepository.findById(ACTOR_ID)).thenReturn(Optional.of(admin));
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> inv.getArgument(0));
        UpdateDocumentMetadataRequestDto request = new UpdateDocumentMetadataRequestDto(
                doc.getTitle(), 5L, doc.getResponsibleArea(), doc.getDocumentDate(), null,
                SensitivityLevel.RESTRICTED, VALID_REASON);

        documentCommandService.updateMetadata(48L, request, AUDIT);

        ArgumentCaptor<String> detailCaptor = ArgumentCaptor.forClass(String.class);
        verify(activityLogService).record(eq(ActivityAction.EDIT_DOC), eq(AUDIT), eq(48L), detailCaptor.capture());
        assertThat(detailCaptor.getValue())
                .contains("categoryId: 1 → 5")
                .contains("sensitivityLevel: INTERNAL → RESTRICTED");
    }

    @Test
    void updateMetadata_recordsOneEventPerCorrection_whenApprovedEditedTwice() {
        User admin = TestFixtures.userAdmin(ACTOR_ID);
        Document doc = TestFixtures.documentApproved(48L, TestFixtures.categoryRequiringApproval(1L, "Actas"),
                TestFixtures.userEditor(AUTHOR_ID));
        doc.setCycleNumber(1);
        stubEditContext(doc, admin);
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> inv.getArgument(0));
        String secondReason = "Se corrige el área responsable del acta";
        UpdateDocumentMetadataRequestDto second = new UpdateDocumentMetadataRequestDto(
                "Acta Consejo Directivo Marzo 2026 - Revisado", 1L, "Secretaría",
                LocalDate.of(2026, 3, 15), null, SensitivityLevel.INTERNAL, secondReason);

        documentCommandService.updateMetadata(48L, TestFixtures.updateDocumentMetadataRequest(1L, VALID_REASON), AUDIT);
        documentCommandService.updateMetadata(48L, second, AUDIT);

        ArgumentCaptor<DocumentApprovalEvent> eventCaptor = ArgumentCaptor.forClass(DocumentApprovalEvent.class);
        verify(documentApprovalEventRepository, times(2)).save(eventCaptor.capture());
        assertThat(eventCaptor.getAllValues())
                .extracting(DocumentApprovalEvent::getEventType, DocumentApprovalEvent::getCycleNumber,
                        DocumentApprovalEvent::getComment)
                .containsExactly(
                        tuple(DocumentApprovalEventType.METADATA_CHANGED, 1, VALID_REASON),
                        tuple(DocumentApprovalEventType.METADATA_CHANGED, 1, secondReason));
        verify(activityLogService, times(2)).record(eq(ActivityAction.EDIT_DOC), eq(AUDIT), eq(48L), anyString());
    }

    @Test
    void updateMetadata_propagatesFailure_whenApprovalEventSaveFails() {
        User admin = TestFixtures.userAdmin(ACTOR_ID);
        Document doc = TestFixtures.documentApproved(48L, TestFixtures.categoryRequiringApproval(1L, "Actas"),
                TestFixtures.userEditor(AUTHOR_ID));
        stubEditContext(doc, admin);
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> inv.getArgument(0));
        when(documentApprovalEventRepository.save(any(DocumentApprovalEvent.class)))
                .thenThrow(new DataIntegrityViolationException("fallo"));

        assertThatThrownBy(() -> documentCommandService.updateMetadata(
                48L, TestFixtures.updateDocumentMetadataRequest(1L, VALID_REASON), AUDIT))
                .isInstanceOf(DataIntegrityViolationException.class);

        verify(activityLogService, never()).record(any(), any(), any(), any());
    }

    @Test
    void updateMetadata_updatesDraft_whenAuthorEditorAndNoReason() {
        User author = TestFixtures.userEditor(AUTHOR_ID);
        Document doc = TestFixtures.documentDraft(48L, TestFixtures.categoryRequiringApproval(1L, "Actas"), author);
        stubEditContext(doc, author);
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdateDocumentMetadataResponseDto response = documentCommandService.updateMetadata(
                48L, TestFixtures.updateDocumentMetadataRequest(1L), AUTHOR_AUDIT);

        assertThat(response.workflowStatus()).isEqualTo("DRAFT");
        assertThat(doc.getTitle()).isEqualTo("Acta Consejo Directivo Marzo 2026 - Revisado");
        verify(documentApprovalEventRepository, never()).save(any());
    }

    @ParameterizedTest
    @EnumSource(value = DocumentWorkflowStatus.class, names = {"DRAFT", "NOT_REQUIRED"})
    void updateMetadata_ignoresReason_whenDraftOrNotRequired(DocumentWorkflowStatus workflowStatus) {
        User author = TestFixtures.userEditor(AUTHOR_ID);
        Document doc = TestFixtures.documentActive(48L, TestFixtures.categoryActive(1L, "Actas"), author);
        doc.setWorkflowStatus(workflowStatus);
        stubEditContext(doc, author);
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> inv.getArgument(0));

        documentCommandService.updateMetadata(48L, TestFixtures.updateDocumentMetadataRequest(1L, "x"), AUTHOR_AUDIT);

        ArgumentCaptor<String> detailCaptor = ArgumentCaptor.forClass(String.class);
        verify(activityLogService).record(eq(ActivityAction.EDIT_DOC), eq(AUTHOR_AUDIT), eq(48L), detailCaptor.capture());
        assertThat(detailCaptor.getValue()).startsWith("Campos modificados: ").doesNotContain("motivo");
        verify(documentApprovalEventRepository, never()).save(any());
    }

    @Test
    void updateMetadata_throwsForbidden_whenForeignEditorEditsDraft() {
        User foreignEditor = TestFixtures.userEditor(50L);
        Document doc = TestFixtures.documentDraft(48L, TestFixtures.categoryRequiringApproval(1L, "Actas"),
                TestFixtures.userEditor(AUTHOR_ID));
        String originalTitle = doc.getTitle();
        stubEditContext(doc, foreignEditor);

        assertThatThrownBy(() -> documentCommandService.updateMetadata(
                48L, TestFixtures.updateDocumentMetadataRequest(1L), new AuditContext(50L, "127.0.0.1")))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("document.edit.forbidden");

        assertNoEditEffects(doc, originalTitle);
    }
}
