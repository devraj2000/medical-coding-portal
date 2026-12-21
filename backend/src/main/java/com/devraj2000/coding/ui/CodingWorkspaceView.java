package com.devraj2000.coding.ui;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.*;
import com.vaadin.flow.component.orderedlayout.*;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;

@Route(value = "coding", layout = MainLayout.class)
@PageTitle("Coding workspace | MedCode")
public class CodingWorkspaceView extends VerticalLayout {
    public CodingWorkspaceView() {
        addClassName("page");
        add(new Span("CODING / WORKSPACE"), new H2("Code lookup & validation"),
            new Paragraph("Search code descriptions through the configured TruCode v3 integration."));
        TextField code = new TextField("Code");
        code.setPlaceholder("e.g. N14.2");
        ComboBox<String> type = new ComboBox<>("Code type");
        type.setItems("ICD10CM_DX", "ICD10CM_E", "ICD10PCS_PR", "CPT4", "HCPCS");
        type.setValue("ICD10CM_DX");
        Button lookup = new Button("Look up description");
        lookup.setEnabled(false);
        code.addValueChangeListener(e -> lookup.setEnabled(e.getValue() != null && !e.getValue().isBlank()));
        Paragraph status = new Paragraph("TruCode lookup UI is ready. The next integration step is to connect this view to TruCodeCodeService and display the vendor response.");
        status.addClassName("notice-panel");
        HorizontalLayout search = new HorizontalLayout(code, type, lookup);
        search.setDefaultVerticalComponentAlignment(Alignment.END);
        search.setWidthFull();
        add(search, status);
        Grid<String> grid = new Grid<>();
        grid.addColumn(value -> value).setHeader("Code").setAutoWidth(true);
        grid.addColumn(value -> "No lookup performed").setHeader("Description");
        grid.setItems();
        grid.setHeight("180px");
        add(new H3("Lookup results"), grid);
    }
}
