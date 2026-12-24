package com.devraj2000.coding.ui;

import com.devraj2000.coding.document.DocumentService;
import com.devraj2000.coding.document.DocumentService.DocumentMetadata;
import com.devraj2000.coding.document.DocumentService.EncounterOption;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.component.upload.receivers.MemoryBuffer;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;

import java.io.IOException;

@Route(value = "documents", layout = MainLayout.class)
@PageTitle("Documents | MedCode")
public class DocumentsView extends VerticalLayout {
    private final DocumentService documents;
    private final ComboBox<EncounterOption> encounter = new ComboBox<>("Encounter");
    private final Grid<DocumentMetadata> grid = new Grid<>(DocumentMetadata.class, false);
    private final MemoryBuffer buffer = new MemoryBuffer();
    private final Upload upload = new Upload(buffer);

    public DocumentsView(DocumentService documents) {
        this.documents = documents;
        addClassName("page");
        setSizeFull();

        add(new Span("RECORDS / DOCUMENTS"), new H2("Clinical documents"),
            new Paragraph("Documents are encrypted, quarantined and malware-scanned before text extraction. PDF and DOCX extraction runs asynchronously. Scanned PDFs and PNG/JPEG/TIFF files use Tesseract OCR when the OCR runtime is installed and explicitly enabled."));

        encounter.setWidth("min(100%, 32rem)");
        encounter.setItemLabelGenerator(option -> "Encounter " + option.id());
        encounter.setItems(documents.listAccessibleEncounters());
        encounter.setPlaceholder("Select an encounter");
        encounter.addValueChangeListener(event -> upload.setEnabled(event.getValue() != null));

        upload.setAcceptedFileTypes("application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "image/png", "image/jpeg", "image/tiff");
        upload.setMaxFileSize(25 * 1024 * 1024);
        upload.setDropAllowed(true);
        upload.setEnabled(false);
        upload.setUploadButton(new Button("Upload document"));
        upload.addSucceededListener(event -> {
            EncounterOption selected = encounter.getValue();
            if (selected == null) {
                Notification.show("Select an encounter before uploading.", 4000,
                    Notification.Position.MIDDLE);
                return;
            }
            try {
                byte[] content = buffer.getInputStream().readAllBytes();
                documents.upload(selected.id(), event.getFileName(), content);
                Notification.show("Document uploaded. Malware scanning must complete before extraction begins.",
                    5000, Notification.Position.MIDDLE);
                refreshDocuments();
            } catch (IOException | RuntimeException ex) {
                Notification.show("Upload failed. Verify the selected encounter and supported file type, then retry.",
                    5000, Notification.Position.MIDDLE);
            }
        });
        upload.addFileRejectedListener(event ->
            Notification.show("Upload rejected: " + event.getErrorMessage(), 5000,
                Notification.Position.MIDDLE));

        configureGrid();
        Button refresh = new Button("Refresh status", event -> refreshDocuments());
        Div guidance = new Div(new Span("Processing controls"),
            new Paragraph("Only documents marked AVAILABLE after a clean ClamAV scan enter text extraction. PDF page text and DOCX document text are stored under tenant isolation. Scanned PDFs and raster images use the optional Tesseract OCR provider. If OCR is disabled or unavailable, those records remain failed or unsupported rather than being marked as extracted."));
        guidance.addClassName("notice-panel");

        add(encounter, upload, refresh, grid, guidance);
        refreshDocuments();
    }

    private void configureGrid() {
        grid.addColumn(DocumentMetadata::filename).setHeader("Document").setAutoWidth(true);
        grid.addColumn(document -> document.encounterId().toString())
            .setHeader("Encounter").setAutoWidth(true);
        grid.addColumn(DocumentMetadata::contentType).setHeader("Detected type").setAutoWidth(true);
        grid.addColumn(document -> formatBytes(document.byteSize()))
            .setHeader("Size").setAutoWidth(true);
        grid.addComponentColumn(document -> statusBadge(document.status()))
            .setHeader("Malware scan").setAutoWidth(true);
        grid.addColumn(document -> document.scanError() == null ? "—" : document.scanError())
            .setHeader("Scan details").setAutoWidth(true);
        grid.addComponentColumn(document -> statusBadge(document.extractionStatus()))
            .setHeader("Text extraction").setAutoWidth(true);
        grid.addColumn(document -> document.extractionError() == null ? "—" : document.extractionError())
            .setHeader("Extraction details").setAutoWidth(true);
        grid.addComponentColumn(document -> {
            Button history = new Button("Revision history", event -> showRevisionHistory(document));
            history.setEnabled("AVAILABLE".equals(document.status())
                && "COMPLETED".equals(document.extractionStatus()));
            return history;
        }).setHeader("Audit history").setAutoWidth(true);
        grid.addComponentColumn(document -> {
            Button preview = new Button("Preview text", event -> showExtractedText(document));
            preview.setEnabled("AVAILABLE".equals(document.status())
                && "COMPLETED".equals(document.extractionStatus()));
            return preview;
        }).setHeader("Review").setAutoWidth(true);
        grid.setWidthFull();
        grid.setAllRowsVisible(true);
    }

    private void showExtractedText(DocumentMetadata document) {
        try {
            java.util.List<DocumentService.ExtractedPage> pages =
                documents.getExtractedPages(document.id());
            Dialog dialog = new Dialog();
            dialog.setHeaderTitle("Review extracted text — " + document.filename());
            dialog.setWidth("min(950px, 94vw)");
            VerticalLayout content = new VerticalLayout();
            content.setPadding(false);
            content.setSpacing(true);

            ComboBox<Integer> pageSelector = new ComboBox<>("Page");
            pageSelector.setItems(pages.stream()
                .map(DocumentService.ExtractedPage::pageNumber).toList());
            pageSelector.setValue(pages.get(0).pageNumber());
            TextArea editor = new TextArea("Reviewed text");
            editor.setWidthFull();
            editor.setMinHeight("22rem");
            TextArea reason = new TextArea("Correction reason (optional)");
            reason.setWidthFull();
            reason.setMaxLength(500);
            reason.setMaxHeight("6rem");
            long pagesWithText = pages.stream()
                .filter(page -> page.text() != null && !page.text().isBlank()).count();
            long characterCount = pages.stream()
                .map(DocumentService.ExtractedPage::text)
                .filter(java.util.Objects::nonNull)
                .mapToLong(String::length).sum();
            Span quality = new Span("Extraction coverage: " + pages.size() + " pages; "
                + pagesWithText + " contain text; " + characterCount + " characters. "
                + "This is a completeness indicator, not an OCR accuracy score.");
            pageSelector.addValueChangeListener(event -> pages.stream()
                .filter(page -> page.pageNumber() == event.getValue())
                .findFirst().ifPresent(page -> editor.setValue(page.text() == null ? "" : page.text())));
            editor.setValue(pages.get(0).text() == null ? "" : pages.get(0).text());

            Button save = new Button("Save reviewed text", event -> {
                try {
                    documents.saveReviewedPage(document.id(), pageSelector.getValue(),
                        editor.getValue(), reason.getValue());
                    Notification.show("Reviewed text saved with an audit history.",
                        4000, Notification.Position.MIDDLE);
                    dialog.close();
                    refreshDocuments();
                } catch (RuntimeException ex) {
                    Notification.show("Unable to save the correction. Verify access and try again.",
                        5000, Notification.Position.MIDDLE);
                }
            });
            content.add(quality, pageSelector, editor, reason);
            dialog.add(content);
            dialog.getFooter().add(save, new Button("Close", event -> dialog.close()));
            dialog.open();
        } catch (RuntimeException ex) {
            Notification.show("Extracted text is no longer available. Refresh the document status.",
                5000, Notification.Position.MIDDLE);
        }
    }

    private void showRevisionHistory(DocumentMetadata document) {
        try {
            java.util.List<DocumentService.TextRevision> revisions =
                documents.getTextRevisionHistory(document.id());
            Dialog dialog = new Dialog();
            dialog.setHeaderTitle("Text correction history — " + document.filename());
            dialog.setWidth("min(1100px, 96vw)");
            if (revisions.isEmpty()) {
                dialog.add(new Paragraph("No human corrections have been recorded for this document."));
            } else {
                Grid<DocumentService.TextRevision> history = new Grid<>(DocumentService.TextRevision.class, false);
                history.addColumn(DocumentService.TextRevision::pageNumber)
                    .setHeader("Page").setAutoWidth(true);
                history.addColumn(DocumentService.TextRevision::reviewer)
                    .setHeader("Reviewer").setAutoWidth(true);
                history.addColumn(DocumentService.TextRevision::createdAt)
                    .setHeader("Corrected at").setAutoWidth(true);
                history.addColumn(revision -> revision.reason() == null ? "—" : revision.reason())
                    .setHeader("Reason").setAutoWidth(true);
                history.addColumn(DocumentService.TextRevision::previousText)
                    .setHeader("Previous text").setFlexGrow(1);
                history.addColumn(DocumentService.TextRevision::revisedText)
                    .setHeader("Revised text").setFlexGrow(1);
                history.setItems(revisions);
                history.setWidthFull();
                history.setAllRowsVisible(true);
                dialog.add(history);
            }
            dialog.getFooter().add(new Button("Close", event -> dialog.close()));
            dialog.open();
        } catch (RuntimeException ex) {
            Notification.show("Revision history is unavailable. Verify document access and try again.",
                5000, Notification.Position.MIDDLE);
        }
    }

    private Span statusBadge(String status) {
        Span badge = new Span(status == null ? "—" : status);
        badge.getElement().getThemeList().add("badge");
        if ("AVAILABLE".equals(status) || "COMPLETED".equals(status)) {
            badge.getElement().getThemeList().add("success");
        } else if ("REJECTED".equals(status) || "SCAN_FAILED".equals(status)
                || "FAILED".equals(status)) {
            badge.getElement().getThemeList().add("error");
        } else {
            badge.getElement().getThemeList().add("contrast");
        }
        return badge;
    }

    private void refreshDocuments() {
        grid.setItems(documents.listForCurrentUser());
    }

    private static String formatBytes(long bytes) {
        return bytes < 1024 * 1024
            ? String.format("%.1f KB", bytes / 1024.0)
            : String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
