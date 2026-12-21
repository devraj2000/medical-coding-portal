package com.devraj2000.coding.admin;

import com.devraj2000.coding.admin.AdminService.OrganisationRow;
import com.devraj2000.coding.ui.MainLayout;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;

@Route(value = "admin/organisations", layout = MainLayout.class)
@PageTitle("Organisations | MedCode")
@RolesAllowed("SUPER_ADMIN")
public class OrganisationManagementView extends VerticalLayout {
    public OrganisationManagementView(AdminService service) {
        addClassName("page");
        add(new H2("Organisation management"),
            new Paragraph("Organisations are the platform tenant boundary. Users with organisation roles must be assigned to exactly one organisation."));
        TextField name = new TextField("Organisation name");
        Button create = new Button("Create organisation", event -> {
            try {
                service.createOrganisation(name.getValue());
                name.clear();
                Notification.show("Organisation created.");
                gridRefresh(service);
            } catch (Exception ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.MIDDLE);
            }
        });
        add(new HorizontalLayout(name, create));
        grid = new Grid<>(OrganisationRow.class, false);
        grid.addColumn(OrganisationRow::name).setHeader("Organisation").setAutoWidth(true);
        grid.addColumn(OrganisationRow::status).setHeader("Status").setAutoWidth(true);
        grid.setWidthFull();
        add(grid);
        gridRefresh(service);
    }

    private Grid<OrganisationRow> grid;

    private void gridRefresh(AdminService service) {
        grid.setItems(service.organisations());
    }
}
