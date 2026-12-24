package com.devraj2000.coding.ui;

import com.devraj2000.coding.encoder.trucode.TruCodeCodeService;
import com.devraj2000.coding.document.DocumentService;
import com.devraj2000.coding.ai.ClinicalCodingAnalysisService;
import com.devraj2000.coding.ai.ClinicalAnalysisWorkflowService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.*;
import com.vaadin.flow.component.orderedlayout.*;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Route(value = "coding", layout = MainLayout.class)
@PageTitle("Coding workspace | MedCode")
public class CodingWorkspaceView extends VerticalLayout {

    private final TruCodeCodeService truCode;
    private final ObjectMapper objectMapper;
    private final DocumentService documents;
    private final ClinicalCodingAnalysisService analysisService;
    private final ClinicalAnalysisWorkflowService workflowService;

    public CodingWorkspaceView(TruCodeCodeService truCode, ObjectMapper objectMapper,
                               DocumentService documents, ClinicalCodingAnalysisService analysisService,
                               ClinicalAnalysisWorkflowService workflowService) {
        this.truCode = truCode;
        this.objectMapper = objectMapper;
        this.documents = documents;
        this.analysisService = analysisService;
        this.workflowService = workflowService;
        addClassName("page");

        add(new Span("CODING / WORKSPACE"), new H2("TruCode reference lookup"),
                new Paragraph("Look up documented TruCode code descriptions and inspect supported code-type metadata."));

        TextField code = new TextField("Code");
        code.setPlaceholder("Enter an ICD-10-CM, CPT or other supported code");
        code.setWidth("260px");
        code.setClearButtonVisible(true);

        ComboBox<String> type = new ComboBox<>("Code type");
        type.setItems("ICD10CM_DX", "ICD10CM_E", "ICD10PCS_PR", "CPT4", "HCPCS");
        type.setValue("ICD10CM_DX");
        type.setWidth("220px");

        DatePicker serviceDate = new DatePicker("Service date (optional)");
        serviceDate.setClearButtonVisible(true);
        serviceDate.setWidth("210px");

        H3 resultTitle = new H3("Lookup result");
        Paragraph shortDescription = new Paragraph("No lookup performed.");
        Paragraph mediumDescription = new Paragraph();
        Paragraph resultMeta = new Paragraph();
        Div result = new Div(resultTitle, shortDescription, mediumDescription, resultMeta);
        result.addClassName("notice-panel");

        Button lookup = new Button("Look up description");
        lookup.addClickListener(event -> {
            lookup.setEnabled(false);
            shortDescription.setText("Contacting TruCode…");
            mediumDescription.setText("");
            resultMeta.setText("");
            try {
                Map<String, Object> response = truCode.getDescription(
                        code.getValue(), type.getValue(), serviceDate.getValue());
                if (response == null || response.isEmpty()) {
                    shortDescription.setText("TruCode returned no description for this request.");
                } else {
                    shortDescription.setText("Short: " + value(response, "short_description"));
                    mediumDescription.setText("Medium: " + value(response, "medium_description"));
                    resultMeta.setText("Code: " + value(response, "value", code.getValue())
                            + " · Type: " + value(response, "code_type", type.getValue())
                            + (serviceDate.getValue() == null ? "" : " · Service date: " + serviceDate.getValue()));
                }
            } catch (IllegalArgumentException ex) {
                shortDescription.setText(ex.getMessage());
                mediumDescription.setText("");
                resultMeta.setText("");
            } catch (Exception ex) {
                // Do not render vendor response bodies or credential-related details in the UI.
                shortDescription.setText("TruCode lookup could not be completed.");
                mediumDescription.setText("Check the integration status, approved OAuth configuration and network connectivity.");
                resultMeta.setText("No coding decision has been made. Contact an administrator if the problem persists.");
            } finally {
                lookup.setEnabled(truCode.isEnabled() && code.getValue() != null && !code.getValue().isBlank());
            }
        });
        lookup.setEnabled(false);
        code.addValueChangeListener(e -> lookup.setEnabled(
                truCode.isEnabled() && e.getValue() != null && !e.getValue().isBlank()));

        Button metadata = new Button("View code metadata", event -> showMetadata());
        metadata.setEnabled(truCode.isEnabled());

        HorizontalLayout search = new HorizontalLayout(code, type, serviceDate, lookup, metadata);
        search.setDefaultVerticalComponentAlignment(Alignment.END);
        search.setWidthFull();
        search.setFlexGrow(1, code);
        add(search, result);

        if (!truCode.isEnabled()) {
            Div disabled = new Div(boldLabel("TruCode is disabled"),
                    new Paragraph("An administrator must configure the approved token endpoint and credentials, then set TRUCODE_ENABLED=true."));
            disabled.addClassName("notice-panel");
            add(disabled);
        }

        Div safety = new Div(boldLabel("Coding validation"), new Paragraph(
                "A retrieved description or metadata record is reference information, not a coding recommendation. Validate the code-set release, service date, clinical documentation, sequencing and payer rules before finalizing."));
        safety.addClassName("notice-panel");
        add(safety);
        add(buildClinicalAnalysisPanel());
    }

