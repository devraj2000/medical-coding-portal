package com.devraj2000.coding.ui;

import com.devraj2000.coding.encoder.trucode.TruCodeCodeService;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.html.*;
import com.vaadin.flow.component.orderedlayout.*;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;

import java.util.Map;

@Route(value = "coding", layout = MainLayout.class)
@PageTitle("Coding workspace | MedCode")
public class CodingWorkspaceView extends VerticalLayout {
    public CodingWorkspaceView(TruCodeCodeService truCode) {
        addClassName("page");
        add(new Span("CODING / WORKSPACE"), new H2("Code lookup & validation"),
            new Paragraph("Retrieve official code descriptions from the configured TruCode Web Services v3 endpoint."));

        TextField code = new TextField("Code");
        code.setPlaceholder("e.g. N14.2");
        code.setWidth("220px");
        ComboBox<String> type = new ComboBox<>("Code type");
        type.setItems("ICD10CM_DX", "ICD10CM_E", "ICD10PCS_PR", "CPT4", "HCPCS");
        type.setValue("ICD10CM_DX");
        type.setWidth("220px");

        H3 resultTitle = new H3("Lookup result");
        Paragraph shortDescription = new Paragraph("No lookup performed.");
        Paragraph mediumDescription = new Paragraph();
        Paragraph resultMeta = new Paragraph();
        Div result = new Div(resultTitle, shortDescription, mediumDescription, resultMeta);
        result.addClassName("notice-panel");

        Button lookup = new Button("Look up description");
        lookup.addClickListener(event -> {
            lookup.setEnabled(false);
            try {
                Map<String, Object> response = truCode.getDescription(code.getValue(), type.getValue(), null);
                shortDescription.setText("Short: " + response.getOrDefault("short_description", "Not provided"));
                mediumDescription.setText("Medium: " + response.getOrDefault("medium_description", "Not provided"));
                resultMeta.setText("Code: " + response.getOrDefault("value", code.getValue())
                    + " · Type: " + response.getOrDefault("code_type", type.getValue()));
            } catch (Exception ex) {
                shortDescription.setText("TruCode lookup failed: " + ex.getMessage());
                mediumDescription.setText("Check TruCode credentials, token endpoint configuration and network access.");
                resultMeta.setText("No coding decision has been made.");
            } finally {
                lookup.setEnabled(true);
            }
        });
        lookup.setEnabled(false);
        code.addValueChangeListener(e -> lookup.setEnabled(e.getValue() != null && !e.getValue().isBlank()));
        HorizontalLayout search = new HorizontalLayout(code, type, lookup);
        search.setDefaultVerticalComponentAlignment(Alignment.END);
        search.setWidthFull();
        add(search, result);

        Div safety = new Div(new Strong("Coding validation"), new Paragraph(
            "A retrieved description is reference information, not a coding recommendation. Validate code-set release, service date, documentation, sequencing and payer rules before finalizing."));
        safety.addClassName("notice-panel");
        add(safety);
    }
}
