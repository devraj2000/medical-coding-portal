package com.devraj2000.coding.ui;

import com.vaadin.flow.component.html.*;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.component.upload.receivers.MemoryBuffer;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;

@Route(value = "documents", layout = MainLayout.class)
@PageTitle("Documents | MedCode")
public class DocumentsView extends VerticalLayout {
    public DocumentsView() {
        addClassName("page");
        add(new Span("RECORDS / DOCUMENTS"), new H2("Clinical documents"),
            new Paragraph("Upload PDF, DOCX or supported image records for extraction and review."));
        MemoryBuffer buffer = new MemoryBuffer();
        Upload upload = new Upload(buffer);
        upload.setAcceptedFileTypes("application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "image/png", "image/jpeg", "image/tiff");
        upload.setMaxFileSize(25 * 1024 * 1024);
        upload.setDropAllowed(true);
        upload.addSucceededListener(event -> {
            add(new Paragraph("Received " + event.getFileName() + ". Document persistence and extraction workflow will be connected in the next UI integration increment."));
        });
        add(upload);
        Div warning = new Div(new Strong("PHI handling"), new Paragraph("Do not upload real patient information until authentication, tenant authorization, malware scanning, encryption, retention and audit controls are implemented and validated."));
        warning.addClassName("notice-panel");
        add(warning);
    }

    private Span boldLabel(String text) {
        Span label = new Span(text);
        label.getStyle().set("font-weight", "700");
        return label;
    }
}
