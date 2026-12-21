package com.devraj2000.coding.ui;

import com.vaadin.flow.component.html.*;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.*;

@Route(value = "encounters", layout = MainLayout.class)
@PageTitle("Encounters | MedCode")
class EncountersView extends VerticalLayout {
    EncountersView() { addClassName("page"); add(new Span("OPERATIONS / ENCOUNTERS"), new H2("Encounter queue"), new Paragraph("Encounter persistence and queue filters will be connected to the existing tenant-aware schema in the next increment.")); }
}

@Route(value = "admin", layout = MainLayout.class)
@PageTitle("Administration | MedCode")
class AdministrationView extends VerticalLayout {
    AdministrationView() { addClassName("page"); add(new Span("CONFIGURATION / ADMIN"), new H2("Administration"), new Paragraph("User, role, facility and tenant administration will be enabled after OIDC and authorization are wired.")); }
}
