package co.edu.docurural.shared.util;

import co.edu.docurural.document.entity.Document;
import co.edu.docurural.support.TestFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FieldUpdaterTest {

    private Document document;

    @BeforeEach
    void setUp() {
        document = TestFixtures.documentActive(48L, TestFixtures.categoryActive(1L, "Actas"),
                TestFixtures.userEditor(33L));
    }

    @Test
    void changes_recordsPreviousAndCurrent_whenValueChanges() {
        String previousTitle = document.getTitle();

        var changes = FieldUpdater.of(document)
                .setIfChanged("title", "Nuevo título", document::getTitle, document::setTitle)
                .changes();

        assertThat(changes).containsExactly(new FieldChange("title", previousTitle, "Nuevo título"));
        assertThat(document.getTitle()).isEqualTo("Nuevo título");
    }

    @Test
    void changes_isEmpty_whenValueUnchanged() {
        var updater = FieldUpdater.of(document)
                .setIfChanged("title", document.getTitle(), document::getTitle, document::setTitle);

        assertThat(updater.changes()).isEmpty();
        assertThat(updater.changedFields()).isEmpty();
    }

    @Test
    void setIfPresent_ignoresNull_andRecordsNothing() {
        String previousDescription = document.getDescription();

        var changes = FieldUpdater.of(document)
                .setIfPresent("description", null, document::getDescription, document::setDescription)
                .changes();

        assertThat(changes).isEmpty();
        assertThat(document.getDescription()).isEqualTo(previousDescription);
    }

    @Test
    void changedFields_returnsNamesInOrder_whenSeveralChange() {
        var changedFields = FieldUpdater.of(document)
                .setIfChanged("title", "Otro título", document::getTitle, document::setTitle)
                .setIfChanged("responsibleArea", "Secretaría", document::getResponsibleArea,
                        document::setResponsibleArea)
                .setIfPresent("description", "Otra descripción", document::getDescription,
                        document::setDescription)
                .changedFields();

        assertThat(changedFields).containsExactly("title", "responsibleArea", "description");
    }

    @Test
    void describe_formatsFieldPreviousArrowCurrent() {
        assertThat(new FieldChange("title", "A", "B").describe()).isEqualTo("title: A → B");
    }
}
