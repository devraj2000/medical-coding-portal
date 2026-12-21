package com.devraj2000.coding.ui;

import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;

@Route(value = "encounters", layout = MainLayout.class)
@PageTitle("Encounters | MedCode")
public class EncountersView extends VerticalLayout {
    public EncountersView() {
        addClassName("page");
        add(new Span("OPERATIONS / ENCOUNTERS"), new H2("Encounter queue"),
            new Paragraph("Encounter persistence and queue filters will be connected to the existing tenant-aware schema in the next increment."));
    }
}
