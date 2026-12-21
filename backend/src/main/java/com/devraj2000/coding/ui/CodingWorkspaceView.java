package com.devraj2000.coding.ui;

import com.devraj2000.coding.encoder.trucode.TruCodeCodeService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaadin.flow.component.button.Button;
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

@Route(value = "coding", layout = MainLayout.class)
@PageTitle("Coding workspace | MedCode")
public class CodingWorkspaceView extends VerticalLayout {

    private final TruCodeCodeService truCode;
    private final ObjectMapper objectMapper;

    public CodingWorkspaceView(TruCodeCodeService truCode, ObjectMapper objectMapper) {
        this.truCode = truCode;
        this.objectMapper = objectMapper;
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
            Div disabled = new Div(new Strong("TruCode is disabled"),
                    new Paragraph("An administrator must configure the approved token endpoint and credentials, then set TRUCODE_ENABLED=true."));
            disabled.addClassName("notice-panel");
            add(disabled);
        }

        Div safety = new Div(new Strong("Coding validation"), new Paragraph(
                "A retrieved description or metadata record is reference information, not a coding recommendation. Validate the code-set release, service date, clinical documentation, sequencing and payer rules before finalizing."));
        safety.addClassName("notice-panel");
        add(safety);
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