    private VerticalLayout buildClinicalAnalysisPanel() {
        VerticalLayout panel = new VerticalLayout();
        panel.setPadding(true);
        panel.addClassName("notice-panel");
        panel.add(new H2("AI clinical analysis"),
                new Paragraph("Analyse an authorised, extracted document. AI output is a coding aid only; every suggestion requires human review."));

        ComboBox<DocumentService.DocumentMetadata> document = new ComboBox<>("Available extracted document");
        document.setWidthFull();
        document.setItems(documents.listForCurrentUser().stream()
                .filter(item -> "AVAILABLE".equals(item.status())
                        && "COMPLETED".equals(item.extractionStatus()))
                .toList());
        document.setItemLabelGenerator(item -> item.filename() + " · " + item.id());
        TextField releases = new TextField("Applicable code-set release context");
        releases.setWidthFull();
        releases.setPlaceholder("e.g. ICD-10-CM FY2026; CPT 2026; HCPCS Q4 2026");
        DatePicker analysisDate = new DatePicker("Date of service");
        analysisDate.setClearButtonVisible(true);
        TextArea question = new TextArea("Coder question");
        question.setWidthFull();
        question.setMaxLength(2_000);
        question.setValue("Extract clinically relevant facts and suggest evidence-supported ICD-10-CM, CPT or HCPCS candidates.");
        Button analyse = new Button("Analyse document");
        analyse.setEnabled(analysisServiceEnabled());
        VerticalLayout results = new VerticalLayout();
        results.setPadding(false);
        results.setSpacing(true);

        analyse.addClickListener(event -> {
            DocumentService.DocumentMetadata selected = document.getValue();
            if (selected == null) {
                Notification.show("Select an extracted document first.", 3500, Notification.Position.MIDDLE);
                return;
            }
            analyse.setEnabled(false);
            results.removeAll();
            results.add(new Paragraph("Analysing document evidence…"));
            try {
                ClinicalAnalysisWorkflowService.WorkflowResult workflowResult = workflowService.analyseAndPersist(
                        selected.id(), question.getValue(), releases.getValue(), analysisDate.getValue());
                ClinicalCodingAnalysisService.AnalysisResult result = workflowResult.analysis();
                results.removeAll();
                results.add(new H3("AI-generated summary"), new Paragraph(result.summary()),
                        new Paragraph("Run: " + workflowResult.runId() + " · Model: " + result.model()
                                + " · Estimated input: " + result.estimatedInputTokens()
                                + " · Actual input/output: " + result.inputTokens() + "/" + result.outputTokens()
                                + " · Temperature: " + result.temperature()));

                results.add(new H3("Clinical facts"));
                if (result.facts().isEmpty()) {
                    results.add(new Paragraph("No facts with verifiable page evidence were returned."));
                } else {
                    Grid<ClinicalCodingAnalysisService.ClinicalFact> facts = new Grid<>();
                    facts.addColumn(ClinicalCodingAnalysisService.ClinicalFact::factType).setHeader("Type");
                    facts.addColumn(ClinicalCodingAnalysisService.ClinicalFact::text).setHeader("Fact");
                    facts.addColumn(ClinicalCodingAnalysisService.ClinicalFact::polarity).setHeader("Polarity");
                    facts.addColumn(ClinicalCodingAnalysisService.ClinicalFact::temporality).setHeader("Timing");
                    facts.addColumn(item -> evidenceLabel(item.evidence())).setHeader("Source evidence");
                    facts.setItems(result.facts());
                    facts.setAllRowsVisible(true);
                    facts.setWidthFull();
                    results.add(facts);
                }

                results.add(new H3("Code candidates"));
                if (result.candidates().isEmpty()) {
                    results.add(new Paragraph("No code candidates were produced. Confirm the code-set release context and documentation before requesting suggestions."));
                } else {
                    Grid<ClinicalCodingAnalysisService.CodeCandidate> candidates = new Grid<>();
                    candidates.addColumn(ClinicalCodingAnalysisService.CodeCandidate::codeSystem).setHeader("System");
                    candidates.addColumn(ClinicalCodingAnalysisService.CodeCandidate::code).setHeader("Code");
                    candidates.addColumn(ClinicalCodingAnalysisService.CodeCandidate::display).setHeader("Description");
                    candidates.addColumn(ClinicalCodingAnalysisService.CodeCandidate::codeSetRelease).setHeader("Release");
                    candidates.addColumn(ClinicalCodingAnalysisService.CodeCandidate::truCodeStatus).setHeader("TruCode reference");
                    candidates.addColumn(item -> item.truCodeDescription().isBlank()
                            ? "—" : item.truCodeDescription()).setHeader("Vendor description");
                    candidates.addColumn(item -> evidenceLabel(item.evidence())).setHeader("Evidence");
                    java.util.Map<ClinicalCodingAnalysisService.CodeCandidate, UUID> candidateIds =
                            new java.util.IdentityHashMap<>();
                    for (int i = 0; i < result.candidates().size(); i++) {
                        candidateIds.put(result.candidates().get(i), workflowResult.candidateIds().get(i));
                    }
                    candidates.addComponentColumn(item -> {
                        UUID candidateId = candidateIds.get(item);
                        HorizontalLayout actions = new HorizontalLayout();
                        Button accept = new Button("Accept", click -> recordCandidateDecision(candidateId,
                                ClinicalAnalysisWorkflowService.Decision.ACCEPTED, "", "Accepted by coder."));
                        Button reject = new Button("Reject", click -> recordCandidateDecision(candidateId,
                                ClinicalAnalysisWorkflowService.Decision.REJECTED, "", "Rejected by coder."));
                        Button edit = new Button("Edit", click -> showCandidateEditDialog(candidateId, item.code()));
                        Button clarify = new Button("Clarify", click -> showClarificationDialog(candidateId));
                        actions.add(accept, reject, edit, clarify);
                        return actions;
                    }).setHeader("Coder decision");
                    candidates.setItems(result.candidates());
                    candidates.setAllRowsVisible(true);
                    candidates.setWidthFull();
                    results.add(candidates);
                }

                if (!result.clarificationQuestions().isEmpty()) {
                    results.add(new H3("Documentation clarification"));
                    result.clarificationQuestions().forEach(item -> results.add(new Paragraph("• " + item)));
                }
                if (!result.limitations().isEmpty()) {
                    results.add(new H3("Limitations"));
                    result.limitations().forEach(item -> results.add(new Paragraph("• " + item)));
                }
                results.add(new Paragraph("HUMAN REVIEW REQUIRED — TruCode description retrieval is reference information, not proof of code validity, release applicability, sequencing or payer compliance."));
                if (workflowService.canReview()) {
                    Button approveRun = new Button("Approve reviewed analysis");
                    approveRun.addClickListener(click -> {
                        try {
                            workflowService.reviewRun(workflowResult.runId(), true,
                                    "Reviewer approved after independent verification.");
                            Notification.show("Analysis approved and audit event recorded.", 3500, Notification.Position.MIDDLE);
                            approveRun.setEnabled(false);
                        } catch (Exception ex) {
                            Notification.show("Approval blocked: complete coder decisions and use a different reviewer.", 4500, Notification.Position.MIDDLE);
                        }
                    });
                    results.add(approveRun);
                }
            } catch (Exception ex) {
                results.removeAll();
                results.add(new Paragraph("Analysis could not be completed. Verify document access, AI configuration and provider availability. No coding decision was saved."));
                Notification.show("Clinical analysis failed safely.", 4000, Notification.Position.MIDDLE);
            } finally {
                analyse.setEnabled(analysisServiceEnabled());
            }
        });

        panel.add(document, releases, analysisDate, question, analyse, results);
        return panel;
    }

    private void recordCandidateDecision(UUID candidateId,
                                          ClinicalAnalysisWorkflowService.Decision decision,
                                          String revisedCode, String reason) {
        try {
            workflowService.recordCandidateDecision(candidateId, decision, revisedCode, reason);
            Notification.show("Coder decision saved to the audit history.", 3000, Notification.Position.MIDDLE);
        } catch (Exception ex) {
            Notification.show("Decision could not be saved. Check role and run status.", 4000, Notification.Position.MIDDLE);
        }
    }

    private void showCandidateEditDialog(UUID candidateId, String currentCode) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Edit suggested code");
        TextField revised = new TextField("Revised code");
        revised.setValue(currentCode);
        revised.setWidthFull();
        TextArea reason = new TextArea("Reason for edit");
        reason.setWidthFull();
        Button save = new Button("Save edit", click -> {
            recordCandidateDecision(candidateId, ClinicalAnalysisWorkflowService.Decision.EDITED,
                    revised.getValue(), reason.getValue());
            dialog.close();
        });
        dialog.add(revised, reason);
        dialog.getFooter().add(save, new Button("Cancel", click -> dialog.close()));
        dialog.open();
    }

    private void showClarificationDialog(UUID candidateId) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Request documentation clarification");
        TextArea reason = new TextArea("Clarification required");
        reason.setWidthFull();
        Button save = new Button("Record clarification", click -> {
            recordCandidateDecision(candidateId,
                    ClinicalAnalysisWorkflowService.Decision.CLARIFICATION_REQUESTED, "", reason.getValue());
            dialog.close();
        });
        dialog.add(reason);
        dialog.getFooter().add(save, new Button("Cancel", click -> dialog.close()));
        dialog.open();
    }

    private boolean analysisServiceEnabled() {
        return analysisService.isEnabled();
    }

    private static String evidenceLabel(List<ClinicalCodingAnalysisService.Evidence> evidence) {
        return evidence.stream().map(item -> "p." + item.pageNumber() + ": " + item.excerpt())
                .collect(java.util.stream.Collectors.joining(" | "));
    }

    private void showMetadata() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("TruCode code-type metadata");
        dialog.setWidth("min(900px, 95vw)");
        TextArea content = new TextArea();
        content.setWidthFull();
        content.setHeight("60vh");
        content.setReadOnly(true);
        try {
            List<Map<String, Object>> metadata = truCode.getMetadata();
            content.setValue(objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(metadata));
        } catch (JsonProcessingException ex) {
            content.setValue("Metadata was received but could not be formatted.");
        } catch (Exception ex) {
            content.setValue("Metadata could not be retrieved. Check TruCode configuration and connectivity.");
        }
        dialog.add(content);
        dialog.getFooter().add(new Button("Close", event -> dialog.close()));
        dialog.open();
    }

    private static String value(Map<String, Object> response, String key) {
        return value(response, key, "Not provided");
    }

    private static String value(Map<String, Object> response, String key, String fallback) {
        Object value = response.get(key);
        return value == null || value.toString().isBlank() ? fallback : value.toString();
    }

    private Span boldLabel(String text) {
        Span label = new Span(text);
        label.getStyle().set("font-weight", "700");
        return label;
    }
}
